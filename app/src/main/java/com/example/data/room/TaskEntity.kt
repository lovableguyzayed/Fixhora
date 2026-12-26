package com.example.data.room

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A task posted by a customer, or the single in-progress draft they are still composing.
 *
 * Indexed on [status] and [ownerId] because every feed query filters on one or both.
 */
@Entity(tableName = "tasks", indices = [Index("status"), Index("ownerId")])
data class TaskEntity(
  @PrimaryKey(autoGenerate = true) val id: Int = 0,
  val status: TaskStatus,
  /** Id of the [UserEntity] who posted this, or [GUEST_OWNER_ID] when nobody is signed in. */
  val ownerId: String,
  /** Id of the [UserEntity] who took the job, once one has. */
  val acceptedByHelperId: String? = null,
  val categoryId: String?,
  val locationQuery: String,
  val useCurrentLocation: Boolean,
  /** Resolved coordinates, present only once location has actually been fetched. */
  val latitude: Double? = null,
  val longitude: Double? = null,
  val selectedDistance: Int,
  val descriptionTitle: String,
  val descriptionDetails: String,
  val minBudget: String,
  val maxBudget: String,
  /**
   * Photo URIs joined by [PHOTO_URI_SEPARATOR]. A newline is used rather than a comma because a
   * comma is legal inside a URI and would corrupt the split.
   */
  val photoUris: String,
  val createdAt: Long = System.currentTimeMillis(),
  /**
   * Helpers who chose "Not for me", joined by [ID_SEPARATOR]. Declining hides the task from that
   * helper only; the task stays open for everyone else.
   */
  val declinedBy: String? = null,
  /** The day the customer wants the work done, as an epoch day; null when they did not say. */
  val scheduledDate: Long? = null,
  /** Part of that day — one of the [TimeSlot] storage values; null when they did not say. */
  val timeSlot: String? = null,
  /** House or flat number and building. Shown to a helper only once they have taken the job. */
  val addressLine: String? = null,
  val landmark: String? = null,
  /**
   * Why the customer called the task off, when they did. On a task that is open again it is
   * [HELPER_LEFT] when the helper who had taken it gave it up.
   */
  val cancelReason: String? = null,
  /** The customer's 1–5 rating of the helper, given when they confirm the job is done. */
  val rating: Int? = null,
  val review: String? = null,
  /** When the customer confirmed the work was done; null until then. */
  val confirmedAt: Long? = null,
  /** Whole rupees the customer and the helper who has the job agreed on. Null until one is chosen. */
  val agreedPrice: Int? = null,
  /** What the helper asks for instead of [agreedPrice], until the customer answers. */
  val proposedPrice: Int? = null,
  /**
   * True when whoever wrote [review] had been told that others would read it. Null on one from before
   * they were told, which stays between them and the app.
   */
  val reviewShared: Boolean? = null,
) {
  companion object {
    /** Owner id used for tasks created before signing in ("Continue as Guest"). */
    const val GUEST_OWNER_ID = "guest"

    const val PHOTO_URI_SEPARATOR = "\n"

    /** Separator for [declinedBy]. Account ids are UUIDs or [GUEST_OWNER_ID], never a newline. */
    const val ID_SEPARATOR = "\n"

    /** Marks an entry of [declinedBy] as a helper the customer replaced, not one who said no. */
    private const val REPLACED_PREFIX = "replaced:"

    internal fun replacedMark(helperId: String) = REPLACED_PREFIX + helperId

    /** Value of [cancelReason] on a task its helper gave up. */
    const val HELPER_LEFT = "helper_left"
  }
}

/** Ids of the helpers who declined this task. */
fun TaskEntity.declinedHelperIds(): Set<String> =
  declinedBy.orEmpty().split(TaskEntity.ID_SEPARATOR).filter { it.isNotBlank() }.toSet()

/** This task with [helperId] added to the helpers who declined it. */
fun TaskEntity.declinedByHelper(helperId: String): TaskEntity =
  copy(declinedBy = (declinedHelperIds() + helperId).joinToString(TaskEntity.ID_SEPARATOR))

/** This task with [helperId]'s earlier "not for me" taken back. A replacement by the customer stays. */
fun TaskEntity.withoutDeclineBy(helperId: String): TaskEntity =
  copy(declinedBy = (declinedHelperIds() - helperId).joinToString(TaskEntity.ID_SEPARATOR).ifEmpty { null })

/**
 * This task with [helperId] taken off it by the customer: out of that helper's feed, and marked so
 * they are not offered it again.
 */
fun TaskEntity.replacingHelper(helperId: String): TaskEntity =
  declinedByHelper(helperId).declinedByHelper(TaskEntity.replacedMark(helperId))

/** Whether the customer took [helperId] off this task to find somebody else. */
fun TaskEntity.wasReplaced(helperId: String): Boolean = TaskEntity.replacedMark(helperId) in declinedHelperIds()

/** Nobody has this task yet. `REJECTED` was written by builds before v4 and never closed a task. */
fun TaskEntity.isOpenToHelpers(): Boolean = status == TaskStatus.SUBMITTED || status == TaskStatus.REJECTED

/**
 * Whether [userId] posted this task. Nobody helps with their own: they could choose themselves and
 * then rate themselves, and other customers would see those stars.
 */
fun TaskEntity.isOwnedBy(userId: String): Boolean = ownerId == userId

/** Whether this task is waiting again because the helper who had it gave it up. */
fun TaskEntity.helperLeft(): Boolean = status == TaskStatus.SUBMITTED && cancelReason == TaskEntity.HELPER_LEFT

/**
 * This task saying what [form] says, and otherwise the same task: its owner, its state, its age and
 * who turned it down stay.
 */
fun TaskEntity.withFormOf(form: TaskEntity): TaskEntity =
  copy(
    categoryId = form.categoryId,
    locationQuery = form.locationQuery,
    useCurrentLocation = form.useCurrentLocation,
    latitude = form.latitude,
    longitude = form.longitude,
    selectedDistance = form.selectedDistance,
    descriptionTitle = form.descriptionTitle,
    descriptionDetails = form.descriptionDetails,
    minBudget = form.minBudget,
    maxBudget = form.maxBudget,
    photoUris = form.photoUris,
    scheduledDate = form.scheduledDate,
    timeSlot = form.timeSlot,
    addressLine = form.addressLine,
    landmark = form.landmark,
  )

/**
 * Whether [edited] is a different job from this one for a helper who already said they can do it:
 * other work, another place, another time or other money. Photos and the house line are not, since
 * they only add to what was agreed.
 */
fun TaskEntity.changesTheJob(edited: TaskEntity): Boolean =
  categoryId != edited.categoryId ||
    descriptionTitle.trim() != edited.descriptionTitle.trim() ||
    descriptionDetails.trim() != edited.descriptionDetails.trim() ||
    locationQuery.trim() != edited.locationQuery.trim() ||
    movedFrom(latitude, edited.latitude) ||
    movedFrom(longitude, edited.longitude) ||
    scheduledDate != edited.scheduledDate ||
    timeSlot != edited.timeSlot ||
    minBudget != edited.minBudget ||
    maxBudget != edited.maxBudget

/** Two readings of the same spot always differ a little; this is about a kilometre. */
private const val SAME_PLACE_DEGREES = 0.01

private fun movedFrom(before: Double?, after: Double?): Boolean =
  before != null && after != null && kotlin.math.abs(before - after) > SAME_PLACE_DEGREES

/** Splits [TaskEntity.photoUris] back into individual URIs, dropping empties. */
fun TaskEntity.photoUriList(): List<String> =
  photoUris.split(TaskEntity.PHOTO_URI_SEPARATOR).filter { it.isNotBlank() }

/** Joins photo URIs for storage in [TaskEntity.photoUris]. */
fun List<String>.joinPhotoUris(): String =
  filter { it.isNotBlank() }.joinToString(TaskEntity.PHOTO_URI_SEPARATOR)

/** House line and landmark together, or null when the customer gave neither. */
fun fullAddress(task: TaskEntity): String? =
  listOfNotNull(task.addressLine?.trim()?.ifEmpty { null }, task.landmark?.trim()?.ifEmpty { null })
    .joinToString(", ")
    .ifEmpty { null }
