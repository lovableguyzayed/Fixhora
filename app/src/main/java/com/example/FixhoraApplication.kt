package com.example

import android.app.Application
import com.example.data.repository.TaskRepository
import com.example.data.room.AppDatabase

import com.example.data.repository.ChatRepository

class FixhoraApplication : Application() {
    lateinit var database: AppDatabase
    lateinit var taskRepository: TaskRepository
    lateinit var chatRepository: ChatRepository

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.open(applicationContext)
        
        taskRepository = TaskRepository(database.taskDao())
        chatRepository = ChatRepository(database.chatDao())
    }
}
