package com.tracap.data.model

/** A single cookie tracked per-domain, editable in the Cookie Manager. */
data class CookieEntry(
    val id: Long = 0,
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
