package com.example.data.room

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val status: String, // "draft" or "submitted"
    val categoryId: String?,
    val locationQuery: String,
    val useCurrentLocation: Boolean,
    val selectedDistance: Int,
    val descriptionTitle: String,
    val descriptionDetails: String,
    val minBudget: String,
    val maxBudget: String,
    val photoUris: String, // Stored as comma-separated string for simplicity
    @ColumnInfo(defaultValue = "") val neededOn: String = "", // yyyy-MM-dd
    @ColumnInfo(defaultValue = "any") val neededTime: String = "any", // any, morning, afternoon, evening
    @ColumnInfo(defaultValue = "") val customerName: String = "",
    @ColumnInfo(defaultValue = "") val customerPhone: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null
)
