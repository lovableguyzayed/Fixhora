package com.example.data.repository

import com.example.data.room.TaskDao
import com.example.data.room.TaskEntity
import kotlinx.coroutines.flow.Flow

class TaskRepository(private val taskDao: TaskDao) {
    val completedTasks: Flow<List<TaskEntity>> = taskDao.getTasksByStatus("submitted")
    val allTasks: Flow<List<TaskEntity>> = taskDao.getAllTasks()

    /** Removes the 100 sample tasks that older builds inserted. Tasks and drafts typed by the user stay. */
    suspend fun removeSampleTasks() = taskDao.deleteSampleTasks()

    suspend fun getDraftTask(): TaskEntity? = taskDao.getDraftTask()

    suspend fun saveDraft(task: TaskEntity) {
        val existingDraft = taskDao.getDraftTask()
        if (existingDraft != null) {
            taskDao.updateTask(task.copy(id = existingDraft.id))
        } else {
            taskDao.insertTask(task)
        }
    }

    suspend fun submitTask(task: TaskEntity) {
        taskDao.insertTask(task.copy(status = "submitted"))
        // Delete the draft after submission
        val draft = taskDao.getDraftTask()
        if (draft != null) {
            taskDao.deleteTaskById(draft.id)
        }
    }

    suspend fun updateTaskStatus(task: TaskEntity, newStatus: String) {
        taskDao.updateTask(task.copy(status = newStatus))
    }
}
