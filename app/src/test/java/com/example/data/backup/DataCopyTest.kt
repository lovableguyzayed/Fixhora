package com.example.data.backup

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.media.TaskPhotoStore
import com.example.data.room.AppDatabase
import com.example.data.room.BlockEntity
import com.example.data.room.ChatMessageEntity
import com.example.data.room.EarningEntity
import com.example.data.room.JobOfferEntity
import com.example.data.room.ReportEntity
import com.example.data.room.TaskEntity
import com.example.data.room.TaskStatus
import com.example.data.room.UserEntity
import com.example.data.room.photoUriList
import com.example.data.seed.DemoDataSeeder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Copies made in one app and opened in another, with real databases and real files. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DataCopyTest {

  @get:Rule val folder = TemporaryFolder()

  private val phones = mutableListOf<Phone>()

  /** One installed app: its own database and its own folders. */
  private inner class Phone(name: String, keepSamples: Boolean = true) {
    private val root = folder.newFolder(name)
    private val context: Context =
      object : ContextWrapper(ApplicationProvider.getApplicationContext()) {
        override fun getApplicationContext(): Context = this

        override fun getFilesDir() = File(root, "files").apply { mkdirs() }

        override fun getCacheDir() = File(root, "cache").apply { mkdirs() }
      }
    val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    val copy = DataCopy(context, database, TaskPhotoStore(context), keepSamples, iterations = 10)
    val photos = File(context.filesDir, "task_photos")
    val temporary = File(context.cacheDir, "data_copy")

    init {
      phones += this
    }

    fun photo(name: String, content: String): String {
      photos.mkdirs()
      return Uri.fromFile(File(photos, name).apply { writeText(content) }).toString()
    }

    suspend fun post(id: Int, owner: String, title: String, status: TaskStatus = TaskStatus.SUBMITTED, photoUris: String = "") {
      database.taskDao().insertTask(task(id, owner, title, status, photoUris))
    }

    suspend fun titles(owner: String) = database.taskDao().allTasksOwnedBy(owner).map { it.descriptionTitle }

    /** Every row of every table, except for where the photos are, which differs from app to app. */
    fun everything(): Map<String, List<String>> {
      val db = database.openHelper.writableDatabase
      val tables = listOf("tasks", "users", "chat_messages", "job_offers", "blocks", "reports", "earnings")
      return tables.associateWith { table ->
        db.query("SELECT * FROM $table ORDER BY rowid").use { rows ->
          buildList {
            while (rows.moveToNext()) {
              add(
                (0 until rows.columnCount).filterNot { rows.getColumnName(it) == "photoUris" }.joinToString("|") {
                  "${rows.getColumnName(it)}:${rows.getType(it)}=${rows.getString(it)}"
                }
              )
            }
          }
        }
      }
    }

    suspend fun save(password: String = PASSWORD): Uri {
      copy.prepare(password)
      val file = Uri.fromFile(folder.newFile())
      copy.savePreparedTo(file)
      return file
    }

    suspend fun bringBack(file: Uri, password: String = PASSWORD): CopyContents {
      copy.receive(file)
      return copy.unlock(password).also { copy.bringBack() }
    }
  }

  @After
  fun closeAll() = phones.forEach { it.database.close() }

  private fun task(id: Int, owner: String, title: String, status: TaskStatus, photoUris: String) =
    TaskEntity(
      id = id,
      status = status,
      ownerId = owner,
      acceptedByHelperId = null,
      categoryId = "repairs",
      locationQuery = "सेक्टर 62, Noida",
      useCurrentLocation = true,
      latitude = 28.627981,
      longitude = null,
      selectedDistance = 5,
      descriptionTitle = title,
      descriptionDetails = "",
      minBudget = "",
      maxBudget = "800",
      photoUris = photoUris,
      createdAt = 1_798_145_080_462,
    )

  private fun user(id: String, mobile: String) =
    UserEntity(
      id = id,
      fullName = "User $id",
      mobile = mobile,
      email = null,
      passwordHash = "hash",
      passwordSalt = "salt",
      preferredLanguage = "hi",
      createdAt = 1L,
    )

  private suspend fun Phone.fill() {
    database.userDao().insert(user("me", "9000000001"))
    database.userDao().insert(user("helper", "9000000002"))
    post(7, "me", "Tap leaks", photoUris = listOf(photo("aa-1.jpg", "tap"), photo("bb-2.jpg", "sink")).joinToString("\n"))
    post(9, "me", "Not finished", TaskStatus.DRAFT)
    post(11, DemoDataSeeder.DEMO_OWNER_ID, "Sample")
    database.chatDao().insertMessage(ChatMessageEntity(taskId = 7, senderId = "worker", text = "Kab aaun? 🙂"))
    database.jobOfferDao().insert(JobOfferEntity(7, "helper", 5, price = 600))
    database.earningDao().insert(EarningEntity(taskId = 3, helperId = "helper", amount = 450, paidAt = 7))
    database.jobOfferDao().insert(JobOfferEntity(11, "helper", 6))
    database.safetyDao().insertBlock(BlockEntity("me", "other", 3))
    database.safetyDao()
      .insertReport(ReportEntity(reporterId = "me", reportedId = "other", taskTitle = "", reason = "rude", details = "", chat = ""))
  }

  @Test
  fun `another app gets everything, and the photos are its own`() = runBlocking<Unit> {
    val old = Phone("old").apply { fill() }
    val new = Phone("new")
    assertTrue("a table without test data", old.everything().values.none { it.isEmpty() })

    val contents = new.bringBack(old.save())

    assertEquals(CopyContents(tasks = 1, accounts = 2, createdAt = contents.createdAt), contents)
    assertEquals(old.everything(), new.everything())
    val photos = new.database.taskDao().findById(7)!!.photoUriList().map { File(Uri.parse(it).path!!) }
    assertEquals(listOf("tap", "sink"), photos.map { it.readText() })
    assertTrue(photos.all { it.parentFile == new.photos })
    // Neither app keeps an unlocked copy lying around.
    assertEquals(emptyList<String>(), listOf(old, new).flatMap { it.temporary.list().orEmpty().toList() })
  }

  @Test
  fun `every table of the database is part of the copy`() {
    val db = Phone("one").database.openHelper.writableDatabase
    val tables = db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { rows ->
      buildSet { while (rows.moveToNext()) add(rows.getString(0)) }
    }
    val known = setOf("tasks", "users", "chat_messages", "job_offers", "blocks", "reports", "earnings")
    // A new table belongs in everything() above, or the first test would not notice it missing.
    assertEquals(known, tables.filterNot { it.startsWith("sqlite_") || it in setOf("android_metadata", "room_master_table") }.toSet())
  }

  @Test
  fun `what was in the app is kept, and the two can be exchanged`() = runBlocking<Unit> {
    val old = Phone("old").apply { fill() }
    val new = Phone("new")
    new.post(1, "somebody", "Paint a wall", photoUris = new.photo("cc-3.jpg", "wall"))
    val before = new.everything()
    assertNull(new.copy.replacedAt())

    new.bringBack(old.save())
    assertTrue(new.titles("somebody").isEmpty())
    assertNotNull(new.copy.replacedAt())

    new.copy.putReplacedBack()
    assertEquals(before, new.everything())
    assertEquals("wall", File(new.photos, "cc-3.jpg").readText())

    new.copy.putReplacedBack()
    assertEquals(old.everything(), new.everything())
    assertEquals("tap", File(new.photos, "aa-1.jpg").readText())
  }

  @Test
  fun `a photo goes once nothing refers to it`() = runBlocking<Unit> {
    val old = Phone("old").apply { fill() }
    val new = Phone("new")
    new.post(1, "somebody", "Paint a wall", photoUris = new.photo("cc-3.jpg", "wall"))
    val file = old.save()
    new.bringBack(file)
    assertTrue(File(new.photos, "cc-3.jpg").exists())

    // What is kept now is what came the first time, which knows nothing of the wall.
    new.bringBack(file)
    assertEquals(setOf("aa-1.jpg", "bb-2.jpg"), new.photos.list()!!.toSet())
  }

  @Test
  fun `the wrong password or another file changes nothing`() = runBlocking<Unit> {
    val old = Phone("old").apply { fill() }
    val new = Phone("new").apply { post(1, "somebody", "Paint a wall") }
    val before = new.everything()
    val file = old.save()

    new.copy.receive(file)
    assertThrows(CannotUnlockException::class.java) { runBlocking { new.copy.unlock("wrong1234") } }
    // The file is still there for another try.
    assertEquals(1, new.copy.unlock(PASSWORD).tasks)

    val other = folder.newFile().apply { writeText("holiday photos") }
    assertThrows(NotLockedFileException::class.java) { runBlocking { new.copy.receive(Uri.fromFile(other)) } }

    assertEquals(before, new.everything())
    assertNull(new.copy.replacedAt())
  }

  /** A copy as an app with another version of the database would have written it. */
  private fun copyFrom(version: Int, database: ByteArray): Uri {
    val file = folder.newFile()
    ZipOutputStream(LockedFile.lock(file.outputStream(), PASSWORD, iterations = 10)).use { zip ->
      zip.putNextEntry(ZipEntry("info.json"))
      zip.write("""{"schema":$version,"createdAt":1}""".toByteArray())
      zip.putNextEntry(ZipEntry("data.db"))
      zip.write(database)
      zip.closeEntry()
    }
    return Uri.fromFile(file)
  }

  /** The database of [version] as its exported schema describes it, with one account and one task in it. */
  private fun databaseOf(version: Int): ByteArray {
    val file = folder.newFile()
    val schema = JSONObject(File("schemas/com.example.data.room.AppDatabase/$version.json").readText())
    val entities = schema.getJSONObject("database").getJSONArray("entities")
    SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
      for (i in 0 until entities.length()) {
        val entity = entities.getJSONObject(i)
        val table = entity.getString("tableName")
        db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
        val indices = entity.optJSONArray("indices") ?: continue
        for (k in 0 until indices.length()) {
          db.execSQL(indices.getJSONObject(k).getString("createSql").replace("\${TABLE_NAME}", table))
        }
        val values = ContentValues()
        val fields = entity.getJSONArray("fields")
        for (k in 0 until fields.length()) {
          val field = fields.getJSONObject(k)
          if (!field.optBoolean("notNull")) continue
          values.put(field.getString("columnName"), if (field.getString("affinity") == "TEXT") "" else "1")
        }
        when (table) {
          "users" -> values.apply { put("id", "me"); put("mobile", "9000000001"); put("passwordHash", "old hash") }
          "tasks" -> values.apply { put("id", 7); put("ownerId", "me"); put("status", "submitted"); put("descriptionTitle", "Tap leaks") }
          else -> continue
        }
        db.insertOrThrow(table, null, values)
      }
      db.version = version
    }
    return file.readBytes()
  }

  @Test
  fun `a copy from every older version that could make one still comes back`() = runBlocking<Unit> {
    for (version in FIRST_VERSION_WITH_COPIES until AppDatabase.VERSION) {
      val new = Phone("new$version")

      val contents = new.bringBack(copyFrom(version, databaseOf(version)))

      assertEquals("from $version", CopyContents(tasks = 1, accounts = 1, createdAt = 1), contents)
      assertEquals("from $version", listOf("Tap leaks"), new.titles("me"))
      assertEquals("from $version", "old hash", new.database.userDao().findByMobile("9000000001")?.passwordHash)
    }
  }

  @Test
  fun `a copy from a newer version is refused`() = runBlocking<Unit> {
    val new = Phone("new")
    new.copy.receive(copyFrom(AppDatabase.VERSION + 1, byteArrayOf(1)))
    assertThrows(CopyTooNewException::class.java) { runBlocking { new.copy.unlock(PASSWORD) } }
  }

  @Test
  fun `the real app leaves the samples behind`() = runBlocking<Unit> {
    val preview = Phone("preview").apply { fill() }
    val real = Phone("real", keepSamples = false)

    real.bringBack(preview.save())

    assertTrue(real.titles(DemoDataSeeder.DEMO_OWNER_ID).isEmpty())
    assertEquals(listOf("Tap leaks", "Not finished"), real.titles("me"))
    assertNull(real.database.jobOfferDao().find(11, "helper"))
    assertNotNull(real.database.jobOfferDao().find(7, "helper"))
  }

  @Test
  fun `a task posted afterwards does not take the number of an old one`() = runBlocking<Unit> {
    val old = Phone("old").apply { fill() }
    val new = Phone("new")
    new.bringBack(old.save())

    val id = new.database.taskDao().insertTask(task(0, "me", "New", TaskStatus.SUBMITTED, ""))

    assertNotEquals(7L, id)
    assertTrue("got $id", id > 11)
  }

  @Test
  fun `nothing is kept once it has to be forgotten`() = runBlocking<Unit> {
    val old = Phone("old").apply { fill() }
    val new = Phone("new")
    new.post(1, "somebody", "Paint a wall", photoUris = new.photo("cc-3.jpg", "wall"))
    new.bringBack(old.save())

    new.copy.forgetEverything()

    assertNull(new.copy.replacedAt())
    assertFalse(File(new.photos, "cc-3.jpg").exists())
    assertTrue(File(new.photos, "aa-1.jpg").exists())
  }

  private companion object {
    const val PASSWORD = "chai1234"

    /** What the database was at when the app learned to save a copy, in v1.0.71. */
    const val FIRST_VERSION_WITH_COPIES = 6
  }
}
