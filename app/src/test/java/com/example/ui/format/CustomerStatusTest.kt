package com.example.ui.format

import com.example.data.room.TaskStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the customer is allowed to do at each stage.
 *
 * The labels moved to resources when the app gained Hindi; what remains here is the rule, which is
 * the part that must not vary by language.
 */
class CustomerStatusTest {

  /**
   * REJECTED means one helper declined, not that the task is dead — it is still open to everyone
   * else, so the customer may still call it off.
   */
  @Test
  fun `a task can be cancelled any time before the work is marked done`() {
    assertTrue(isCancellableByCustomer(TaskStatus.SUBMITTED))
    assertTrue(isCancellableByCustomer(TaskStatus.REJECTED))
    assertTrue(isCancellableByCustomer(TaskStatus.ACCEPTED))
    assertTrue(isCancellableByCustomer(TaskStatus.IN_PROGRESS))

    assertFalse(isCancellableByCustomer(TaskStatus.COMPLETED))
    assertFalse(isCancellableByCustomer(TaskStatus.CANCELLED))
    assertFalse(isCancellableByCustomer(TaskStatus.DRAFT))
  }

  @Test
  fun `a task can be deleted unless a helper is holding it`() {
    assertTrue(isDeletableByCustomer(TaskStatus.SUBMITTED))
    assertTrue(isDeletableByCustomer(TaskStatus.REJECTED))
    assertTrue(isDeletableByCustomer(TaskStatus.CANCELLED))
    assertTrue(isDeletableByCustomer(TaskStatus.COMPLETED))

    assertFalse(isDeletableByCustomer(TaskStatus.ACCEPTED))
    assertFalse(isDeletableByCustomer(TaskStatus.IN_PROGRESS))
    assertFalse(isDeletableByCustomer(TaskStatus.DRAFT))
  }

  @Test
  fun `a helper exists only from accepted onwards`() {
    assertTrue(hasAssignedHelper(TaskStatus.ACCEPTED))
    assertTrue(hasAssignedHelper(TaskStatus.IN_PROGRESS))
    assertTrue(hasAssignedHelper(TaskStatus.COMPLETED))

    assertFalse(hasAssignedHelper(TaskStatus.SUBMITTED))
    assertFalse(hasAssignedHelper(TaskStatus.REJECTED))
    assertFalse(hasAssignedHelper(TaskStatus.CANCELLED))
    assertFalse(hasAssignedHelper(TaskStatus.DRAFT))
  }

  /**
   * The rule used to be the opposite: once accepted, a task could be neither cancelled nor deleted,
   * and the helper could not give it up. A helper who never came left the customer stuck for good.
   */
  @Test
  fun `no posted task is ever left without a way out for the customer`() {
    TaskStatus.entries
      .filter { it != TaskStatus.DRAFT }
      .forEach { status ->
        assertTrue(
          "${status.name} can be neither cancelled nor deleted",
          isCancellableByCustomer(status) || isDeletableByCustomer(status),
        )
      }
  }
}
