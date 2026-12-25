package com.example.data.backup

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.util.Log
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.media.TaskPhotoStore
import com.example.data.room.AppDatabase
import com.example.data.room.TaskEntity
import com.example.data.seed.DemoDataSeeder
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** What a copy holds, or what is in the app now. Samples and unfinished forms are not counted. */
data class CopyContents(val tasks: Int, val accounts: Int, val createdAt: Long)

/** The copy was made by a newer version of the app, whose data this one does not understand. */
class CopyTooNewException : IOException("Made by a newer version of the app")

/**
 * A copy of everything in the app, in one locked file, and the way back.
 *
 * There is no server, and an app signed with another key is a different app to Android: without this,
 * changing phones or moving to a properly signed build means starting from nothing.
 *
 * The file is a zip inside a [LockedFile]: a few facts, a database, and the photos. It holds every
 * account on the phone, not only the one signed in, because their rows refer to each other: a job
 * without the helper who did it has neither a name nor a rating. That, with the password hashes
 * among them, is why it is never written unlocked.
 */
class DataCopy(
  private val context: Context,
  private val database: AppDatabase,
  private val photoStore: TaskPhotoStore,
  /** Whether sample jobs come along. Only the preview build shows any. */
  private val keepSamples: Boolean,
  private val iterations: Int = LockedFile.ITERATIONS,
) {

  private val workspace = File(context.cacheDir, "data_copy")

  /** The locked file, waiting for the user to say where it goes. */
  private val prepared = File(workspace, "prepared")

  /** The file the user chose, still locked. */
  private val received = File(workspace, "received")

  /** That file's content, once unlocked. */
  private val unlocked = File(workspace, "unlocked")
  private val unlockedDatabase = File(unlocked, DATABASE_ENTRY)
  private val unlockedPhotos = File(unlocked, "photos")

  /** What was in the app before a copy took its place. */
  private val replaced = File(File(context.filesDir, "replaced_data"), DATABASE_ENTRY)

  // ------------------------------------------------------------------ saving

  /** Makes the locked file and reads it back, so that one which cannot be opened is never handed out. */
  suspend fun prepare(password: String) =
    withContext(Dispatchers.IO) {
      prepared.delete()
      workspace.mkdirs()
      val rows = File(workspace, "rows.db")
      try {
        copyInto(rows)
        prepared.outputStream().buffered().use { out ->
          val locked = LockedFile.lock(out, password, iterations)
          ZipOutputStream(locked).use { zip -> writeEntries(zip, rows) }
          prepared.inputStream().buffered().use { check(locked.readBack(it)) }
        }
      } catch (e: Exception) {
        prepared.delete()
        throw e
      } finally {
        rows.deleteDatabase()
      }
    }

  private fun writeEntries(zip: ZipOutputStream, rows: File) {
    zip.putNextEntry(ZipEntry(INFO_ENTRY))
    val info = JSONObject().put(INFO_SCHEMA, AppDatabase.VERSION).put(INFO_CREATED_AT, System.currentTimeMillis())
    zip.write(info.toString().toByteArray())
    zip.putNextEntry(ZipEntry(DATABASE_ENTRY))
    rows.inputStream().use { it.copyTo(zip) }
    for (photo in photosIn(rows).mapNotNull(photoStore::find).distinct()) {
      zip.putNextEntry(ZipEntry(PHOTO_ENTRY_PREFIX + photo.name))
      photo.inputStream().use { it.copyTo(zip) }
    }
    zip.closeEntry()
  }

  /** Reads all of it, as [unpack] will: each entry is compared with its checksum, and each piece with its seal. */
  private fun check(content: InputStream) {
    val zip = ZipInputStream(content)
    while (zip.nextEntry != null) zip.readToEnd()
    content.readToEnd()
  }

  /**
   * Puts the prepared file where the user chose, and checks that it arrived whole. Works from the file
   * alone: the app may have been closed while they were choosing.
   */
  suspend fun savePreparedTo(target: Uri) =
    withContext(Dispatchers.IO) {
      val resolver = context.contentResolver
      try {
        // Truncates: choosing a longer existing file would leave its end behind ours.
        resolver.openOutputStream(target, "wt").orFail().use { out -> prepared.inputStream().use { it.copyTo(out) } }
        val sent = prepared.inputStream().use { it.sha256() }
        // Places like Drive may need a moment before they give back what they were just given.
        for (attempt in 1..CHECK_ATTEMPTS) {
          val arrived = resolver.openInputStream(target).orFail().use { it.sha256() }
          if (arrived.contentEquals(sent)) break
          if (attempt == CHECK_ATTEMPTS) throw IOException("The copy did not arrive whole")
          delay(CHECK_PAUSE_MILLIS)
        }
      } finally {
        prepared.delete()
      }
    }

  fun forgetPrepared() {
    prepared.delete()
  }

  // ------------------------------------------------------------------ bringing back

  /** Takes in the file the user chose. */
  suspend fun receive(source: Uri) =
    withContext(Dispatchers.IO) {
      forgetReceived()
      workspace.mkdirs()
      context.contentResolver.openInputStream(source).orFail().use { input ->
        received.outputStream().use { input.copyTo(it) }
      }
      if (!received.inputStream().use(LockedFile::isLocked)) {
        received.delete()
        throw NotLockedFileException()
      }
    }

  /** Unlocks the received file and brings it to this version of the database. Changes nothing yet. */
  suspend fun unlock(password: String): CopyContents =
    withContext(Dispatchers.IO) {
      unlocked.deleteRecursively()
      unlockedPhotos.mkdirs()
      try {
        val info = received.inputStream().buffered().use { unpack(LockedFile.unlock(it, password)) }
        if (info.getInt(INFO_SCHEMA) > AppDatabase.VERSION) throw CopyTooNewException()
        usePhotosFrom(unlockedPhotos)
        contentsOf(unlockedDatabase, info.getLong(INFO_CREATED_AT))
      } catch (e: Exception) {
        unlocked.deleteRecursively()
        throw e
      }
    }

  private fun unpack(content: InputStream): JSONObject {
    var info: JSONObject? = null
    val zip = ZipInputStream(content)
    while (true) {
      val entry = zip.nextEntry ?: break
      when {
        entry.name == INFO_ENTRY -> info = JSONObject(zip.readBytes().decodeToString())
        entry.name == DATABASE_ENTRY -> unlockedDatabase.outputStream().use { zip.copyTo(it) }
        // Checked, because the name decides where the file is written.
        else ->
          PHOTO_ENTRY.matchEntire(entry.name)?.let { match ->
            File(unlockedPhotos, match.groupValues[1]).outputStream().use { zip.copyTo(it) }
          }
      }
    }
    // The zip ends before the locked file does, and only its last piece shows that nothing is missing.
    content.readToEnd()
    if (info == null || !unlockedDatabase.exists()) throw IOException("Something is missing from the copy")
    return info
  }

  /** The stored addresses of the photos are those of the app that made the copy. */
  private fun usePhotosFrom(directory: File) {
    val names = directory.list().orEmpty().toSet()
    withDatabase(unlockedDatabase) { db ->
      val changed = mutableListOf<Array<Any>>()
      db.query("SELECT id, photoUris FROM tasks WHERE photoUris != ''").use { rows ->
        while (rows.moveToNext()) {
          val here =
            rows.getString(1).split(TaskEntity.PHOTO_URI_SEPARATOR).map { it.substringAfterLast('/') }.filter { it in names }
          changed += arrayOf(here.joinToString(TaskEntity.PHOTO_URI_SEPARATOR, transform = photoStore::uriFor), rows.getInt(0))
        }
      }
      changed.forEach { db.execSQL("UPDATE tasks SET photoUris = ? WHERE id = ?", it) }
    }
  }

  suspend fun contentsNow(): CopyContents =
    withContext(Dispatchers.IO) { countIn(database.openHelper.writableDatabase, System.currentTimeMillis()) }

  /**
   * Puts the unlocked copy in place of everything in the app. What was there is kept, and
   * [putReplacedBack] exchanges the two again.
   */
  suspend fun bringBack() =
    withContext(Dispatchers.IO) {
      unlockedPhotos.listFiles().orEmpty().forEach(photoStore::adopt)
      replaceWith(unlockedDatabase)
      forgetReceived()
    }

  /** When a copy last took the place of what was in the app, or null if there is nothing to put back. */
  fun replacedAt(): Long? = replaced.takeIf { it.exists() }?.lastModified()

  suspend fun putReplacedBack() =
    withContext(Dispatchers.IO) {
      workspace.mkdirs()
      // Its own file is about to be overwritten with what is in the app now.
      val rows = replaced.copyTo(File(workspace, "rows.db"), overwrite = true)
      try {
        replaceWith(rows)
      } finally {
        rows.deleteDatabase()
      }
    }

  private suspend fun replaceWith(source: File) {
    val aside = File(replaced.parentFile, "aside.db")
    val earlier = File(replaced.parentFile, "earlier.db")
    replaced.parentFile?.mkdirs()
    try {
      withDatabase(source) { incoming ->
        // One transaction: the app holds either all of the old or all of the new. What it holds now is
        // written out before the first row changes, and in its place before the change is final.
        database.withTransaction {
          copyInto(aside)
          val current = database.openHelper.writableDatabase
          copyRows(from = incoming, to = current)
          if (!keepSamples) deleteSamples(current)
          replaced.renameTo(earlier)
          if (!aside.renameTo(replaced)) throw IOException("Could not keep what was in the app")
        }
      }
    } catch (e: Exception) {
      // Nothing changed in the app, so what was kept before is still what to go back to.
      earlier.renameTo(replaced)
      throw e
    } finally {
      aside.deleteDatabase()
      earlier.deleteDatabase()
    }
    deleteUnusedPhotos()
  }

  private fun deleteSamples(db: SupportSQLiteDatabase) {
    val samples = "SELECT id FROM tasks WHERE ownerId = '${DemoDataSeeder.DEMO_OWNER_ID}'"
    db.execSQL("DELETE FROM chat_messages WHERE taskId IN ($samples)")
    db.execSQL("DELETE FROM job_offers WHERE taskId IN ($samples)")
    db.execSQL("DELETE FROM tasks WHERE id IN ($samples)")
  }

  // ------------------------------------------------------------------ tidying

  fun forgetReceived() {
    received.delete()
    unlocked.deleteRecursively()
  }

  /** Deleting an account promises that everything it posted is gone, so what was kept here goes too. */
  suspend fun forgetEverything() =
    withContext(Dispatchers.IO) {
      workspace.deleteRecursively()
      replaced.parentFile?.deleteRecursively()
      deleteUnusedPhotos()
    }

  /** Photos that neither the app nor what was [replaced] refers to any more. */
  private fun deleteUnusedPhotos() {
    try {
      val kept = if (replaced.exists()) photosIn(replaced) else emptyList()
      photoStore.deleteAllExcept(photosIn(database.openHelper.writableDatabase) + kept)
    } catch (e: Exception) {
      // They only take up space, so what was asked for has still been done.
      Log.w(TAG, "Could not tidy up the photos", e)
    }
  }

  // ------------------------------------------------------------------ rows

  /** Every row in the app, as one new database file. */
  private suspend fun copyInto(file: File) {
    file.deleteDatabase()
    withDatabase(file) { target ->
      database.withTransaction {
        target.beginTransaction()
        try {
          copyRows(from = database.openHelper.writableDatabase, to = target)
          target.setTransactionSuccessful()
        } finally {
          target.endTransaction()
        }
      }
    }
  }

  /** Makes [to] hold exactly what [from] does. Both are at the same version, so the tables match. */
  private fun copyRows(from: SupportSQLiteDatabase, to: SupportSQLiteDatabase) {
    for (table in tablesIn(to)) {
      to.execSQL("DELETE FROM `$table`")
      from.query("SELECT * FROM `$table`").use { rows ->
        val values = ContentValues()
        while (rows.moveToNext()) {
          values.clear()
          for (column in 0 until rows.columnCount) values.putFrom(rows, column)
          to.insert(table, SQLiteDatabase.CONFLICT_ABORT, values)
        }
      }
    }
  }

  private fun ContentValues.putFrom(rows: Cursor, column: Int) {
    val name = rows.getColumnName(column)
    when (rows.getType(column)) {
      Cursor.FIELD_TYPE_NULL -> putNull(name)
      Cursor.FIELD_TYPE_INTEGER -> put(name, rows.getLong(column))
      Cursor.FIELD_TYPE_FLOAT -> put(name, rows.getDouble(column))
      Cursor.FIELD_TYPE_BLOB -> put(name, rows.getBlob(column))
      else -> put(name, rows.getString(column))
    }
  }

  /** Read from the database itself, so a table added later cannot be forgotten here. */
  private fun tablesIn(db: SupportSQLiteDatabase): List<String> =
    db
      .query(
        "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' " +
          "AND name NOT IN ('android_metadata', 'room_master_table')"
      )
      .strings()

  private fun photosIn(db: SupportSQLiteDatabase): List<String> =
    db.query("SELECT photoUris FROM tasks WHERE photoUris != ''").strings().flatMap {
      it.split(TaskEntity.PHOTO_URI_SEPARATOR)
    }

  private fun photosIn(file: File): List<String> = withDatabase(file) { photosIn(it) }

  private fun contentsOf(file: File, createdAt: Long): CopyContents = withDatabase(file) { countIn(it, createdAt) }

  private fun countIn(db: SupportSQLiteDatabase, at: Long): CopyContents {
    fun count(from: String) = db.query("SELECT COUNT(*) FROM $from").use { if (it.moveToFirst()) it.getInt(0) else 0 }
    return CopyContents(
      tasks = count("tasks WHERE status != 'draft' AND ownerId != '${DemoDataSeeder.DEMO_OWNER_ID}'"),
      accounts = count("users"),
      createdAt = at,
    )
  }

  /** Opens [file] through Room, which creates it, or migrates and checks it, as it would the app's own. */
  private inline fun <T> withDatabase(file: File, block: (SupportSQLiteDatabase) -> T): T {
    val opened =
      Room.databaseBuilder(context, AppDatabase::class.java, file.absolutePath)
        .addMigrations(*AppDatabase.MIGRATIONS)
        // One file, complete once it is closed.
        .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
        .build()
    return try {
      block(opened.openHelper.writableDatabase)
    } finally {
      opened.close()
    }
  }

  private fun File.deleteDatabase() {
    SQLiteDatabase.deleteDatabase(this)
  }

  private fun Cursor.strings(): List<String> = use { rows -> buildList { while (rows.moveToNext()) add(rows.getString(0)) } }

  private fun <T : Any> T?.orFail(): T = this ?: throw IOException("The file could not be opened")

  private fun InputStream.readToEnd() {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (read(buffer) >= 0) Unit
  }

  private fun InputStream.sha256(): ByteArray {
    val digest = MessageDigest.getInstance("SHA-256")
    DigestInputStream(this, digest).readToEnd()
    return digest.digest()
  }

  private companion object {
    const val TAG = "DataCopy"
    const val CHECK_ATTEMPTS = 3
    const val CHECK_PAUSE_MILLIS = 1000L
    const val INFO_ENTRY = "info.json"
    const val INFO_SCHEMA = "schema"
    const val INFO_CREATED_AT = "createdAt"
    const val DATABASE_ENTRY = "data.db"
    const val PHOTO_ENTRY_PREFIX = "photos/"
    val PHOTO_ENTRY = Regex("photos/([A-Za-z0-9-]+\\.jpg)")
  }
}
