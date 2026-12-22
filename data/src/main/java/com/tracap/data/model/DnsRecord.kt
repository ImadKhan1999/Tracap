package com.tracap.data.model

/** A resolved DNS query/response observed on captured UDP:53 traffic. */
data class DnsRecord(
    val id: Long = 0,
    val queryName: String,
    val recordType: String,
    val resolvedAddresses: List<String> = emptyList(),
    val ttlSeconds: Int = 0,
    val responseCode: String = "NOERROR",
    val timestampMs: Long = System.currentTimeMillis(),
    val sourcePackage: String? = null,
)
