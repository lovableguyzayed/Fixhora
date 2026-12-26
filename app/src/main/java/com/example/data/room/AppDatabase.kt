package com.example.data.room

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Schemas are exported to `app/schemas` and committed.
 *
 * They were not, which is how `MIGRATION_2_3` came to be hand-written against no reference at all:
 * the shape Room expects existed only inside the generated code. With the JSON committed, a schema
 * change shows up in a diff and the next migration can be checked against it rather than guessed.
 */
@Database(
  entities =
    [
      TaskEntity::class,
      ChatMessageEntity::class,
      UserEntity::class,
      JobOfferEntity::class,
      BlockEntity::class,
      ReportEntity::class,
      EarningEntity::class,
    ],
  version = AppDatabase.VERSION,
  exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
  abstract fun taskDao(): TaskDao

  abstract fun chatDao(): ChatDao

  abstract fun userDao(): UserDao

  abstract fun jobOfferDao(): JobOfferDao

  abstract fun safetyDao(): SafetyDao

  abstract fun earningDao(): EarningDao

  companion object {
    const val VERSION = 9

    const val DATABASE_NAME = "fixhora-database"

    /**
     * v2 -> v3: adds the `users` table, and gives `tasks` an owner, an accepting helper,
     * coordinates and a creation time.
     *
     * `tasks` is rebuilt rather than patched with `ALTER TABLE ... ADD COLUMN`, because an added
     * column needs a DEFAULT to satisfy NOT NULL, and a DEFAULT present in SQLite but absent from
     * the entity makes Room's schema validation fail at open time. Rebuilding produces exactly the
     * schema Room generates.
     *
     * Existing rows get [TaskEntity.GUEST_OWNER_ID] as their owner (they predate accounts) and
     * `now` as their creation time, so the helper feed shows a plausible age instead of 1970.
     * Stored photo URIs move from comma-separated to newline-separated to match the entity.
     */
    val MIGRATION_2_3 =
      object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `users` (
              `id` TEXT NOT NULL,
              `fullName` TEXT NOT NULL,
              `mobile` TEXT NOT NULL,
              `email` TEXT,
              `passwordHash` TEXT NOT NULL,
              `passwordSalt` TEXT NOT NULL,
              `gender` TEXT,
              `dateOfBirth` TEXT,
              `city` TEXT NOT NULL,
              `state` TEXT NOT NULL,
              `pinCode` TEXT NOT NULL,
              `preferredLanguage` TEXT NOT NULL,
              `createdAt` INTEGER NOT NULL,
              PRIMARY KEY(`id`)
            )
            """
              .trimIndent()
          )
          db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_users_mobile` ON `users` (`mobile`)")

          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `tasks_new` (
              `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
              `status` TEXT NOT NULL,
              `ownerId` TEXT NOT NULL,
              `acceptedByHelperId` TEXT,
              `categoryId` TEXT,
              `locationQuery` TEXT NOT NULL,
              `useCurrentLocation` INTEGER NOT NULL,
              `latitude` REAL,
              `longitude` REAL,
              `selectedDistance` INTEGER NOT NULL,
              `descriptionTitle` TEXT NOT NULL,
              `descriptionDetails` TEXT NOT NULL,
              `minBudget` TEXT NOT NULL,
              `maxBudget` TEXT NOT NULL,
              `photoUris` TEXT NOT NULL,
              `createdAt` INTEGER NOT NULL
            )
            """
              .trimIndent()
          )
          db.execSQL(
            """
            INSERT INTO `tasks_new` (
              `id`, `status`, `ownerId`, `acceptedByHelperId`, `categoryId`, `locationQuery`,
              `useCurrentLocation`, `latitude`, `longitude`, `selectedDistance`,
              `descriptionTitle`, `descriptionDetails`, `minBudget`, `maxBudget`, `photoUris`,
              `createdAt`
            )
            SELECT
              `id`, `status`, '${TaskEntity.GUEST_OWNER_ID}', NULL, `categoryId`, `locationQuery`,
              `useCurrentLocation`, NULL, NULL, `selectedDistance`,
              `descriptionTitle`, `descriptionDetails`, `minBudget`, `maxBudget`,
              REPLACE(`photoUris`, ',', char(10)),
              CAST(strftime('%s', 'now') AS INTEGER) * 1000
            FROM `tasks`
            """
              .trimIndent()
          )
          db.execSQL("DROP TABLE `tasks`")
          db.execSQL("ALTER TABLE `tasks_new` RENAME TO `tasks`")
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_tasks_status` ON `tasks` (`status`)")
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_tasks_ownerId` ON `tasks` (`ownerId`)")
        }
      }

    /**
     * v3 -> v4: when the work is wanted, the full address, per-helper declines, cancellation
     * reasons, the customer's confirmation and rating, and a helper's skills.
     *
     * Every new column is nullable with no DEFAULT, so `ALTER TABLE ... ADD COLUMN` produces
     * exactly the schema Room generates from the entities — the DEFAULT problem described on
     * [MIGRATION_2_3] does not arise — and every existing row keeps its data, reading as "not
     * given" for the new fields.
     */
    val MIGRATION_3_4 =
      object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
          listOf(
              "`declinedBy` TEXT",
              "`scheduledDate` INTEGER",
              "`timeSlot` TEXT",
              "`addressLine` TEXT",
              "`landmark` TEXT",
              "`cancelReason` TEXT",
              "`rating` INTEGER",
              "`review` TEXT",
              "`confirmedAt` INTEGER",
            )
            .forEach { db.execSQL("ALTER TABLE `tasks` ADD COLUMN $it") }
          db.execSQL("ALTER TABLE `users` ADD COLUMN `skills` TEXT")
          db.execSQL("ALTER TABLE `users` ADD COLUMN `about` TEXT")
        }
      }

    /**
     * v4 -> v5: who wants which job. One new table; nothing that exists is touched, so there is no
     * row this can lose. Jobs already taken stay with the helper who has them.
     */
    val MIGRATION_4_5 =
      object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "CREATE TABLE IF NOT EXISTS `job_offers` (`taskId` INTEGER NOT NULL, " +
              "`helperId` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`taskId`, `helperId`))"
          )
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_job_offers_helperId` ON `job_offers` (`helperId`)")
        }
      }

    /** v5 -> v6: who has blocked whom, and reports. Two new tables; nothing that exists is touched. */
    val MIGRATION_5_6 =
      object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            "CREATE TABLE IF NOT EXISTS `blocks` (`blockerId` TEXT NOT NULL, `blockedId` TEXT NOT NULL, " +
              "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`blockerId`, `blockedId`))"
          )
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_blocks_blockedId` ON `blocks` (`blockedId`)")
          db.execSQL(
            "CREATE TABLE IF NOT EXISTS `reports` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
              "`reporterId` TEXT NOT NULL, `reportedId` TEXT NOT NULL, `taskTitle` TEXT NOT NULL, " +
              "`reason` TEXT NOT NULL, `details` TEXT NOT NULL, `chat` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)"
          )
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_reports_reporterId` ON `reports` (`reporterId`)")
        }
      }

    /**
     * v6 -> v7: forgets gender, birth year, city, state and PIN code. They were asked for at sign-up
     * and nobody was ever shown them.
     *
     * `users` is rebuilt without the five columns, since the SQLite on older phones cannot drop one.
     * Everything else about every account is copied across, so signing in works as before. The file as
     * it was is kept by [DatabaseBackup] first.
     */
    val MIGRATION_6_7 =
      object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `users_new` (
              `id` TEXT NOT NULL,
              `fullName` TEXT NOT NULL,
              `mobile` TEXT NOT NULL,
              `email` TEXT,
              `passwordHash` TEXT NOT NULL,
              `passwordSalt` TEXT NOT NULL,
              `preferredLanguage` TEXT NOT NULL,
              `createdAt` INTEGER NOT NULL,
              `skills` TEXT,
              `about` TEXT,
              PRIMARY KEY(`id`)
            )
            """
              .trimIndent()
          )
          val kept =
            "`id`, `fullName`, `mobile`, `email`, `passwordHash`, `passwordSalt`, `preferredLanguage`, " +
              "`createdAt`, `skills`, `about`"
          db.execSQL("INSERT INTO `users_new` ($kept) SELECT $kept FROM `users`")
          db.execSQL("DROP TABLE `users`")
          db.execSQL("ALTER TABLE `users_new` RENAME TO `users`")
          db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_users_mobile` ON `users` (`mobile`)")
        }
      }

    /**
     * v7 -> v8: the price of a job, and what a helper was paid. Three nullable columns and one new
     * table; no row that exists is changed. Jobs and offers from before stay without a price, because
     * nobody ever said one.
     */
    val MIGRATION_7_8 =
      object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE `tasks` ADD COLUMN `agreedPrice` INTEGER")
          db.execSQL("ALTER TABLE `tasks` ADD COLUMN `proposedPrice` INTEGER")
          db.execSQL("ALTER TABLE `job_offers` ADD COLUMN `price` INTEGER")
          db.execSQL(
            "CREATE TABLE IF NOT EXISTS `earnings` (`taskId` INTEGER NOT NULL, `helperId` TEXT NOT NULL, " +
              "`amount` INTEGER NOT NULL, `paidAt` INTEGER NOT NULL, PRIMARY KEY(`taskId`, `helperId`))"
          )
          db.execSQL("CREATE INDEX IF NOT EXISTS `index_earnings_helperId` ON `earnings` (`helperId`)")
        }
      }

    /**
     * v8 -> v9: whether a review may be shown to others. Empty on every review already written: the
     * app had only said that the stars would be seen.
     */
    val MIGRATION_8_9 =
      object : Migration(8, 9) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL("ALTER TABLE `tasks` ADD COLUMN `reviewShared` INTEGER")
        }
      }

    /** Every step from the first schema a phone may still have. A new one must be added here. */
    val MIGRATIONS = arrayOf(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9)
  }
}
