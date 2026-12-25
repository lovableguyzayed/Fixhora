package com.example

import android.app.Application
import androidx.room.Room
import com.example.data.backup.DataCopy
import com.example.data.location.LocationProvider
import com.example.data.media.TaskPhotoStore
import com.example.data.repository.AccountRepository
import com.example.data.repository.ChatRepository
import com.example.data.repository.SafetyRepository
import com.example.data.repository.TaskRepository
import com.example.data.repository.UserRepository
import com.example.data.room.AppDatabase
import com.example.data.room.DatabaseBackup
import com.example.data.seed.DemoDataSeeder
import com.example.data.session.SessionManager
import com.example.data.update.ApkInstaller
import com.example.data.update.UpdateRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Composition root. Holds the single database instance and the repositories built on it; screens
 * reach these through `LocalContext.current.applicationContext as FixhoraApplication`.
 */
class FixhoraApplication : Application() {

  lateinit var database: AppDatabase
    private set

  lateinit var taskRepository: TaskRepository
    private set

  lateinit var chatRepository: ChatRepository
    private set

  lateinit var safetyRepository: SafetyRepository
    private set

  lateinit var userRepository: UserRepository
    private set

  lateinit var sessionManager: SessionManager
    private set

  lateinit var accountRepository: AccountRepository
    private set

  lateinit var taskPhotoStore: TaskPhotoStore
    private set

  lateinit var dataCopy: DataCopy
    private set

  lateinit var locationProvider: LocationProvider
    private set

  lateinit var updateRepository: UpdateRepository
    private set

  lateinit var apkInstaller: ApkInstaller
    private set

  private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onCreate() {
    super.onCreate()

    val databaseBackup = DatabaseBackup(this)
    databaseBackup.beforeUpgrade(AppDatabase.DATABASE_NAME, AppDatabase.VERSION)
    database =
      Room.databaseBuilder(applicationContext, AppDatabase::class.java, AppDatabase.DATABASE_NAME)
        .addMigrations(*AppDatabase.MIGRATIONS)
        // The app must never silently delete a user's tasks, so only the pre-release v1 schema —
        // which no shipped build ever wrote — may be dropped. Any other missing migration surfaces
        // as an error instead of as data loss. Debug builds used to wipe everything instead, and
        // debug builds are what people have on their phones.
        .fallbackToDestructiveMigrationFrom(dropAllTables = true, 1)
        .build()

    taskRepository = TaskRepository(database)
    chatRepository = ChatRepository(database.chatDao())
    safetyRepository = SafetyRepository(database, taskRepository)
    userRepository = UserRepository(database.userDao())
    sessionManager = SessionManager(this)
    taskPhotoStore = TaskPhotoStore(this)
    dataCopy = DataCopy(this, database, taskPhotoStore, keepSamples = BuildConfig.DEBUG)
    accountRepository =
      AccountRepository(
        database,
        onAccountDeleted = {
          databaseBackup.deleteAll()
          dataCopy.forgetEverything()
        },
      )
    locationProvider = LocationProvider(this)
    updateRepository = UpdateRepository()
    apkInstaller = ApkInstaller(this)

    if (BuildConfig.DEBUG) {
      // Seeded once, from here only. Previously both TaskViewModel and HelperViewModel seeded on
      // init, which could race into a doubled data set, and it ran in release builds too.
      applicationScope.launch { DemoDataSeeder(database.taskDao()).seedIfEmpty() }
    }
  }
}
