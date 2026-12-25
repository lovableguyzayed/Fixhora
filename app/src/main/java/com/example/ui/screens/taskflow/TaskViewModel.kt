package com.example.ui.screens.taskflow

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.repository.TaskRepository
import com.example.data.room.TaskEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TaskDraftState(
    val categoryId: String? = null,
    val searchCategoryQuery: String = "",
    val locationQuery: String = "",
    val useCurrentLocation: Boolean = false,
    val selectedDistance: Int = 5,
    val descriptionTitle: String = "",
    val descriptionDetails: String = "",
    val minBudget: String = "",
    val maxBudget: String = "",
    val photoUris: List<String> = emptyList(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val neededOn: String = "",
    val neededTime: String = "any",
    val customerName: String = "",
    val customerPhone: String = ""
) {
    /** What still has to be filled in before the task can be posted. */
    fun missingFields(): List<String> = buildList {
        if (categoryId == null) add("category")
        if (locationQuery.isBlank()) add("area")
        if (descriptionTitle.isBlank()) add("task title")
        if (neededOn.isBlank() || isPastDay(neededOn)) add("day")
        if (customerName.isBlank()) add("your name")
        if (!isValidMobile(customerPhone)) add("mobile number")
    }

    fun toEntity(status: String) = TaskEntity(
        status = status,
        categoryId = categoryId,
        locationQuery = locationQuery.trim(),
        useCurrentLocation = useCurrentLocation,
        selectedDistance = selectedDistance,
        descriptionTitle = descriptionTitle,
        descriptionDetails = descriptionDetails,
        minBudget = minBudget,
        maxBudget = maxBudget,
        photoUris = photoUris.joinToString(","),
        neededOn = neededOn,
        neededTime = neededTime,
        customerName = customerName.trim(),
        customerPhone = customerPhone,
        latitude = latitude,
        longitude = longitude
    )
}

sealed interface SubmitState {
    data object Idle : SubmitState
    data object Saving : SubmitState
    data class Failed(val message: String) : SubmitState
}

class TaskViewModel(private val repository: TaskRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(TaskDraftState())
    val uiState: StateFlow<TaskDraftState> = _uiState.asStateFlow()

    private val _submitState = MutableStateFlow<SubmitState>(SubmitState.Idle)
    val submitState: StateFlow<SubmitState> = _submitState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.removeSampleTasks()
        }
        viewModelScope.launch {
            try {
                val draft = repository.getDraftTask()
                if (draft != null) {
                    _uiState.value = TaskDraftState(
                        categoryId = draft.categoryId,
                        locationQuery = draft.locationQuery,
                        useCurrentLocation = draft.useCurrentLocation,
                        selectedDistance = draft.selectedDistance,
                        descriptionTitle = draft.descriptionTitle,
                        descriptionDetails = draft.descriptionDetails,
                        minBudget = draft.minBudget,
                        maxBudget = draft.maxBudget,
                        photoUris = if (draft.photoUris.isNotBlank()) draft.photoUris.split(",") else emptyList(),
                        latitude = draft.latitude,
                        longitude = draft.longitude,
                        neededOn = if (isPastDay(draft.neededOn)) "" else draft.neededOn,
                        neededTime = draft.neededTime,
                        customerName = draft.customerName,
                        customerPhone = draft.customerPhone
                    )
                }
                val current = _uiState.value
                if (current.customerName.isBlank() && current.customerPhone.isBlank()) {
                    repository.getLastTaskWithContact()?.let { last ->
                        _uiState.update { it.copy(customerName = last.customerName, customerPhone = last.customerPhone) }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private var saveJob: kotlinx.coroutines.Job? = null

    private fun saveDraft() {
        val currentState = _uiState.value
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            kotlinx.coroutines.delay(500)
            try {
                repository.saveDraft(currentState.toEntity("draft"))
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    /** Saves the task and calls [onSaved] only when it really is saved. */
    fun submitTask(onSaved: () -> Unit) {
        if (_submitState.value == SubmitState.Saving) return
        val currentState = _uiState.value
        val missing = currentState.missingFields()
        if (missing.isNotEmpty()) {
            _submitState.value = SubmitState.Failed("Please add: ${missing.joinToString(", ")}")
            return
        }
        _submitState.value = SubmitState.Saving
        viewModelScope.launch {
            try {
                // A draft save that is still waiting would bring the draft back after posting.
                saveJob?.cancelAndJoin()
                repository.submitTask(currentState.toEntity("submitted"))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                e.printStackTrace()
                _submitState.value = SubmitState.Failed("Task was not saved. Please try again.")
                return@launch
            }
            clearDraft()
            _submitState.value = SubmitState.Idle
            onSaved()
        }
    }

    fun clearSubmitError() {
        if (_submitState.value is SubmitState.Failed) _submitState.value = SubmitState.Idle
    }

    fun updateCategory(categoryId: String) {
        _uiState.update { it.copy(categoryId = categoryId) }
        saveDraft()
    }

    fun updateSearchCategoryQuery(query: String) {
        _uiState.update { it.copy(searchCategoryQuery = query) }
    }

    /** The user typed an area, so any GPS position no longer belongs to it. */
    fun updateLocationQuery(query: String) {
        _uiState.update { it.copy(locationQuery = query, useCurrentLocation = false, latitude = null, longitude = null) }
        saveDraft()
    }

    fun setCurrentLocation(latitude: Double, longitude: Double, area: String) {
        _uiState.update { it.copy(locationQuery = area.ifBlank { it.locationQuery }, useCurrentLocation = true, latitude = latitude, longitude = longitude) }
        saveDraft()
    }

    fun updateNeeded(day: String, dayPart: String) {
        _uiState.update { it.copy(neededOn = day, neededTime = dayPart) }
        saveDraft()
    }

    fun updateContact(name: String, phone: String) {
        _uiState.update { it.copy(customerName = name, customerPhone = phone) }
        saveDraft()
    }

    fun updateSelectedDistance(distance: Int) {
        _uiState.update { it.copy(selectedDistance = distance) }
        saveDraft()
    }

    fun addPhotoUri(uri: String) {
        _uiState.update { it.copy(photoUris = it.photoUris + uri) }
        saveDraft()
    }

    fun removePhotoUri(uri: String) {
        _uiState.update { it.copy(photoUris = it.photoUris - uri) }
        saveDraft()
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
        // Keep the contact details for the next task.
        _uiState.update { TaskDraftState(customerName = it.customerName, customerPhone = it.customerPhone) }
    }

    class Factory(private val repository: TaskRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(TaskViewModel::class.java)) {
                return TaskViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
