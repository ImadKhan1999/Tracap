package com.tracap.data.repository

import com.tracap.data.dao.SessionDao
import com.tracap.data.dao.TrafficDao
import com.tracap.data.entity.SessionEntity
import com.tracap.data.model.TrafficEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** CRUD + reactive queries for captured traffic and capture sessions. */
@Singleton
class TrafficRepository @Inject constructor(
    private val trafficDao: TrafficDao,
    private val sessionDao: SessionDao,
) {
    fun observeRecent(limit: Int = 500): Flow<List<TrafficEntry>> =
        trafficDao.observeRecent(limit).map { list -> list.map(TrafficMapper::toDomain) }

    fun observeBySession(sessionId: Long): Flow<List<TrafficEntry>> =
        trafficDao.observeBySession(sessionId).map { list -> list.map(TrafficMapper::toDomain) }

    fun search(query: String): Flow<List<TrafficEntry>> =
        trafficDao.search(query).map { list -> list.map(TrafficMapper::toDomain) }

    fun observeEntry(id: Long): Flow<TrafficEntry?> =
        trafficDao.observeById(id).map { it?.let(TrafficMapper::toDomain) }

    fun topHosts(limit: Int = 10): Flow<List<TrafficDao.HostCount>> = trafficDao.topHosts(limit)

    suspend fun getEntry(id: Long): TrafficEntry? = trafficDao.getById(id)?.let(TrafficMapper::toDomain)

    suspend fun save(entry: TrafficEntry): Long {
        val entity = TrafficMapper.toEntity(entry)
        return if (entry.id == 0L) trafficDao.insert(entity) else {
            trafficDao.update(entity); entry.id
        }
    }

    suspend fun clearAll() = trafficDao.clear()

    // -- Sessions --

    fun observeSessions(): Flow<List<SessionEntity>> = sessionDao.observeAll()

    suspend fun startSession(name: String): Long {
        sessionDao.clearActive()
        return sessionDao.insert(
            SessionEntity(name = name, createdAtMs = System.currentTimeMillis(), isActive = true)
        )
    }

    suspend fun endSession(id: Long) {
        val session = sessionDao.getById(id) ?: return
        val count = trafficDao.countForSession(id)
        sessionDao.update(
            session.copy(isActive = false, endedAtMs = System.currentTimeMillis(), entryCount = count)
        )
    }

    suspend fun activeSession(): SessionEntity? = sessionDao.getActive()

    suspend fun deleteSession(id: Long) {
        trafficDao.deleteBySession(id)
        sessionDao.delete(id)
    }
}
