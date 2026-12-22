package com.tracap.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "cookies",
    indices = [Index(value = ["domain", "name", "path"], unique = true)],
)
data class CookieEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val domain: String,
    val name: String,
    val value: String,
    val path: String = "/",
    val expiresAtMs: Long = 0,
    val secure: Boolean = false,
    val httpOnly: Boolean = false,
    val sameSite: String? = null,
    val lastSeenMs: Long = System.currentTimeMillis(),
)
