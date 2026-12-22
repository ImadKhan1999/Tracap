package com.tracap.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** User annotation attached to a captured traffic entry. */
@Entity(tableName = "notes", indices = [Index("trafficId")])
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trafficId: Long,
    val text: String,
    val updatedAtMs: Long = System.currentTimeMillis(),
)
