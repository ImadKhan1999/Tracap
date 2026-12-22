package com.tracap.core.rules

import com.tracap.data.model.TrafficEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Re-fires one or more captured requests as-is, in sequence (with delay) or in parallel. */
class ReplayEngine(private val sender: RequestSender = RequestSender()) {

    suspend fun replayOne(entry: TrafficEntry): TrafficEntry = sender.send(entry)

    /** Replay [entries] sequentially with [delayMs] between each. */
    suspend fun replaySequence(entries: List<TrafficEntry>, delayMs: Long = 0): List<TrafficEntry> =
        withContext(Dispatchers.IO) {
            val results = ArrayList<TrafficEntry>(entries.size)
            for ((i, e) in entries.withIndex()) {
                if (i > 0 && delayMs > 0) delay(delayMs)
                results += sender.send(e)
            }
            results
        }

    /** Replay [entries] in parallel and collect all responses. */
    suspend fun replayParallel(entries: List<TrafficEntry>): List<TrafficEntry> = coroutineScope {
        entries.map { async(Dispatchers.IO) { sender.send(it) } }.awaitAll()
    }
}
