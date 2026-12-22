package com.tracap.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "traffic",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("sessionId"), Index("host"), Index("startTimeMs")],
)
data class TrafficEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val protocol: String,
    val state: String,
    val method: String,
    val scheme: String,
    val host: String,
    val port: Int,
    val path: String,
    val statusCode: Int,
    val statusMessage: String,
    @ColumnInfo(name = "requestHeaders") val requestHeaders: Map<String, String>,
    @ColumnInfo(name = "responseHeaders") val responseHeaders: Map<String, String>,
    val requestBody: ByteArray?,
    val responseBody: ByteArray?,
    val requestSize: Long,
    val responseSize: Long,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val appPackage: String?,
    val appLabel: String?,
    val remoteAddress: String,
) {
    override fun equals(other: Any?) = this === other || (other is TrafficEntity && other.id == id)
    override fun hashCode() = id.hashCode()
}
