package com.example.ui.screens.mytasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.media.TaskPhotoStore
import com.example.data.repository.ChatRepository
import com.example.data.repository.TaskRepository
import com.example.data.repository.UserRepository
import com.example.data.room.CancelReason
import com.example.data.room.ChatMessageEntity
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.data.room.photoUriList
import com.example.data.room.skillIds
import com.example.data.session.SessionManager
import com.example.ui.format.RatingSummary
import com.example.ui.format.awaitsCustomerConfirmation
import com.example.ui.format.isCancellableByCustomer
import com.example.ui.format.isDeletableByCustomer
import com.example.ui.format.ratingSummaryOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The helper who took a task, as the customer sees them: who they are, how to reach them, and what
 * other customers have said. [mobile] is null for a helper using the app as a guest, who has none.
 */
data class AssignedHelper(
  val name: String?,
  val mobile: String?,
  val skills: List<String>,
  val about: String?,
  val rating: RatingSummary?,
)

/**
 * The customer's own tasks, and the conversation on each one.
 *
 * Before this existed a posted task simply disappeared: the wizard ended on a success screen whose
 * only exit was "Return to Home", and nothing in the app ever showed the customer what they had
 * asked for or what became of it. Chat had the same shape — the worker could open a thread, the
 * customer had no way in at all, so every conversation was one-sided.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MyTasksViewModel(
  private val taskRepository: TaskRepository,
  private val chatRepository: ChatRepository,
  sessionManager: SessionManager,
  private val photoStore: TaskPhotoStore? = null,
  private val userRepository: UserRepository? = null,
) : ViewModel() {

  /**
   * Whose tasks to show.
   *
   * Follows the session rather than being read once: signing in or out while the screen is open
   * must swap the list, not keep showing the previous account's tasks.
   */
  private val ownerId: StateFlow<String> =
    sessionManager.session
      .map { it.ownerId(TaskEntity.GUEST_OWNER_ID) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TaskEntity.GUEST_OWNER_ID)

  val tasks: StateFlow<List<TaskEntity>> =
    ownerId
      .flatMapLatest { taskRepository.tasksForOwner(it) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  /** Which task's detail is open, or null on the list. */
  private val _openTaskId = MutableStateFlow<Int?>(null)
  val openTaskId: StateFlow<Int?> = _openTaskId

  /**
   * The open task, read from the database rather than captured from the list.
   *
   * The worker can accept or complete it while the customer is looking at it, and the status has
   * to follow. Emits null when the row is gone or the task is closed, which is how the detail
   * screen knows to go away. Closing used to switch to an empty flow, which emits nothing, so the
   * last task stayed here and neither back button could leave the screen.
   */
  val openTask: StateFlow<TaskEntity?> =
    _openTaskId
      .flatMapLatest { id -> if (id == null) flowOf(null) else taskRepository.observeTask(id) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  val messages: StateFlow<List<ChatMessageEntity>> =
    _openTaskId
      .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else chatRepository.getMessagesForTask(id) }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  /**
   * Who took the open task. Null until someone has, and for tasks from before v4, which never
   * recorded it.
   */
  val assignedHelper: StateFlow<AssignedHelper?> =
    openTask
      .map { it?.acceptedByHelperId }
      .distinctUntilChanged()
      .flatMapLatest { helperId ->
        if (helperId == null) {
          flowOf(null)
        } else {
          val users = userRepository
          val profile = if (users == null) flowOf(null) else users.observeUser(helperId)
          combine(profile, taskRepository.ratingsFor(helperId)) { user, ratings ->
            AssignedHelper(
              name = user?.fullName,
              mobile = user?.mobile?.takeIf { it.isNotBlank() },
              skills = user?.skillIds().orEmpty(),
              about = user?.about?.trim()?.takeIf { it.isNotEmpty() },
              rating = ratingSummaryOf(ratings),
            )
          }
        }
      }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  fun openTask(taskId: Int) {
    _openTaskId.value = taskId
  }

  fun closeTask() {
    _openTaskId.value = null
  }

  /** Sends as the customer, so the worker's thread shows it on the other side. */
  fun sendMessage(text: String) {
    val taskId = _openTaskId.value ?: return
    val body = text.trim()
    if (body.isEmpty()) return
    viewModelScope.launch {
      chatRepository.sendMessage(taskId, ChatRepository.SENDER_CUSTOMER, body)
    }
  }

  /**
   * Calls the task off.
   *
   * Guarded on the current row rather than on what the list showed, because a worker may have
   * finished it in the meantime. A helper who had taken it stays on the row, so it shows up on
   * their side as cancelled, with the reason.
   */
  fun cancelOpenTask(reason: CancelReason? = null) {
    val task = openTask.value ?: return
    if (!isCancellableByCustomer(task.status)) return
    viewModelScope.launch {
      taskRepository.updateTask(task.copy(status = TaskStatus.CANCELLED, cancelReason = reason?.storageValue))
    }
  }

  /** Takes the current helper off the open task and offers it to everyone else again. */
  fun findAnotherHelper() {
    val task = openTask.value ?: return
    if (!task.status.isActiveEngagement) return
    viewModelScope.launch { taskRepository.replaceHelper(task.id) }
  }

  /**
   * The customer agrees the work is done, and says how it went.
   *
   * "Done" used to be whatever the helper said it was. The rating is what other customers see on
   * this helper's card, so it is only taken from the person the work was done for.
   */
  fun confirmCompletion(rating: Int, review: String) {
    val task = openTask.value ?: return
    if (!awaitsCustomerConfirmation(task) || rating !in 1..5) return
    viewModelScope.launch {
      taskRepository.updateTask(
        task.copy(
          rating = rating,
          review = review.trim().take(MAX_REVIEW_LENGTH).ifEmpty { null },
          confirmedAt = System.currentTimeMillis(),
        )
      )
    }
  }

  /** The helper marked it done but it is not: back to in progress, so they can finish it. */
  fun reopenTask() {
    val task = openTask.value ?: return
    if (!awaitsCustomerConfirmation(task)) return
    viewModelScope.launch { taskRepository.updateTaskStatus(task, TaskStatus.IN_PROGRESS) }
  }

  /**
   * Removes the open task, its conversation and its photos, then returns to the list.
   *
   * Guarded on the current row for the same reason as [cancelOpenTask]: a helper may have taken the
   * task since the screen was drawn.
   */
  fun deleteOpenTask() {
    val task = openTask.value ?: return
    if (!isDeletableByCustomer(task.status)) return
    closeTask()
    viewModelScope.launch {
      taskRepository.deleteTask(task.id)
      // The copies belong to this task alone; nothing else points at them once the row is gone.
      photoStore?.deleteAll(task.photoUriList())
    }
  }

  class Factory(
    private val taskRepository: TaskRepository,
    private val chatRepository: ChatRepository,
    private val sessionManager: SessionManager,
    private val photoStore: TaskPhotoStore? = null,
    private val userRepository: UserRepository? = null,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      MyTasksViewModel(taskRepository, chatRepository, sessionManager, photoStore, userRepository) as T
  }

  companion object {
    const val MAX_REVIEW_LENGTH = 500
  }
}
