package com.tracap.data.model

/** Lifecycle state of a single captured traffic entry. */
enum class TrafficState {
    PENDING,
    REQUESTING,
    WAITING_RESPONSE,
    RECEIVING,
    COMPLETE,
    FAILED,
    BREAKPOINT_PAUSED,
    MOCKED;

    val isTerminal: Boolean
        get() = this == COMPLETE || this == FAILED
}
