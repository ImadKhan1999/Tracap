package com.tracap.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAtMs: Long,
    val endedAtMs: Long = 0,
    val entryCount: Int = 0,
    val totalBytes: Long = 0,
    val isActive: Boolean = false,
    val note: String = "",
)
