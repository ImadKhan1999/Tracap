package com.tracap.data.repository

import com.tracap.data.entity.TrafficEntity
import com.tracap.data.model.Protocol
import com.tracap.data.model.TrafficEntry
import com.tracap.data.model.TrafficState

/** Maps between the [TrafficEntity] persistence type and the [TrafficEntry] domain model. */
object TrafficMapper {

    fun toEntity(e: TrafficEntry): TrafficEntity = TrafficEntity(
        id = e.id,
        sessionId = e.sessionId,
        protocol = e.protocol.name,
        state = e.state.name,
        method = e.method,
        scheme = e.scheme,
        host = e.host,
        port = e.port,
        path = e.path,
        statusCode = e.statusCode,
        statusMessage = e.statusMessage,
        requestHeaders = e.requestHeaders,
        responseHeaders = e.responseHeaders,
        requestBody = e.requestBody,
        responseBody = e.responseBody,
        requestSize = e.requestSize,
        responseSize = e.responseSize,
        startTimeMs = e.startTimeMs,
        endTimeMs = e.endTimeMs,
        appPackage = e.appPackage,
        appLabel = e.applabel,
        remoteAddress = e.remoteAddress,
    )

    fun toDomain(e: TrafficEntity): TrafficEntry = TrafficEntry(
        id = e.id,
        sessionId = e.sessionId,
        protocol = runCatching { Protocol.valueOf(e.protocol) }.getOrDefault(Protocol.UNKNOWN),
        state = runCatching { TrafficState.valueOf(e.state) }.getOrDefault(TrafficState.PENDING),
        method = e.method,
        scheme = e.scheme,
        host = e.host,
        port = e.port,
        path = e.path,
        statusCode = e.statusCode,
        statusMessage = e.statusMessage,
        requestHeaders = e.requestHeaders,
        responseHeaders = e.responseHeaders,
        requestBody = e.requestBody,
        responseBody = e.responseBody,
        requestSize = e.requestSize,
        responseSize = e.responseSize,
        startTimeMs = e.startTimeMs,
        endTimeMs = e.endTimeMs,
        appPackage = e.appPackage,
        applabel = e.appLabel,
        remoteAddress = e.remoteAddress,
    )
}
