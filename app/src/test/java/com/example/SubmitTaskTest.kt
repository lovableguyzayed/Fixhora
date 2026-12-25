package com.example

import com.example.data.repository.TaskRepository
import com.example.data.room.TaskDao
import com.example.data.room.TaskEntity
import com.example.ui.screens.taskflow.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class SubmitTaskTest {
  private class FakeDao(var fail: Boolean = false) : TaskDao {
    val rows = mutableListOf<TaskEntity>()
    private var nextId = 1
    override fun getAllTasks() = flowOf(rows.filter { it.status != "draft" })
    override fun getTasksByStatus(status: String) = flowOf(rows.filter { it.status == status })
    override suspend fun getDraftTask() = rows.find { it.status == "draft" }
    override suspend fun insertTask(task: TaskEntity): Long {
      if (fail) throw IllegalStateException("disk full")
      rows += task.copy(id = nextId++)
      return rows.last().id.toLong()
    }
    override suspend fun updateTask(task: TaskEntity) { rows.replaceAll { if (it.id == task.id) task else it } }
    override suspend fun deleteTaskById(id: Int) { rows.removeAll { it.id == id } }
    override suspend fun getLastTaskWithContact() = rows.lastOrNull { it.status != "draft" && it.customerPhone != "" }
    override suspend fun deleteSampleTasks() {}
  }

  @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())
  @After fun tearDown() = Dispatchers.resetMain()

  private fun filledIn(dao: FakeDao) = TaskViewModel(TaskRepository(dao)).apply {
    updateCategory("repairs")
    updateLocationQuery("Aliganj, Lucknow")
    updateDescription("Nal tapak raha hai", "")
    updateNeeded(dayFromToday(1), "morning")
    updateContact("Asha", "9876543210")
  }

  @Test
  fun savesOnceAndLeavesNoDraft() = runTest {
    val dao = FakeDao()
    val model = filledIn(dao)
    advanceUntilIdle()
    model.updateBudget("300", "500") // its draft save is still waiting when the task is posted
    var saved = 0
    model.submitTask { saved++ }
    model.submitTask { saved++ }
    advanceUntilIdle()
    assertEquals(1, saved)
    assertEquals(listOf("submitted"), dao.rows.map { it.status })
    assertEquals("500", dao.rows.single().maxBudget)
    assertEquals("9876543210", model.uiState.value.customerPhone)
    assertEquals("", model.uiState.value.descriptionTitle)
  }

  @Test
  fun failedSaveIsShownAndCanBeRetried() = runTest {
    val dao = FakeDao(fail = true)
    val model = filledIn(dao)
    advanceUntilIdle()
    var saved = 0
    model.submitTask { saved++ }
    advanceUntilIdle()
    assertEquals(0, saved)
    assertTrue(model.submitState.value is SubmitState.Failed)
    assertEquals("Nal tapak raha hai", model.uiState.value.descriptionTitle)
    dao.fail = false
    model.submitTask { saved++ }
    advanceUntilIdle()
    assertEquals(1, saved)
  }

  @Test
  fun typingAnAreaDropsTheGpsPosition() = runTest {
    val model = filledIn(FakeDao())
    model.setCurrentLocation(26.9, 80.9, "")
    assertEquals("Aliganj, Lucknow", model.uiState.value.locationQuery)
    model.updateLocationQuery("Kanpur")
    assertNull(model.uiState.value.latitude)
  }
}
