package com.example.data.room

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The copy kept before the database changes shape. There is no server to fetch lost data from. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DatabaseBackupTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val backup = DatabaseBackup(context)
  private lateinit var source: File

  @Before
  fun setUp() {
    source = context.getDatabasePath(NAME)
    source.parentFile!!.mkdirs()
  }

  private fun createDatabase(version: Int) =
    SQLiteDatabase.openOrCreateDatabase(source, null).use { db ->
      db.execSQL("CREATE TABLE tasks (id INTEGER PRIMARY KEY, title TEXT NOT NULL)")
      db.execSQL("INSERT INTO tasks VALUES (1, 'Fix the tap')")
      db.version = version
    }

  private fun titleIn(file: File) =
    SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
      db.rawQuery("SELECT title FROM tasks", null).use { it.moveToFirst(); it.getString(0) }
    }

  @Test
  fun `an older database is copied, complete, and the original is untouched`() {
    createDatabase(version = 4)

    val copy = backup.beforeUpgrade(NAME, targetVersion = 5)

    assertNotNull(copy)
    assertEquals("Fix the tap", titleIn(copy!!))
    assertEquals("Fix the tap", titleIn(source))
    assertTrue(copy.name.startsWith("$NAME-v4-"))
  }

  @Test
  fun `nothing is copied when there is nothing to upgrade`() {
    assertNull("a fresh install has no database", backup.beforeUpgrade(NAME, 5))
    createDatabase(version = 5)

    assertNull(backup.beforeUpgrade(NAME, 5))
    assertTrue(backup.all().isEmpty())
  }

  @Test
  fun `a damaged file is left where it is and does not stop the app`() {
    source.writeText("this is not a database")

    assertNull(backup.beforeUpgrade(NAME, 5))

    assertEquals("this is not a database", source.readText())
  }

  @Test
  fun `deleting an account removes the copies too`() {
    createDatabase(version = 4)
    backup.beforeUpgrade(NAME, 5)

    backup.deleteAll()

    assertTrue(backup.all().isEmpty())
  }

  private companion object {
    const val NAME = "backup-test"
  }
}
