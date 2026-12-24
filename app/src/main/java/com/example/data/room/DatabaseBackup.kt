package com.example.data.room

import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import java.io.File

/**
 * Copies the database aside before a new version of the app changes its structure.
 *
 * Everything the app knows lives in this one file, on this one phone. A migration that goes wrong
 * would take it all, with no server to fetch it back from, so the file as it was is kept first. The
 * copy stays in the app's private storage.
 */
class DatabaseBackup(private val context: Context) {

  private val directory: File
    get() = File(context.filesDir, DIRECTORY_NAME)

  /**
   * Takes a copy if the database on disk is older than [targetVersion], and returns it.
   *
   * Must run before Room opens the file. A failure is logged and does not stop the app: refusing to
   * start would keep people from their data more surely than a missing copy.
   */
  fun beforeUpgrade(databaseName: String, targetVersion: Int): File? {
    val source = context.getDatabasePath(databaseName)
    if (!source.exists()) return null
    return try {
      val version = settledVersion(source)
      if (version !in 1 until targetVersion) return null
      directory.mkdirs()
      val copy = File(directory, "$databaseName-v$version-${System.currentTimeMillis()}.db")
      val partial = File(directory, copy.name + ".partial")
      source.copyTo(partial, overwrite = true)
      if (!partial.renameTo(copy)) return null
      all().drop(KEEP).forEach { it.delete() }
      copy
    } catch (e: Exception) {
      Log.e(TAG, "Could not back up the database before upgrading it", e)
      null
    }
  }

  /** Every copy, newest first. */
  fun all(): List<File> =
    directory.listFiles { file -> file.name.endsWith(".db") }.orEmpty().sortedByDescending { it.lastModified() }

  /** Deleting an account promises that everything it posted is gone, so the copies go as well. */
  fun deleteAll() {
    directory.listFiles().orEmpty().forEach { it.delete() }
  }

  /**
   * The schema version, after moving any changes still in the write-ahead log into the file itself.
   * Without that, copying the one file could miss the most recent changes.
   */
  private fun settledVersion(file: File): Int {
    val flags = SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING
    // The default handler answers a damaged file by deleting it.
    val leaveAlone = DatabaseErrorHandler { Log.e(TAG, "The database file is damaged") }
    return SQLiteDatabase.openDatabase(file.path, null, flags, leaveAlone).use { db ->
      db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
      db.version
    }
  }

  private companion object {
    const val TAG = "DatabaseBackup"
    const val DIRECTORY_NAME = "db_backups"
    const val KEEP = 2
  }
}
