package com.example.data.repository

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.room.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Editing a profile must never touch what the account signs in with. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class UserRepositoryTest {

  private lateinit var database: AppDatabase
  private lateinit var repository: UserRepository

  @Before
  fun setUp() {
    val context: Context = ApplicationProvider.getApplicationContext()
    database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    repository = UserRepository(database.userDao())
  }

  @After
  fun tearDown() {
    database.close()
  }

  @Test
  fun `editing the profile changes only what was edited`() = runBlocking {
    val before =
      (repository.register("Anita Rao", "9876500001", "anita@example.com", "password123") as AuthResult.Success).user

    val saved =
      repository.updateProfile(
        userId = before.id,
        fullName = " Anita Sharma ",
        preferredLanguage = "hi",
        skills = listOf("repairs"),
        about = "Ten years of plumbing",
      )

    assertTrue(saved)
    assertEquals(
      before.copy(fullName = "Anita Sharma", preferredLanguage = "hi", skills = "repairs", about = "Ten years of plumbing"),
      repository.findById(before.id),
    )
    assertTrue(repository.login("9876500001", "password123") is AuthResult.Success)
  }

  @Test
  fun `an account that is gone is not saved`() = runBlocking {
    assertFalse(repository.updateProfile(userId = "nobody", fullName = "Anita", preferredLanguage = "en"))
  }
}
