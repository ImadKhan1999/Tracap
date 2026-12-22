package com.tracap.data.model

/** Application-layer protocol detected for a captured exchange. */
enum class Protocol {
    HTTP_1_0,
    HTTP_1_1,
    HTTP_2,
    WEBSOCKET,
    SSE,
    GRPC,
    TCP,
    UDP,
    UNKNOWN;

    val isHttp: Boolean
        get() = this == HTTP_1_0 || this == HTTP_1_1 || this == HTTP_2
}
