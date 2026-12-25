package com.example.data.room

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File

private const val DATABASE_NAME = "fixhora-database"
private const val DATABASE_VERSION = 3

@Database(entities = [TaskEntity::class, ChatMessageEntity::class], version = DATABASE_VERSION, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    abstract fun chatDao(): ChatDao

    companion object {
        fun open(context: Context): AppDatabase {
            backUpBeforeUpgrade(context)
            // Every new version needs a migration here, so that an update never deletes tasks.
            // Version 1 was never given to users and its layout is not known.
            return Room.databaseBuilder(context, AppDatabase::class.java, DATABASE_NAME)
                .addMigrations(MIGRATION_2_3)
                .fallbackToDestructiveMigrationFrom(true, 1)
                .build()
        }
    }
}

/** Adds when the work is needed, who asked for it, and where. Existing rows get empty values. */
private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tasks ADD COLUMN neededOn TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE tasks ADD COLUMN neededTime TEXT NOT NULL DEFAULT 'any'")
        db.execSQL("ALTER TABLE tasks ADD COLUMN customerName TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE tasks ADD COLUMN customerPhone TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE tasks ADD COLUMN latitude REAL")
        db.execSQL("ALTER TABLE tasks ADD COLUMN longitude REAL")
        // The old "current location" switch saved no place, so do not claim that it did.
        db.execSQL("UPDATE tasks SET useCurrentLocation = 0")
    }
}

/** Copies the database of an older app version to backups/fixhora-database-v<number>.db. */
private fun backUpBeforeUpgrade(context: Context) {
    val file = context.getDatabasePath(DATABASE_NAME)
    if (!file.exists()) return
    try {
        val oldVersion = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            // Moves recent changes from the -wal file into the main file, so that one copy has everything.
            if (db.version < DATABASE_VERSION) {
                db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
            }
            db.version
        }
        if (oldVersion < DATABASE_VERSION) {
            val folder = File(context.noBackupFilesDir, "backups").apply { mkdirs() }
            file.copyTo(File(folder, "$DATABASE_NAME-v$oldVersion.db"), overwrite = true)
        }
    } catch (e: Exception) {
        Log.e("AppDatabase", "Could not back up the database before the upgrade", e)
    }
}
