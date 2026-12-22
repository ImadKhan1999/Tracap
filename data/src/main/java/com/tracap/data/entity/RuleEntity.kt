package com.tracap.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Persisted traffic-manipulation rule. [type] discriminates the rule family
 * (REWRITE, MOCK, BREAKPOINT, HIGHLIGHT, ALLOW, BLOCK, SCRIPT) and [config]
 * stores a type-specific serialized payload.
 */
@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String,
    val enabled: Boolean = true,
    val priority: Int = 0,
    val hostPattern: String = "*",
    val pathPattern: String = "*",
    val config: String = "",
    val colorArgb: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis(),
)
