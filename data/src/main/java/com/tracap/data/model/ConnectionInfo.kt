package com.tracap.data.model

/** Low-level transport connection metadata associated with a capture. */
data class ConnectionInfo(
    val sourceAddress: String,
    val sourcePort: Int,
    val destAddress: String,
    val destPort: Int,
    val protocol: Protocol,
    val uid: Int = -1,
    val packageName: String? = null,
) {
    val remote: String get() = "$destAddress:$destPort"
}
