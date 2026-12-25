package com.example.ui.screens.datacopy

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.backup.CannotUnlockException
import com.example.data.backup.CopyContents
import com.example.data.backup.CopyTooNewException
import com.example.data.backup.DataCopy
import com.example.data.backup.NotLockedFileException
import com.example.data.repository.UserRepository
import com.example.data.session.SessionManager
import com.example.util.FieldError
import com.example.util.Validators
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** How something ended, for the dialog that says so. */
enum class DataCopyOutcome {
  SAVED,
  NOT_SAVED,
  /** Brought back, and the person signed in is part of what came back. */
  BROUGHT_BACK,
  /** Brought back, but whoever was signed in is not part of it. */
  BROUGHT_BACK_SIGN_IN,
  NOT_BROUGHT_BACK,
  NOT_A_COPY,
  TOO_NEW,
  NO_FILE_APP,
}

/** What is being done, so that only the button that started it says so. */
enum class DataCopyWork {
  SAVING,
  BRINGING_BACK,
  PUTTING_BACK,
}

data class DataCopyUiState(
  val password: String = "",
  val confirmation: String = "",
  val passwordError: FieldError? = null,
  val confirmationError: FieldError? = null,
  /** The locked file is ready and the user has to be asked where to put it. */
  val askWhere: Boolean = false,
  /** A file has been chosen and waits for its password. */
  val fileChosen: Boolean = false,
  val filePassword: String = "",
  val cannotUnlock: Boolean = false,
  /** What the unlocked file holds, and what it would take the place of. */
  val found: CopyContents? = null,
  val current: CopyContents? = null,
  /** When what is kept was replaced, or null if nothing is kept. */
  val replacedAt: Long? = null,
  val work: DataCopyWork? = null,
  val outcome: DataCopyOutcome? = null,
) {
  val isBusy: Boolean
    get() = work != null
}

class DataCopyViewModel(
  private val dataCopy: DataCopy,
  private val userRepository: UserRepository,
  private val sessionManager: SessionManager,
) : ViewModel() {

  private val _state = MutableStateFlow(DataCopyUiState(replacedAt = dataCopy.replacedAt()))
  val state: StateFlow<DataCopyUiState> = _state.asStateFlow()

  fun onPasswordChange(value: String) = _state.update { it.copy(password = value, passwordError = null) }

  fun onConfirmationChange(value: String) = _state.update { it.copy(confirmation = value, confirmationError = null) }

  fun onFilePasswordChange(value: String) = _state.update { it.copy(filePassword = value, cannotUnlock = false) }

  // ------------------------------------------------------------------ saving

  fun prepare() {
    val now = _state.value
    val passwordError = Validators.validatePassword(now.password)
    val confirmationError = Validators.validatePasswordConfirmation(now.password, now.confirmation)
    _state.update { it.copy(passwordError = passwordError, confirmationError = confirmationError) }
    if (passwordError != null || confirmationError != null) return
    run(DataCopyWork.SAVING, onFailure = DataCopyOutcome.NOT_SAVED) {
      dataCopy.prepare(now.password)
      _state.update { it.copy(askWhere = true) }
    }
  }

  fun onAskedWhere() = _state.update { it.copy(askWhere = false) }

  /** [target] is null when the user closed the file app without choosing. */
  fun saveTo(target: Uri?) {
    if (target == null) {
      dataCopy.forgetPrepared()
      return
    }
    run(DataCopyWork.SAVING, onFailure = DataCopyOutcome.NOT_SAVED) {
      dataCopy.savePreparedTo(target)
      _state.update { it.copy(password = "", confirmation = "", outcome = DataCopyOutcome.SAVED) }
    }
  }

  fun onNoFileApp() {
    dataCopy.forgetPrepared()
    _state.update { it.copy(outcome = DataCopyOutcome.NO_FILE_APP) }
  }

  // ------------------------------------------------------------------ bringing back

  fun choose(source: Uri?) {
    if (source == null) return
    forgetFile()
    run(DataCopyWork.BRINGING_BACK, onFailure = DataCopyOutcome.NOT_A_COPY) {
      dataCopy.receive(source)
      _state.update { it.copy(fileChosen = true) }
    }
  }

  fun unlock() {
    run(DataCopyWork.BRINGING_BACK, onFailure = DataCopyOutcome.NOT_A_COPY) {
      try {
        val found = dataCopy.unlock(_state.value.filePassword)
        val current = dataCopy.contentsNow()
        _state.update { it.copy(found = found, current = current) }
      } catch (e: CannotUnlockException) {
        _state.update { it.copy(cannotUnlock = true) }
      }
    }
  }

  fun bringBack() =
    run(DataCopyWork.BRINGING_BACK, onFailure = DataCopyOutcome.NOT_BROUGHT_BACK) {
      dataCopy.bringBack()
      onReplaced()
    }

  fun putReplacedBack() =
    run(DataCopyWork.PUTTING_BACK, onFailure = DataCopyOutcome.NOT_BROUGHT_BACK) {
      dataCopy.putReplacedBack()
      onReplaced()
    }

  private suspend fun onReplaced() {
    val userId = sessionManager.current().userId
    val stillSignedIn = userId != null && userRepository.findById(userId) != null
    // Signed in as nobody, every screen would be empty for no visible reason.
    if (!stillSignedIn) sessionManager.signOut()
    _state.value =
      DataCopyUiState(
        work = _state.value.work,
        replacedAt = dataCopy.replacedAt(),
        outcome = if (stillSignedIn) DataCopyOutcome.BROUGHT_BACK else DataCopyOutcome.BROUGHT_BACK_SIGN_IN,
      )
  }

  /** Back to before a file was chosen. */
  fun forgetFile() {
    dataCopy.forgetReceived()
    _state.update { it.copy(fileChosen = false, filePassword = "", cannotUnlock = false, found = null, current = null) }
  }

  fun dismissOutcome() = _state.update { it.copy(outcome = null) }

  /** One thing at a time: a second tap must not start the same work again on the same files. */
  private fun run(work: DataCopyWork, onFailure: DataCopyOutcome, block: suspend () -> Unit) {
    if (_state.value.isBusy) return
    _state.update { it.copy(work = work) }
    viewModelScope.launch {
      try {
        block()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.w(TAG, "Copying the data failed", e)
        val outcome =
          when (e) {
            is CopyTooNewException -> DataCopyOutcome.TOO_NEW
            is NotLockedFileException -> DataCopyOutcome.NOT_A_COPY
            else -> onFailure
          }
        _state.update { it.copy(outcome = outcome) }
      } finally {
        _state.update { it.copy(work = null) }
      }
    }
  }

  override fun onCleared() {
    dataCopy.forgetReceived()
  }

  class Factory(
    private val dataCopy: DataCopy,
    private val userRepository: UserRepository,
    private val sessionManager: SessionManager,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      DataCopyViewModel(dataCopy, userRepository, sessionManager) as T
  }

  private companion object {
    const val TAG = "DataCopyViewModel"
  }
}
