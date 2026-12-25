package com.example.data.session

import android.content.Context
import android.content.res.Resources
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.sessionDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "fixhora_session")

/**
 * The app language the phone's own settings ask for.
 *
 * Read from the system's resources, not the app's: a choice made inside the app must not be able to
 * feed back into it.
 */
fun phoneLanguage(): AppLanguage {
  val locales = Resources.getSystem().configuration.locales
  return AppLanguage.forPhone((0 until locales.size()).map { locales[it].language })
}

/**
 * Persists who is signed in and their app-level preferences, so a restart does not silently drop
 * the user back to the sign-in screen.
 *
 * Reads fall back to defaults on [IOException] rather than propagating: a corrupt or unreadable
 * preferences file should sign the user out, not crash the app on launch.
 */
class SessionManager(context: Context) {

  private val dataStore = context.applicationContext.sessionDataStore

  private object Keys {
    val USER_ID = stringPreferencesKey("logged_in_user_id")
    val ACTIVE_ROLE = stringPreferencesKey("active_role")
    val LANGUAGE = stringPreferencesKey("language")
    val THEME = stringPreferencesKey("theme")
    val LAST_UPDATE_CHECK = longPreferencesKey("last_update_check_at")

    fun guestTasksDeclined(userId: String) = stringSetPreferencesKey("guest_tasks_declined_$userId")

    fun guestTasksMoved(userId: String) = stringSetPreferencesKey("guest_tasks_moved_$userId")
  }

  val session: Flow<Session> =
    dataStore.data
      .catch { cause -> if (cause is IOException) emit(emptyPreferences()) else throw cause }
      .map { prefs ->
        Session(
          userId = prefs[Keys.USER_ID],
          activeRole = UserRole.fromStorage(prefs[Keys.ACTIVE_ROLE]),
          language = prefs[Keys.LANGUAGE]?.let(AppLanguage::fromStorage) ?: phoneLanguage(),
          theme = ThemePreference.fromStorage(prefs[Keys.THEME]),
        )
      }

  suspend fun current(): Session = session.first()

  suspend fun signIn(userId: String) {
    dataStore.edit { it[Keys.USER_ID] = userId }
  }

  /** Clears identity and the chosen role, but keeps language and theme: those are device choices. */
  suspend fun signOut() {
    dataStore.edit {
      it.remove(Keys.USER_ID)
      it.remove(Keys.ACTIVE_ROLE)
    }
  }

  suspend fun setActiveRole(role: UserRole) {
    dataStore.edit { it[Keys.ACTIVE_ROLE] = role.storageValue }
  }

  suspend fun setLanguage(language: AppLanguage) {
    dataStore.edit { it[Keys.LANGUAGE] = language.storageValue }
  }

  suspend fun setTheme(theme: ThemePreference) {
    dataStore.edit { it[Keys.THEME] = theme.storageValue }
  }

  /** What [userId] has said about the tasks posted on this phone without an account. */
  fun guestTaskAnswers(userId: String): Flow<GuestTaskAnswers> =
    dataStore.data
      .catch { cause -> if (cause is IOException) emit(emptyPreferences()) else throw cause }
      .map { prefs ->
        GuestTaskAnswers(
          declined = prefs[Keys.guestTasksDeclined(userId)].toTaskIds(),
          moved = prefs[Keys.guestTasksMoved(userId)].toTaskIds(),
        )
      }

  /** These are not theirs: do not ask [userId] about them again. */
  suspend fun declineGuestTasks(userId: String, taskIds: Collection<Int>) {
    dataStore.edit { prefs ->
      val key = Keys.guestTasksDeclined(userId)
      prefs[key] = prefs[key].orEmpty() + taskIds.map(Int::toString)
    }
  }

  /**
   * Remembers which guest tasks are about to become [userId]'s. Written before anything moves, so
   * there is always a way back, even if the app is closed halfway.
   */
  suspend fun recordGuestTasksMoving(userId: String, taskIds: Collection<Int>) {
    dataStore.edit { prefs ->
      // Added to, not replaced: a second tap must not lose an id noted by the first.
      val key = Keys.guestTasksMoved(userId)
      prefs[key] = prefs[key].orEmpty() + taskIds.map(Int::toString)
    }
  }

  /** [userId] is happy with the move, or it has been taken back. */
  suspend fun clearGuestTasksMoved(userId: String) {
    dataStore.edit { it.remove(Keys.guestTasksMoved(userId)) }
  }

  /** Removes what was remembered for an account that has been deleted. */
  suspend fun forgetAccount(userId: String) {
    dataStore.edit {
      it.remove(Keys.guestTasksDeclined(userId))
      it.remove(Keys.guestTasksMoved(userId))
    }
  }

  private fun Set<String>?.toTaskIds(): Set<Int> = orEmpty().mapNotNull { it.toIntOrNull() }.toSet()

  /**
   * When the app last asked the releases API for a newer build, or 0 if it never has.
   *
   * Kept out of [Session] on purpose: it is bookkeeping for the updater, not something a screen
   * should be recomposing on.
   */
  suspend fun lastUpdateCheckAt(): Long =
    dataStore.data
      .catch { cause -> if (cause is IOException) emit(emptyPreferences()) else throw cause }
      .first()[Keys.LAST_UPDATE_CHECK] ?: 0L

  suspend fun recordUpdateCheck(at: Long) {
    dataStore.edit { it[Keys.LAST_UPDATE_CHECK] = at }
  }
}
