package com.example.data.room

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Runs [AppDatabase.MIGRATIONS] against real, populated older databases.
 *
 * Until this existed, the migration had never executed anywhere. It is the one code path in the app
 * that can destroy a user's data: it rebuilds `tasks` by hand — CREATE / INSERT…SELECT / DROP /
 * RENAME — and hand-writes `users` and three indexes. Room compares what it finds at open time
 * against what it generated from the entities, and any disagreement throws
 * `IllegalStateException: Migration didn't properly handle…` **on the user's device, on launch,
 * with their data already committed to the new shape.** Release has no escape hatch:
 * `fallbackToDestructiveMigrationFrom` is restricted to v1 precisely so a bad migration surfaces as
 * an error rather than as silent data loss.
 *
 * Robolectric rather than instrumentation: CI has no emulator, so an `androidTest` version of this
 * would never run. The SDK is pinned because the SQLite behaviour under test does not vary with it,
 * and the first Room test in the project should not also be a bet on Robolectric's newest API
 * support.
 */
@RunWith(RobolectricTestRunner::class)
// A plain Application, not FixhoraApplication: the composition root opens the production database
// and seeds demo data in onCreate, which has no business running inside a database test.
@Config(sdk = [34], application = Application::class)
class AppDatabaseMigrationTest {

  private lateinit var context: Context
  private lateinit var databaseFile: File

  /** Whatever an installed v1.0.x build wrote before Batch 1 changed the schema. */
  private companion object {
    const val DB_NAME = "migration-test.db"

    val V2_TASKS =
      """
      CREATE TABLE IF NOT EXISTS `tasks` (
        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
        `status` TEXT NOT NULL,
        `categoryId` TEXT,
        `locationQuery` TEXT NOT NULL,
        `useCurrentLocation` INTEGER NOT NULL,
        `selectedDistance` INTEGER NOT NULL,
        `descriptionTitle` TEXT NOT NULL,
        `descriptionDetails` TEXT NOT NULL,
        `minBudget` TEXT NOT NULL,
        `maxBudget` TEXT NOT NULL,
        `photoUris` TEXT NOT NULL
      )
      """

    val V2_CHAT =
      """
      CREATE TABLE IF NOT EXISTS `chat_messages` (
        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
        `taskId` INTEGER NOT NULL,
        `senderId` TEXT NOT NULL,
        `text` TEXT NOT NULL,
        `timestamp` INTEGER NOT NULL,
        `status` TEXT NOT NULL
      )
      """
  }

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    databaseFile = context.getDatabasePath(DB_NAME)
    databaseFile.parentFile?.mkdirs()
    databaseFile.delete()
  }

  @After
  fun tearDown() {
    databaseFile.delete()
  }

  /** Writes the schema a pre-Batch-1 build shipped, with rows in it, and marks it version 2. */
  private fun createPopulatedV2Database() {
    val db = SQLiteDatabase.openOrCreateDatabase(databaseFile, null)
    db.execSQL(V2_TASKS.trimIndent())
    db.execSQL(V2_CHAT.trimIndent())

    // A submitted task carrying two comma-separated photo URIs — the v2 storage format.
    db.execSQL(
      """
      INSERT INTO tasks (id, status, categoryId, locationQuery, useCurrentLocation,
                         selectedDistance, descriptionTitle, descriptionDetails,
                         minBudget, maxBudget, photoUris)
      VALUES (1, 'submitted', 'repairs', 'Sector 62, Noida', 1, 5,
              'Leaking kitchen sink', 'Water under the cabinet', '500', '1500',
              'content://photo/1,content://photo/2')
      """
        .trimIndent()
    )
    // A draft with the optional fields left empty, which is what a half-filled wizard writes.
    db.execSQL(
      """
      INSERT INTO tasks (id, status, categoryId, locationQuery, useCurrentLocation,
                         selectedDistance, descriptionTitle, descriptionDetails,
                         minBudget, maxBudget, photoUris)
      VALUES (2, 'draft', NULL, '', 0, 5, '', '', '', '', '')
      """
        .trimIndent()
    )
    db.execSQL(
      """
      INSERT INTO chat_messages (id, taskId, senderId, text, timestamp, status)
      VALUES (1, 1, 'customer', 'Can you come today?', 1700000000000, 'sent')
      """
        .trimIndent()
    )

    db.version = 2
    db.close()
  }

  /**
   * Opens through the real builder used in production.
   *
   * Reading through a DAO matters: Room validates lazily, so building the database is not enough to
   * prove anything.
   */
  private fun openMigrated(): AppDatabase =
    Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME)
      .addMigrations(*AppDatabase.MIGRATIONS)
      .build()

  /**
   * The whole point of the batch: the migrated schema has to match what Room generated from the
   * entities, or the app crashes on launch for anyone upgrading.
   */
  @Test
  fun `migrating a populated v2 database produces a schema Room accepts`() = runBlocking {
    createPopulatedV2Database()

    val db = openMigrated()
    try {
      // Forces the open, the migration, and the schema validation.
      val tasks = db.taskDao().getAllPostedTasks().first()

      assertEquals(1, tasks.size)
      assertEquals(1, tasks.first().id)
    } finally {
      db.close()
    }
  }

  @Test
  fun `every task survives, keeping its id and its content`() = runBlocking {
    createPopulatedV2Database()

    val db = openMigrated()
    try {
      val draft = db.taskDao().getDraftTask(TaskEntity.GUEST_OWNER_ID)
      val posted = db.taskDao().getAllPostedTasks().first()

      assertEquals(1, posted.size)
      val task = posted.first()
      assertEquals(1, task.id)
      assertEquals(TaskStatus.SUBMITTED, task.status)
      assertEquals("Leaking kitchen sink", task.descriptionTitle)
      assertEquals("Sector 62, Noida", task.locationQuery)
      assertEquals("500", task.minBudget)
      assertEquals("1500", task.maxBudget)
      assertEquals("repairs", task.categoryId)
      assertTrue(task.useCurrentLocation)

      // The draft is not in the posted feed, but it is still there.
      assertNotNull("the draft was lost in the migration", draft)
      assertEquals(2, draft!!.id)
      assertEquals(TaskStatus.DRAFT, draft.status)
    } finally {
      db.close()
    }
  }

  /**
   * v2 joined photo URIs with a comma; the entity now splits on a newline. Without the REPLACE in
   * the migration, every migrated task would render its photos as one broken URI.
   */
  @Test
  fun `photo URIs are converted from comma separated to newline separated`() = runBlocking {
    createPopulatedV2Database()

    val db = openMigrated()
    try {
      val task = db.taskDao().getAllPostedTasks().first().first()

      assertEquals(listOf("content://photo/1", "content://photo/2"), task.photoUriList())
    } finally {
      db.close()
    }
  }

  /** New columns have to be filled with something usable, not left at zero. */
  @Test
  fun `migrated rows get the guest owner and a plausible creation time`() = runBlocking {
    val before = System.currentTimeMillis()
    createPopulatedV2Database()

    val db = openMigrated()
    try {
      val task = db.taskDao().getAllPostedTasks().first().first()

      assertEquals(TaskEntity.GUEST_OWNER_ID, task.ownerId)
      assertNull(task.acceptedByHelperId)
      assertNull(task.latitude)
      assertNull(task.longitude)
      // Not 1970: the feed would otherwise show every pre-existing task as decades old.
      assertTrue(
        "createdAt was ${task.createdAt}, which is not a recent timestamp",
        task.createdAt >= before - 60_000,
      )
    } finally {
      db.close()
    }
  }

  /** `chat_messages` is untouched by the migration, so existing conversations must survive it. */
  @Test
  fun `existing chat messages are left alone`() = runBlocking {
    createPopulatedV2Database()

    val db = openMigrated()
    try {
      val messages = db.chatDao().getMessagesForTask(1).first()

      assertEquals(1, messages.size)
      assertEquals("Can you come today?", messages.first().text)
      assertEquals(1_700_000_000_000L, messages.first().timestamp)
    } finally {
      db.close()
    }
  }

  /** The migration creates `users` by hand; a usable account has to be insertable afterwards. */
  @Test
  fun `the users table is created and works`() = runBlocking {
    createPopulatedV2Database()

    val db = openMigrated()
    try {
      db.userDao().insert(sampleUser(id = "u1", mobile = "9876543210"))

      assertNotNull(db.userDao().findByMobile("9876543210"))
    } finally {
      db.close()
    }
  }

  /**
   * The unique index on `mobile` is what stops two accounts sharing a login. Asserting it exists by
   * name would not prove it is unique, so this proves it by violating it.
   */
  @Test(expected = SQLiteConstraintException::class)
  fun `two accounts cannot share a mobile number`(): Unit = runBlocking {
    createPopulatedV2Database()

    val db = openMigrated()
    try {
      db.userDao().insert(sampleUser(id = "u1", mobile = "9876543210"))
      db.userDao().insert(sampleUser(id = "u2", mobile = "9876543210"))
    } finally {
      db.close()
    }
  }

  /** The exact schema the v3 builds shipped, from `schemas/.../3.json`, with rows in it. */
  private fun createPopulatedV3Database() {
    val db = SQLiteDatabase.openOrCreateDatabase(databaseFile, null)
    listOf(
        "CREATE TABLE IF NOT EXISTS `tasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `status` TEXT NOT NULL, `ownerId` TEXT NOT NULL, `acceptedByHelperId` TEXT, `categoryId` TEXT, `locationQuery` TEXT NOT NULL, `useCurrentLocation` INTEGER NOT NULL, `latitude` REAL, `longitude` REAL, `selectedDistance` INTEGER NOT NULL, `descriptionTitle` TEXT NOT NULL, `descriptionDetails` TEXT NOT NULL, `minBudget` TEXT NOT NULL, `maxBudget` TEXT NOT NULL, `photoUris` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
        "CREATE INDEX IF NOT EXISTS `index_tasks_status` ON `tasks` (`status`)",
        "CREATE INDEX IF NOT EXISTS `index_tasks_ownerId` ON `tasks` (`ownerId`)",
        "CREATE TABLE IF NOT EXISTS `chat_messages` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `taskId` INTEGER NOT NULL, `senderId` TEXT NOT NULL, `text` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `status` TEXT NOT NULL)",
        "CREATE TABLE IF NOT EXISTS `users` (`id` TEXT NOT NULL, `fullName` TEXT NOT NULL, `mobile` TEXT NOT NULL, `email` TEXT, `passwordHash` TEXT NOT NULL, `passwordSalt` TEXT NOT NULL, `gender` TEXT, `dateOfBirth` TEXT, `city` TEXT NOT NULL, `state` TEXT NOT NULL, `pinCode` TEXT NOT NULL, `preferredLanguage` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_users_mobile` ON `users` (`mobile`)",
        """
        INSERT INTO tasks (id, status, ownerId, acceptedByHelperId, categoryId, locationQuery,
                           useCurrentLocation, latitude, longitude, selectedDistance,
                           descriptionTitle, descriptionDetails, minBudget, maxBudget,
                           photoUris, createdAt)
        VALUES (7, 'accepted', 'u1', 'h1', 'cleaning', 'Indiranagar, Bengaluru', 0, NULL, NULL, 10,
                'Deep clean flat', 'Two bedrooms', '1500', '3000', '', 1700000000000)
        """,
        """
        INSERT INTO users (id, fullName, mobile, email, passwordHash, passwordSalt, gender,
                           dateOfBirth, city, state, pinCode, preferredLanguage, createdAt)
        VALUES ('u1', 'Anita Sharma', '9876543210', NULL, 'hash', 'salt', NULL, NULL,
                'Bengaluru', 'Karnataka', '560038', 'en', 1700000000000)
        """,
      )
      .forEach { db.execSQL(it.trimIndent()) }
    db.version = 3
    db.close()
  }

  /** Everyone on a v3 build reaches v4 through this path, so their rows must come through whole. */
  @Test
  fun `migrating a populated v3 database keeps every row and adds the new fields empty`() = runBlocking {
    createPopulatedV3Database()

    val db = openMigrated()
    try {
      val task = db.taskDao().getAllPostedTasks().first().single()
      assertEquals(7, task.id)
      assertEquals(TaskStatus.ACCEPTED, task.status)
      assertEquals("h1", task.acceptedByHelperId)
      assertEquals("Deep clean flat", task.descriptionTitle)
      assertEquals(null, task.scheduledDate)
      assertEquals(null, task.addressLine)
      assertEquals(null, task.rating)
      assertTrue(task.declinedHelperIds().isEmpty())

      val user = db.userDao().findById("u1")
      assertNotNull(user)
      assertEquals("Anita Sharma", user!!.fullName)
      assertEquals(null, user.skills)
    } finally {
      db.close()
    }
  }

  /** The new columns are writable and read back, including the per-helper decline list. */
  @Test
  fun `the v4 columns round-trip`() = runBlocking {
    createPopulatedV3Database()

    val db = openMigrated()
    try {
      val task = db.taskDao().getAllPostedTasks().first().single()
      db.taskDao().updateTask(
        task.declinedByHelper("h2").declinedByHelper("h3")
          .copy(scheduledDate = 20_000L, timeSlot = "evening", addressLine = "Flat 4B", landmark = "Near the temple", rating = 5)
      )
      val updated = db.taskDao().getAllPostedTasks().first().single()
      assertEquals(setOf("h2", "h3"), updated.declinedHelperIds())
      assertEquals(20_000L, updated.scheduledDate)
      assertEquals("evening", updated.timeSlot)
      assertEquals("Flat 4B", updated.addressLine)
      assertEquals("Near the temple", updated.landmark)
      assertEquals(5, updated.rating)
    } finally {
      db.close()
    }
  }

  private fun sampleUser(id: String, mobile: String) =
    UserEntity(
      id = id,
      fullName = "Anita Sharma",
      mobile = mobile,
      email = null,
      passwordHash = "hash",
      passwordSalt = "salt",
      preferredLanguage = "en",
      createdAt = 1_700_000_000_000L,
    )

  /**
   * Built from the committed schema: 4 is what v1.0.45 to v1.0.52 have on people's phones, 5 is
   * what the versions after them have, up to the one that brought reports and blocks, and 6 is what
   * came with those.
   */
  private fun createPopulatedDatabase(version: Int) {
    val schema =
      JSONObject(File("schemas/com.example.data.room.AppDatabase/$version.json").readText()).getJSONObject("database")
    val db = SQLiteDatabase.openOrCreateDatabase(databaseFile, null)
    val entities = schema.getJSONArray("entities")
    for (i in 0 until entities.length()) {
      val entity = entities.getJSONObject(i)
      val table = entity.getString("tableName")
      db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
      val indices = entity.optJSONArray("indices") ?: continue
      for (k in 0 until indices.length()) {
        db.execSQL(indices.getJSONObject(k).getString("createSql").replace("\${TABLE_NAME}", table))
      }
    }
    listOf(
        """
        INSERT INTO tasks (id, status, ownerId, acceptedByHelperId, categoryId, locationQuery, useCurrentLocation,
                           selectedDistance, descriptionTitle, descriptionDetails, minBudget, maxBudget, photoUris,
                           createdAt, addressLine, rating, declinedBy)
        VALUES (3, 'accepted', 'u1', 'h1', 'repairs', 'Noida', 0, 5, 'Fix the tap', '', '', '500', '', 1700000000000,
                'Flat 4B', NULL, NULL),
               (4, 'completed', 'u1', 'h1', 'cleaning', 'Noida', 0, 5, 'Clean the flat', '', '', '', '', 1700000000001,
                NULL, 4, 'h2'),
               (5, 'submitted', 'guest', NULL, 'moving', 'Pune', 0, 10, 'Shift a sofa', '', '', '', '', 1700000000002,
                NULL, NULL, NULL)
        """,
        "INSERT INTO chat_messages (id, taskId, senderId, text, timestamp, status) VALUES (1, 3, 'worker', 'On my way', 1, 'sent')",
      )
      .forEach { db.execSQL(it.trimIndent()) }
    if (version >= 5) db.execSQL("INSERT INTO job_offers (taskId, helperId, createdAt) VALUES (5, 'h1', 1), (5, 'h2', 2)")
    db.version = version
    db.close()
  }

  @Test
  fun `moving from v5 adds blocks and reports and leaves tasks, messages and offers as they were`() = runBlocking {
    createPopulatedDatabase(version = 5)

    val db = openMigrated()
    try {
      val tasks = db.taskDao().getAllPostedTasks().first().associateBy { it.id }
      assertEquals(setOf(3, 4, 5), tasks.keys)
      assertEquals("h1", tasks.getValue(3).acceptedByHelperId)
      assertEquals(4, tasks.getValue(4).rating)
      assertEquals("On my way", db.chatDao().getMessagesForTask(3).first().single().text)
      assertEquals(listOf("h1", "h2"), db.jobOfferDao().observeForTask(5).first().map { it.helperId })

      db.safetyDao().insertBlock(BlockEntity("guest", "h1"))
      assertEquals(listOf("h2"), db.jobOfferDao().observeForTask(5).first().map { it.helperId })
      db.safetyDao()
        .insertReport(ReportEntity(reporterId = "guest", reportedId = "h1", taskTitle = "Sofa", reason = "rude", details = "", chat = ""))
      assertEquals("Sofa", db.safetyDao().observeReportsBy("guest").first().single().taskTitle)
    } finally {
      db.close()
    }
  }

  @Test
  fun `moving from v4 adds offers and leaves every task, rating and message as it was`() = runBlocking {
    createPopulatedDatabase(version = 4)

    val db = openMigrated()
    try {
      val tasks = db.taskDao().getAllPostedTasks().first().associateBy { it.id }
      assertEquals(setOf(3, 4, 5), tasks.keys)
      // A job already taken stays with the helper who has it.
      assertEquals(TaskStatus.ACCEPTED, tasks.getValue(3).status)
      assertEquals("h1", tasks.getValue(3).acceptedByHelperId)
      assertEquals("Flat 4B", tasks.getValue(3).addressLine)
      assertEquals(4, tasks.getValue(4).rating)
      assertEquals(setOf("h2"), tasks.getValue(4).declinedHelperIds())
      assertEquals("On my way", db.chatDao().getMessagesForTask(3).first().single().text)

      assertTrue(db.jobOfferDao().observeForTask(5).first().isEmpty())
      db.jobOfferDao().insert(JobOfferEntity(taskId = 5, helperId = "h1", createdAt = 1L))
      assertEquals(listOf(OfferCount(5, 1)), db.jobOfferDao().observeCounts().first())
    } finally {
      db.close()
    }
  }

  @Test
  fun `moving to v7 forgets five profile fields and keeps the accounts`() = runBlocking {
    createPopulatedDatabase(version = 6)
    SQLiteDatabase.openDatabase(databaseFile.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
      db.execSQL(
        """
        INSERT INTO users (id, fullName, mobile, email, passwordHash, passwordSalt, gender, dateOfBirth, city, state,
                           pinCode, preferredLanguage, createdAt, skills, about)
        VALUES ('u1', 'Anita Sharma', '9876543210', 'anita@example.com', 'hash-1', 'salt-1', 'Female', '1990',
                'Bengaluru', 'Karnataka', '560038', 'hi', 1700000000000, NULL, NULL),
               ('h1', 'Suresh Kumar', '9876500000', NULL, 'hash-2', 'salt-2', NULL, NULL, '', '', '', 'en',
                1700000000001, 'repairs' || char(10) || 'cleaning', 'Ten years of plumbing')
        """
          .trimIndent()
      )
      db.execSQL("INSERT INTO blocks (blockerId, blockedId, createdAt) VALUES ('u1', 'h9', 1)")
    }

    val db = openMigrated()
    try {
      assertEquals(
        UserEntity(
          id = "u1",
          fullName = "Anita Sharma",
          mobile = "9876543210",
          email = "anita@example.com",
          passwordHash = "hash-1",
          passwordSalt = "salt-1",
          preferredLanguage = "hi",
          createdAt = 1_700_000_000_000L,
        ),
        db.userDao().findById("u1"),
      )
      val helper = db.userDao().findByMobile("9876500000")!!
      assertEquals(listOf("repairs", "cleaning"), helper.skillIds())
      assertEquals("Ten years of plumbing", helper.about)

      val columns =
        db.openHelper.readableDatabase.query("SELECT * FROM users").use { rows -> rows.columnNames.toSet() }
      assertTrue(columns.intersect(setOf("gender", "dateOfBirth", "city", "state", "pinCode")).isEmpty())

      assertEquals(setOf(3, 4, 5), db.taskDao().getAllPostedTasks().first().map { it.id }.toSet())
      assertEquals("On my way", db.chatDao().getMessagesForTask(3).first().single().text)
      assertEquals(listOf("h1", "h2"), db.jobOfferDao().observeForTask(5).first().map { it.helperId })
      assertEquals(1, db.safetyDao().countBlocksBetween("u1", "h9"))

      // The rebuilt table still refuses a second account on the same number.
      val second = runCatching { db.userDao().insert(sampleUser(id = "u3", mobile = "9876543210")) }
      assertTrue(second.exceptionOrNull() is SQLiteConstraintException)
    } finally {
      db.close()
    }
  }

  @Test
  fun `moving to v8 adds prices and earnings and leaves tasks, offers and accounts as they were`() = runBlocking {
    createPopulatedDatabase(version = 7)
    SQLiteDatabase.openDatabase(databaseFile.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
      db.execSQL(
        "INSERT INTO users (id, fullName, mobile, passwordHash, passwordSalt, preferredLanguage, createdAt) " +
          "VALUES ('h1', 'Suresh Kumar', '9876500000', 'hash', 'salt', 'en', 1)"
      )
    }

    val db = openMigrated()
    try {
      assertEquals("Suresh Kumar", db.userDao().findById("h1")?.fullName)
      val tasks = db.taskDao().getAllPostedTasks().first().associateBy { it.id }
      assertEquals(setOf(3, 4, 5), tasks.keys)
      assertEquals("500", tasks.getValue(3).maxBudget)
      assertEquals("h1", tasks.getValue(3).acceptedByHelperId)
      // Nobody ever said a price, and the budget is not one.
      assertTrue(tasks.values.all { it.agreedPrice == null && it.proposedPrice == null })
      val offers = db.jobOfferDao().observeForTask(5).first()
      assertEquals(listOf("h1" to null, "h2" to null), offers.map { it.helperId to it.price })
      assertEquals("On my way", db.chatDao().getMessagesForTask(3).first().single().text)

      db.earningDao().insert(EarningEntity(taskId = 4, helperId = "h1", amount = 600))
      assertEquals(600, db.earningDao().observeFor("h1").first().single().amount)
    } finally {
      db.close()
    }
  }

  @Test
  fun `moving to v9 keeps old reviews and does not show them to others`() = runBlocking {
    createPopulatedDatabase(version = 8)
    SQLiteDatabase.openDatabase(databaseFile.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
      db.execSQL("UPDATE tasks SET review = 'Came late', confirmedAt = 5, agreedPrice = 600 WHERE id = 4")
    }

    val db = openMigrated()
    try {
      val rated = db.taskDao().findById(4)!!
      assertEquals("Came late", rated.review)
      assertEquals(4, rated.rating)
      assertEquals(600, rated.agreedPrice)
      assertNull(rated.reviewShared)
      assertEquals(listOf<Int?>(4), db.taskDao().observeRatingsFor("h1").first())
      assertTrue(db.taskDao().observeReviewsFor("h1").first().isEmpty())

      db.taskDao().updateTask(rated.copy(reviewShared = true))
      assertEquals("Came late", db.taskDao().observeReviewsFor("h1").first().single().review)
    } finally {
      db.close()
    }
  }
}
