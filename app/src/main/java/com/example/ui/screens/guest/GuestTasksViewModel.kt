package com.example.ui.screens.guest

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.repository.TaskRepository
import com.example.data.room.TaskEntity
import com.example.data.session.SessionManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What to say to someone who has just signed in, about tasks posted here without an account. */
sealed interface GuestTasksPrompt {
  /** Whose are [tasks]? */
  data class Ask(val userId: String, val tasks: List<TaskEntity>) : GuestTasksPrompt

  /** [count] of them were moved into the account, which can still be taken back. */
  data class Moved(val userId: String, val count: Int) : GuestTasksPrompt
}

/** What [userId] still has to be asked or told, or null. The app also checks this before it opens. */
internal fun guestTasksPrompt(
  taskRepository: TaskRepository,
  sessionManager: SessionManager,
  userId: String,
): Flow<GuestTasksPrompt?> =
  combine(
    taskRepository.guestTasksFor(userId),
    taskRepository.tasksForOwner(userId),
    sessionManager.guestTaskAnswers(userId),
  ) { guestTasks, ownTasks, answers ->
    // Counted from the tasks themselves: if the app was closed after noting the ids but before
    // moving anything, there is nothing to report and the question is asked again.
    val moved = ownTasks.count { it.id in answers.moved }
    val unanswered = guestTasks.filterNot { it.id in answers.declined }
    when {
      moved > 0 -> GuestTasksPrompt.Moved(userId, moved)
      unanswered.isNotEmpty() -> GuestTasksPrompt.Ask(userId, unanswered)
      else -> null
    }
  }

/**
 * Tasks posted as a guest used to vanish from "My tasks" the moment their owner made an account.
 *
 * They are not moved without asking: several people may use one phone, and the app cannot know which
 * of them posted a guest task.
 */
class GuestTasksViewModel(
  private val taskRepository: TaskRepository,
  private val sessionManager: SessionManager,
) : ViewModel() {

  /** Closed without an answer. Not stored, so the question comes back the next time. */
  private val isPutOff = MutableStateFlow(false)

  @OptIn(ExperimentalCoroutinesApi::class)
  val prompt: StateFlow<GuestTasksPrompt?> =
    sessionManager.session
      .map { it.userId }
      .distinctUntilChanged()
      .flatMapLatest { userId -> if (userId == null) flowOf(null) else promptFor(userId) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  private fun promptFor(userId: String): Flow<GuestTasksPrompt?> =
    combine(guestTasksPrompt(taskRepository, sessionManager, userId), isPutOff) { prompt, later ->
      prompt.takeUnless { later && it is GuestTasksPrompt.Ask }
    }

  /** Exactly the tasks that were shown become theirs, along with a form they had not finished. */
  fun claim(ask: GuestTasksPrompt.Ask) {
    viewModelScope.launch {
      val ids = ask.tasks.map { it.id } + listOfNotNull(taskRepository.guestDraftFor(ask.userId))
      sessionManager.recordGuestTasksMoving(ask.userId, ids)
      taskRepository.claimGuestTasks(ids, ask.userId)
    }
  }

  fun decline(ask: GuestTasksPrompt.Ask) {
    viewModelScope.launch { sessionManager.declineGuestTasks(ask.userId, ask.tasks.map { it.id }) }
  }

  fun putOff() {
    isPutOff.value = true
  }

  fun keep(moved: GuestTasksPrompt.Moved) {
    viewModelScope.launch { sessionManager.clearGuestTasksMoved(moved.userId) }
  }

  /** Puts them back as they were. The question is not asked again straight away. */
  fun undo(moved: GuestTasksPrompt.Moved) {
    isPutOff.value = true
    viewModelScope.launch {
      val ids = sessionManager.guestTaskAnswers(moved.userId).first().moved
      taskRepository.returnToGuest(ids, moved.userId)
      sessionManager.clearGuestTasksMoved(moved.userId)
    }
  }

  class Factory(
    private val taskRepository: TaskRepository,
    private val sessionManager: SessionManager,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = GuestTasksViewModel(taskRepository, sessionManager) as T
  }
}
