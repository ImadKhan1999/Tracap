package com.tracap.data.model

/** Metadata about an installed application whose traffic may be captured. */
data class AppInfo(
    val packageName: String,
    val label: String,
    val uid: Int,
    val isSystemApp: Boolean = false,
)
