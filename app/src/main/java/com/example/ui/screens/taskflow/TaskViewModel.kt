package com.example.ui.screens.taskflow

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.location.AddressSuggestion
import com.example.data.location.LocationOutcome
import com.example.data.location.LocationProvider
import com.example.data.media.TaskPhotoStore
import com.example.data.repository.TaskRepository
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.data.room.TimeSlot
import com.example.data.room.joinPhotoUris
import com.example.data.room.photoUriList
import com.example.data.session.SessionManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What happened the last time the app tried to read the device's location. */
enum class LocationFetchState {
  IDLE,
  RESOLVING,
  PERMISSION_REQUIRED,
  SERVICES_DISABLED,
  UNAVAILABLE,
  NO_ADDRESS_FOUND,
}

/** Where a "Post Task" press has got to. Navigation waits on [SUCCESS]. */
enum class SubmitState {
  IDLE,
  SUBMITTING,
  SUCCESS,
  ERROR,
}

data class TaskDraftState(
  val categoryId: String? = null,
  val searchCategoryQuery: String = "",
  val locationQuery: String = "",
  val useCurrentLocation: Boolean = true,
  val latitude: Double? = null,
  val longitude: Double? = null,
  val selectedDistance: Int = 5,
  val descriptionTitle: String = "",
  val descriptionDetails: String = "",
  val minBudget: String = "",
  val maxBudget: String = "",
  val photoUris: List<String> = emptyList(),
  /** Epoch day the work is wanted, or null for "any day". */
  val scheduledDate: Long? = null,
  val timeSlot: TimeSlot? = null,
  /** House or flat number and building; shown to the helper only once they take the job. */
  val addressLine: String = "",
  val landmark: String = "",
)

class TaskViewModel(
  private val repository: TaskRepository,
  private val sessionManager: SessionManager,
  private val photoStore: TaskPhotoStore,
  private val locationProvider: LocationProvider,
) : ViewModel() {

  private val _uiState = MutableStateFlow(TaskDraftState())
  val uiState: StateFlow<TaskDraftState> = _uiState.asStateFlow()

  private val _submitState = MutableStateFlow(SubmitState.IDLE)
  val submitState: StateFlow<SubmitState> = _submitState.asStateFlow()

  private val _isImportingPhotos = MutableStateFlow(false)
  val isImportingPhotos: StateFlow<Boolean> = _isImportingPhotos.asStateFlow()

  private val _locationFetchState = MutableStateFlow(LocationFetchState.IDLE)
  val locationFetchState: StateFlow<LocationFetchState> = _locationFetchState.asStateFlow()

  private val _addressSuggestions = MutableStateFlow<List<AddressSuggestion>>(emptyList())
  val addressSuggestions: StateFlow<List<AddressSuggestion>> = _addressSuggestions.asStateFlow()

  /** Whose draft this is. Null until the session has been read for the first time. */
  private var ownerId: String? = null

  /** The address the last location fix filled in, so switching location off can take it back out. */
  private var resolvedAddress: String? = null

  private var saveJob: Job? = null
  private var searchJob: Job? = null

  init {
    viewModelScope.launch {
      sessionManager.session.collect { session ->
        val resolved = session.ownerId(TaskEntity.GUEST_OWNER_ID)
        if (resolved != ownerId) {
          // Signing in or out swaps which draft belongs to this device, so reload rather than
          // keeping the previous account's in-progress task on screen.
          // What the form held before this load. On the first one that is an empty form, whatever
          // has been typed since.
          val before = if (ownerId == null) TaskDraftState() else _uiState.value
          ownerId = resolved
          loadDraft(resolved, before)
        }
      }
    }
  }

  private suspend fun loadDraft(forOwnerId: String, before: TaskDraftState) {
    try {
      val draft = repository.getDraftTask(forOwnerId)
      if (draft == null) {
        // Empties the form only if nobody has touched it while the draft was being looked up. It
        // used to be emptied regardless, and a task typed in that moment was posted blank.
        _uiState.compareAndSet(before, TaskDraftState())
      } else {
        _uiState.value =
          TaskDraftState(
            categoryId = draft.categoryId,
            locationQuery = draft.locationQuery,
            useCurrentLocation = draft.useCurrentLocation,
            latitude = draft.latitude,
            longitude = draft.longitude,
            selectedDistance = draft.selectedDistance,
            descriptionTitle = draft.descriptionTitle,
            descriptionDetails = draft.descriptionDetails,
            minBudget = draft.minBudget,
            maxBudget = draft.maxBudget,
            photoUris = draft.photoUriList(),
            scheduledDate = draft.scheduledDate,
            timeSlot = TimeSlot.fromStorage(draft.timeSlot),
            addressLine = draft.addressLine.orEmpty(),
            landmark = draft.landmark.orEmpty(),
          )
        }
    } catch (e: Exception) {
      // A failed draft restore must not block task creation; the user simply starts fresh.
      e.printStackTrace()
    }
  }

  private fun toEntity(state: TaskDraftState, status: TaskStatus) =
    TaskEntity(
      status = status,
      ownerId = ownerId ?: TaskEntity.GUEST_OWNER_ID,
      categoryId = state.categoryId,
      locationQuery = state.locationQuery,
      useCurrentLocation = state.useCurrentLocation,
      latitude = state.latitude,
      longitude = state.longitude,
      selectedDistance = state.selectedDistance,
      descriptionTitle = state.descriptionTitle,
      descriptionDetails = state.descriptionDetails,
      minBudget = state.minBudget,
      maxBudget = state.maxBudget,
      photoUris = state.photoUris.joinPhotoUris(),
      scheduledDate = state.scheduledDate,
      timeSlot = state.timeSlot?.storageValue,
      addressLine = state.addressLine.trim().ifEmpty { null },
      landmark = state.landmark.trim().ifEmpty { null },
    )

  /** Debounced so that typing does not queue a database write per keystroke. */
  private fun saveDraft() {
    // Editing means a new task has begun, even if the last success was never shown because the
    // customer switched tabs while it was being written.
    onSubmitHandled()
    val currentState = _uiState.value
    saveJob?.cancel()
    saveJob =
      viewModelScope.launch {
        delay(AUTOSAVE_DEBOUNCE_MS)
        try {
          repository.saveDraft(toEntity(currentState, TaskStatus.DRAFT))
        } catch (e: Exception) {
          e.printStackTrace()
        }
      }
  }

  /**
   * Posts the task and reports the outcome through [submitState].
   *
   * The screen navigates on [SubmitState.SUCCESS] rather than on the button press, so a failed
   * write can no longer show the user a "Task posted successfully!" screen for a task that was
   * never saved.
   */
  fun submitTask() {
    if (_submitState.value == SubmitState.SUBMITTING) return
    val currentState = _uiState.value
    // A debounced autosave still in flight would otherwise land after the draft has been
    // promoted and recreate it, leaving the user with a stale draft they never asked for.
    saveJob?.cancel()
    _submitState.value = SubmitState.SUBMITTING
    viewModelScope.launch {
      _submitState.value =
        try {
          repository.submitTask(toEntity(currentState, TaskStatus.SUBMITTED))
          clearDraft()
          SubmitState.SUCCESS
        } catch (e: Exception) {
          e.printStackTrace()
          SubmitState.ERROR
        }
    }
  }

  /**
   * Called once the success screen is on its way.
   *
   * This view model outlives the wizard: it stays while the customer moves between "Post a task"
   * and "My tasks". Left at [SubmitState.SUCCESS], the state made the review step of the *next* task
   * jump straight to "Task posted" with nothing posted, and the task stayed behind as a draft.
   */
  fun onSubmitHandled() {
    if (_submitState.value == SubmitState.SUCCESS) _submitState.value = SubmitState.IDLE
  }

  /** Clears a failed submission so the user can correct something and try again. */
  fun dismissSubmitError() {
    if (_submitState.value == SubmitState.ERROR) _submitState.value = SubmitState.IDLE
  }

  fun updateCategory(categoryId: String) {
    _uiState.update { it.copy(categoryId = categoryId) }
    saveDraft()
  }

  fun updateSchedule(scheduledDate: Long?, timeSlot: TimeSlot?) {
    _uiState.update { it.copy(scheduledDate = scheduledDate, timeSlot = timeSlot) }
    saveDraft()
  }

  fun updateAddressDetails(addressLine: String, landmark: String) {
    _uiState.update { it.copy(addressLine = addressLine, landmark = landmark) }
    saveDraft()
  }

  fun updateSearchCategoryQuery(query: String) {
    // Transient UI filter, not part of the task: deliberately not persisted.
    _uiState.update { it.copy(searchCategoryQuery = query) }
  }

  /**
   * A typed address is a different place from whatever the last fix resolved to, so the stored
   * coordinates are cleared until the user picks a suggestion that carries new ones.
   */
  fun updateLocationQuery(query: String) {
    _uiState.update {
      it.copy(locationQuery = query, latitude = null, longitude = null, useCurrentLocation = false)
    }
    _locationFetchState.value = LocationFetchState.IDLE
    saveDraft()
    scheduleAddressSearch(query)
  }

  fun selectSuggestion(suggestion: AddressSuggestion) {
    searchJob?.cancel()
    _addressSuggestions.value = emptyList()
    _uiState.update {
      it.copy(
        locationQuery = suggestion.label,
        latitude = suggestion.latitude,
        longitude = suggestion.longitude,
        useCurrentLocation = false,
      )
    }
    saveDraft()
  }

  fun dismissAddressSuggestions() {
    searchJob?.cancel()
    _addressSuggestions.value = emptyList()
  }

  /** Debounced so that typing an address does not fire a geocoder lookup per keystroke. */
  private fun scheduleAddressSearch(query: String) {
    searchJob?.cancel()
    if (query.isBlank()) {
      _addressSuggestions.value = emptyList()
      return
    }
    searchJob =
      viewModelScope.launch {
        delay(ADDRESS_SEARCH_DEBOUNCE_MS)
        _addressSuggestions.value =
          try {
            locationProvider.searchAddresses(query)
          } catch (e: Exception) {
            emptyList()
          }
      }
  }

  /**
   * Reads the real device location and fills in the address.
   *
   * Turning the switch on no longer implies a location: until a fix actually resolves, the task
   * has no address. Previously the screen displayed a hardcoded "Sector 62, Noida" that was then
   * carried into the review screen and the helper feed as though it were the user's address.
   */
  fun useCurrentLocation() {
    if (_locationFetchState.value == LocationFetchState.RESOLVING) return
    searchJob?.cancel()
    _addressSuggestions.value = emptyList()
    _locationFetchState.value = LocationFetchState.RESOLVING
    viewModelScope.launch {
      when (val outcome = locationProvider.currentLocation()) {
        is LocationOutcome.Resolved -> {
          resolvedAddress = outcome.address
          _uiState.update {
            it.copy(
              useCurrentLocation = true,
              latitude = outcome.latitude,
              longitude = outcome.longitude,
              locationQuery = outcome.address ?: it.locationQuery,
            )
          }
          _locationFetchState.value =
            if (outcome.address == null) {
              // Coordinates without a readable address still locate the task; the user just has
              // to type the address themselves.
              LocationFetchState.NO_ADDRESS_FOUND
            } else {
              LocationFetchState.IDLE
            }
          saveDraft()
        }
        LocationOutcome.PermissionMissing -> {
          _uiState.update { it.copy(useCurrentLocation = false) }
          _locationFetchState.value = LocationFetchState.PERMISSION_REQUIRED
        }
        LocationOutcome.LocationDisabled -> {
          _uiState.update { it.copy(useCurrentLocation = false) }
          _locationFetchState.value = LocationFetchState.SERVICES_DISABLED
        }
        LocationOutcome.Unavailable -> {
          _uiState.update { it.copy(useCurrentLocation = false) }
          _locationFetchState.value = LocationFetchState.UNAVAILABLE
        }
      }
    }
  }

  /**
   * Forgets the position as well as the switch. The coordinates used to stay in the task after the
   * switch went off, so the customer's home was still pinned on every helper's map. An address the
   * customer typed themselves is kept.
   */
  fun stopUsingCurrentLocation() {
    val filledIn = resolvedAddress
    resolvedAddress = null
    _uiState.update {
      it.copy(
        useCurrentLocation = false,
        latitude = null,
        longitude = null,
        locationQuery = if (filledIn != null && it.locationQuery == filledIn) "" else it.locationQuery,
      )
    }
    _locationFetchState.value = LocationFetchState.IDLE
    saveDraft()
  }

  fun hasLocationPermission(): Boolean = locationProvider.hasPermission()

  fun updateSelectedDistance(distance: Int) {
    _uiState.update { it.copy(selectedDistance = distance) }
    saveDraft()
  }

  /**
   * Copies picked photos into app storage and attaches the copies.
   *
   * Importing happens here rather than in the picker callback because copying is file I/O and the
   * callback runs on the main thread.
   */
  fun importPhotos(uris: List<Uri>) {
    if (uris.isEmpty()) return
    viewModelScope.launch {
      _isImportingPhotos.value = true
      try {
        val room = MAX_PHOTOS - _uiState.value.photoUris.size
        uris.take(room.coerceAtLeast(0)).forEach { uri ->
          photoStore.import(uri)?.let { stored ->
            _uiState.update { it.copy(photoUris = it.photoUris + stored) }
          }
        }
        saveDraft()
      } finally {
        _isImportingPhotos.value = false
      }
    }
  }

  fun removePhotoUri(uri: String) {
    _uiState.update { it.copy(photoUris = it.photoUris - uri) }
    saveDraft()
    // The stored copy is ours, so removing the thumbnail must reclaim the disk space too.
    viewModelScope.launch { photoStore.delete(uri) }
  }

  fun updateDescription(title: String, details: String) {
    _uiState.update { it.copy(descriptionTitle = title, descriptionDetails = details) }
    saveDraft()
  }

  fun updateBudget(min: String, max: String) {
    _uiState.update { it.copy(minBudget = min, maxBudget = max) }
    saveDraft()
  }

  fun clearDraft() {
    _uiState.value = TaskDraftState()
  }

  /** True once the user has entered anything worth warning them about losing. */
  fun hasUnsavedContent(): Boolean =
    with(_uiState.value) {
      categoryId != null ||
        locationQuery.isNotBlank() ||
        descriptionTitle.isNotBlank() ||
        descriptionDetails.isNotBlank() ||
        minBudget.isNotBlank() ||
        maxBudget.isNotBlank() ||
        photoUris.isNotEmpty() ||
        scheduledDate != null ||
        timeSlot != null ||
        addressLine.isNotBlank() ||
        landmark.isNotBlank()
    }

  /** Abandons the draft: clears the form, deletes the row, and reclaims the copied photos. */
  fun discardDraft() {
    val photos = _uiState.value.photoUris
    val owner = ownerId ?: TaskEntity.GUEST_OWNER_ID
    saveJob?.cancel()
    clearDraft()
    viewModelScope.launch {
      try {
        repository.discardDraft(owner)
        photoStore.deleteAll(photos)
      } catch (e: Exception) {
        e.printStackTrace()
      }
    }
  }

  class Factory(
    private val repository: TaskRepository,
    private val sessionManager: SessionManager,
    private val photoStore: TaskPhotoStore,
    private val locationProvider: LocationProvider,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      if (modelClass.isAssignableFrom(TaskViewModel::class.java)) {
        return TaskViewModel(repository, sessionManager, photoStore, locationProvider) as T
      }
      throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
  }

  companion object {
    const val MAX_PHOTOS = 5
    private const val AUTOSAVE_DEBOUNCE_MS = 500L
    private const val ADDRESS_SEARCH_DEBOUNCE_MS = 450L

    /** Distances offered by the service-area picker, in kilometres. */
    val DISTANCE_OPTIONS_KM = listOf(5, 10, 25, 50)
  }
}
