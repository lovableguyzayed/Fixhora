package com.example.ui.screens.safety

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.repository.SafetyRepository
import com.example.data.repository.UserRepository
import com.example.data.room.ReportEntity
import com.example.data.room.TaskEntity
import com.example.data.session.SessionManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Somebody blocked or reported. [name] is null when there is no account by that id, or no longer. */
data class SafetyPerson(val userId: String, val name: String?)

data class SafetyReport(val report: ReportEntity, val about: SafetyPerson)

data class SafetyUiState(val blocked: List<SafetyPerson> = emptyList(), val reports: List<SafetyReport> = emptyList())

/** What this person has blocked and reported, so that both can be looked at again and undone. */
@OptIn(ExperimentalCoroutinesApi::class)
class SafetyViewModel(
  private val safetyRepository: SafetyRepository,
  private val userRepository: UserRepository,
  sessionManager: SessionManager,
) : ViewModel() {

  private val userId: StateFlow<String> =
    sessionManager.session
      .map { it.ownerId(TaskEntity.GUEST_OWNER_ID) }
      .stateIn(viewModelScope, SharingStarted.Eagerly, TaskEntity.GUEST_OWNER_ID)

  val state: StateFlow<SafetyUiState> =
    userId
      .flatMapLatest { me -> combine(safetyRepository.blocksBy(me), safetyRepository.reportsBy(me), ::Pair) }
      .map { (blocks, reports) ->
        SafetyUiState(
          blocked = blocks.map { person(it.blockedId) },
          reports = reports.map { SafetyReport(it, person(it.reportedId)) },
        )
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SafetyUiState())

  private suspend fun person(id: String) = SafetyPerson(id, userRepository.findById(id)?.fullName)

  fun unblock(blockedId: String) {
    viewModelScope.launch { safetyRepository.unblock(userId.value, blockedId) }
  }

  fun deleteReport(reportId: Int) {
    viewModelScope.launch { safetyRepository.deleteReport(reportId, userId.value) }
  }

  class Factory(
    private val safetyRepository: SafetyRepository,
    private val userRepository: UserRepository,
    private val sessionManager: SessionManager,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      SafetyViewModel(safetyRepository, userRepository, sessionManager) as T
  }
}
