package com.example.ui.screens.helper

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.repository.ChatRepository
import com.example.data.repository.SafetyRepository
import com.example.data.repository.TaskRepository
import com.example.data.repository.UserRepository
import com.example.data.room.ChatMessageEntity
import com.example.data.room.ReportReason
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.data.room.isOwnedBy
import com.example.data.session.SessionManager
import com.example.ui.screens.safety.SafetyTarget
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * A job and where this helper stands on it. [task] is null once it has been deleted. [offerPrice] is
 * what they asked for in their offer, and [paid] whether they have marked it as paid.
 */
data class JobView(
  val task: TaskEntity?,
  val standing: JobStanding,
  val offerPrice: Int? = null,
  val paid: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class HelperViewModel(
  private val repository: TaskRepository,
  private val chatRepository: ChatRepository,
  private val userRepository: UserRepository,
  sessionManager: SessionManager,
  private val safetyRepository: SafetyRepository,
) : ViewModel() {

  private fun <T> Flow<T>.asState(initial: T): StateFlow<T> =
    stateIn(viewModelScope, SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS), initial)

  /**
   * Who is helping: the signed-in account, or the guest id. Every list, count and action below is
   * this helper's — before, accepting recorded nobody and every count was the whole phone's.
   */
  val helperId: StateFlow<String> =
    sessionManager.session
      .map { it.ownerId(TaskEntity.GUEST_OWNER_ID) }
      .stateIn(viewModelScope, SharingStarted.Eagerly, TaskEntity.GUEST_OWNER_ID)

  /** Customers this helper has blocked, or who have blocked them. */
  private val apart: Flow<Set<String>> = helperId.flatMapLatest { safetyRepository.apartFrom(it) }

  /** Every posted task, whatever its state, except those of somebody they are kept [apart] from. */
  private val postedTasks: StateFlow<List<TaskEntity>> =
    combine(repository.allPostedTasks, apart) { tasks, apart -> tasks.filterNot { it.ownerId in apart } }
      .asState(emptyList())

  private val offers = helperId.flatMapLatest { repository.offersBy(it) }

  /** The jobs this helper has said they can do. */
  val offeredTaskIds: StateFlow<Set<Int>> =
    offers.map { list -> list.map { it.taskId }.toSet() }.asState(emptySet())

  /** What they asked for in each of those offers; an offer from before prices is absent. */
  val offerPrices: StateFlow<Map<Int, Int>> =
    offers.map { list -> list.mapNotNull { offer -> offer.price?.let { offer.taskId to it } }.toMap() }.asState(emptyMap())

  private val earnings = helperId.flatMapLatest { repository.earningsOf(it) }

  /** The jobs this helper has marked as paid. */
  val paidTaskIds: StateFlow<Set<Int>> =
    earnings.map { list -> list.map { it.taskId }.toSet() }.asState(emptySet())

  /** Jobs open to this helper: not yet taken, and not ones they turned down. */
  val availableTasks: StateFlow<List<TaskEntity>> =
    combine(postedTasks, helperId) { tasks, me -> tasks.filter { it.isOpenFor(me) } }.asState(emptyList())

  /** This helper's world: what is open to them, what they took, and what they declined. */
  val allTasks: StateFlow<List<TaskEntity>> =
    combine(postedTasks, helperId, offeredTaskIds) { tasks, me, offered ->
        tasks.filterFor(TaskTab.ALL, "", helperId = me, offered = offered)
      }
      .asState(emptyList())

  /**
   * Counts derived from the database.
   *
   * The dashboard previously showed ₹1,250 earnings, 142 jobs completed, a 4.9 rating and
   * 95/98/96% bars — none of which came from any data. These are the numbers the app can actually
   * stand behind.
   */
  val stats: StateFlow<HelperStats> =
    combine(repository.allPostedTasks, postedTasks, helperId, earnings) { all, visible, me, paid ->
        // Blocking somebody takes back neither the stars they gave, which customers still see, nor
        // the money.
        visible.toHelperStats(me).copy(rating = all.toHelperStats(me).rating, earnings = all.earningsSummary(me, paid))
      }
      .asState(HelperStats())

  /**
   * Display names for the accounts that posted the visible tasks, so a card can say who it is
   * from instead of the literal text "Customer Name".
   */
  val ownerNames: StateFlow<Map<String, String>> =
    allTasks
      .map { tasks -> tasks.map { it.ownerId }.distinct().sorted() }
      .distinctUntilChanged()
      .map { ids ->
        ids.mapNotNull { id -> userRepository.findById(id)?.let { id to it.fullName } }.toMap()
      }
      .asState(emptyMap())

  /** Mobile numbers of the customers whose jobs this helper holds, so the card can ring them. */
  val ownerMobiles: StateFlow<Map<String, String>> =
    combine(allTasks, helperId) { tasks, me ->
        // Theirs, not merely in their list: a job that went to another helper is in it too.
        tasks.filter { it.status.isActiveEngagement && it.isTakenBy(me) }.map { it.ownerId }.distinct().sorted()
      }
      .distinctUntilChanged()
      .map { ids ->
        ids.mapNotNull { id -> userRepository.findById(id)?.mobile?.takeIf { it.isNotBlank() }?.let { id to it } }.toMap()
      }
      .asState(emptyMap())

  /**
   * One job as this helper sees it, for its own page.
   *
   * Kept apart from [allTasks], which starts out empty: a page restored after the app was closed
   * would have announced that the job was gone before the list had been read.
   */
  fun observeJob(taskId: Int): Flow<JobView> =
    helperId.flatMapLatest { me ->
      combine(repository.observeTask(taskId), repository.offersBy(me), apart, repository.earningsOf(me)) {
        task, offers, apart, paid ->
        val visible = task?.takeUnless { it.ownerId in apart }
        val offer = offers.firstOrNull { it.taskId == taskId }
        JobView(
          task = visible,
          standing = visible?.standingFor(me, offer != null) ?: JobStanding.NONE,
          offerPrice = offer?.price,
          paid = paid.any { it.taskId == taskId },
        )
      }
    }

  // ------------------------------------------------------------------ search vocabulary

  /**
   * Category names in the language currently on screen, keyed by id.
   *
   * Supplied by the UI because a ViewModel cannot resolve a string resource, and search has to
   * match the words the user can actually see. Empty until the first screen reports them, which
   * only means search falls back to the task's own fields for that instant.
   */
  private val _categoryTitles = MutableStateFlow<Map<String, String>>(emptyMap())

  fun onCategoryTitlesChanged(titles: Map<String, String>) {
    if (_categoryTitles.value != titles) _categoryTitles.value = titles
  }

  // ------------------------------------------------------------------ task list filtering

  private val _taskQuery = MutableStateFlow("")
  val taskQuery: StateFlow<String> = _taskQuery.asStateFlow()

  private val _selectedTab = MutableStateFlow(TaskTab.ALL)
  val selectedTab: StateFlow<TaskTab> = _selectedTab.asStateFlow()

  val filteredTasks: StateFlow<List<TaskEntity>> =
    combine(allTasks, _selectedTab, _taskQuery, _categoryTitles, combine(helperId, offeredTaskIds, ::Pair)) {
        tasks,
        tab,
        query,
        titles,
        (me, offered) ->
        tasks.filterFor(tab, query, titles, helperId = me, offered = offered)
      }
      .asState(emptyList())

  fun onTaskQueryChange(query: String) {
    _taskQuery.value = query
  }

  fun onTabSelected(tab: TaskTab) {
    _selectedTab.value = tab
  }

  // ------------------------------------------------------------------ map screen filtering

  private val _mapQuery = MutableStateFlow("")
  val mapQuery: StateFlow<String> = _mapQuery.asStateFlow()

  /** Null means "all categories". */
  private val _mapCategoryId = MutableStateFlow<String?>(null)
  val mapCategoryId: StateFlow<String?> = _mapCategoryId.asStateFlow()

  val mapTasks: StateFlow<List<TaskEntity>> =
    combine(availableTasks, _mapQuery, _mapCategoryId, _categoryTitles) {
        tasks,
        query,
        categoryId,
        titles ->
        tasks.filter {
          (categoryId == null || it.categoryId == categoryId) && it.matchesQuery(query, titles)
        }
      }
      .asState(emptyList())

  fun onMapQueryChange(query: String) {
    _mapQuery.value = query
  }

  fun onMapCategorySelected(categoryId: String?) {
    _mapCategoryId.value = categoryId
  }

  // ------------------------------------------------------------------ chat

  private val _chatQuery = MutableStateFlow("")
  val chatQuery: StateFlow<String> = _chatQuery.asStateFlow()

  val conversations: StateFlow<List<TaskEntity>> =
    combine(postedTasks, helperId, chatRepository.taskIdsWithMessages, _chatQuery, _categoryTitles) {
        tasks, me, withMessages, query, titles ->
        tasks.conversationsFor(me, withMessages.toSet()).filter { it.matchesQuery(query, titles) }
      }
      .asState(emptyList())

  fun onChatQueryChange(query: String) {
    _chatQuery.value = query
  }

  /**
   * Task whose conversation should be opened, set from a job card's "Chat" action so that button
   * does something instead of nothing. Cleared once the chat screen has consumed it.
   */
  private val _pendingChatTaskId = MutableStateFlow<Int?>(null)
  val pendingChatTaskId: StateFlow<Int?> = _pendingChatTaskId.asStateFlow()

  fun requestChat(taskId: Int) {
    _pendingChatTaskId.value = taskId
  }

  fun consumePendingChat() {
    _pendingChatTaskId.value = null
  }

  fun getChatMessages(taskId: Int): Flow<List<ChatMessageEntity>> =
    chatRepository.getMessagesForTask(taskId)

  fun sendMessage(taskId: Int, text: String) {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return
    viewModelScope.launch {
      chatRepository.sendMessage(taskId, ChatRepository.SENDER_WORKER, trimmed)
    }
  }

  // ------------------------------------------------------------------ task actions

  /** The customer chooses by who is offering, and a guest is nobody they could tell apart. */
  val canOffer: Boolean
    get() = helperId.value != TaskEntity.GUEST_OWNER_ID

  /**
   * "I can do it". Asks for the job rather than taking it: the customer sees who is offering and
   * picks one, and only that helper gets the address and the number. Doing it again changes [price].
   */
  fun offerToHelp(task: TaskEntity, price: Int) {
    if (!canOffer) return
    viewModelScope.launch { repository.offerToHelp(task.id, helperId.value, price) }
  }

  /** Asks the customer for a different price on a job this helper holds. */
  fun proposePrice(task: TaskEntity, price: Int) {
    viewModelScope.launch { repository.proposePrice(task.id, helperId.value, price) }
  }

  fun withdrawProposal(task: TaskEntity) {
    viewModelScope.launch { repository.withdrawProposal(task.id, helperId.value) }
  }

  /** The customer paid the agreed price, or, with [paid] false, that was tapped by mistake. */
  fun setPaid(task: TaskEntity, paid: Boolean) {
    viewModelScope.launch {
      if (paid) repository.markPaid(task.id, helperId.value) else repository.undoPaid(task.id, helperId.value)
    }
  }

  fun withdrawOffer(task: TaskEntity) {
    viewModelScope.launch { repository.withdrawOffer(task.id, helperId.value) }
  }

  /** "I can't do this job": gives a taken job back, so the customer is not left waiting. */
  fun releaseTask(task: TaskEntity) {
    viewModelScope.launch { repository.releaseByHelper(task.id, helperId.value) }
  }

  /**
   * "Not for me": hides the job from this helper only. It used to set the task to `REJECTED`,
   * which took it off every helper's list while the customer was still told no one had taken it.
   */
  fun rejectTask(task: TaskEntity) {
    viewModelScope.launch { repository.declineJob(task.id, helperId.value) }
  }

  fun startTask(task: TaskEntity) = updateStatus(task, TaskStatus.IN_PROGRESS)

  fun completeTask(task: TaskEntity) = updateStatus(task, TaskStatus.COMPLETED)

  private fun updateStatus(task: TaskEntity, status: TaskStatus) {
    viewModelScope.launch { repository.updateTaskStatus(task, status) }
  }

  // ------------------------------------------------------------------ safety

  /** Whether somebody else is behind [task], so there is a person to report. */
  fun canReport(task: TaskEntity): Boolean =
    SafetyRepository.canReport(task.ownerId) && !task.isOwnedBy(helperId.value)

  /** The customer behind [task], for the report dialog. */
  fun safetyTarget(task: TaskEntity) =
    SafetyTarget(
      userId = task.ownerId,
      name = ownerNames.value[task.ownerId],
      taskId = task.id,
      activeJob = task.status.isActiveEngagement && task.isTakenBy(helperId.value),
    )

  fun reportAndBlock(target: SafetyTarget, reason: ReportReason?, details: String, block: Boolean) {
    viewModelScope.launch {
      safetyRepository.submit(helperId.value, target.userId, target.taskId, reason, details, block)
    }
  }

  class Factory(
    private val repository: TaskRepository,
    private val chatRepository: ChatRepository,
    private val userRepository: UserRepository,
    private val sessionManager: SessionManager,
    private val safetyRepository: SafetyRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(HelperViewModel::class.java)) {
        return HelperViewModel(repository, chatRepository, userRepository, sessionManager, safetyRepository) as T
      }
      throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
  }

  private companion object {
    const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
  }
}
