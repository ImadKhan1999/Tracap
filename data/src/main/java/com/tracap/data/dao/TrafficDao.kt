package com.tracap.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.tracap.data.entity.TrafficEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TrafficDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: TrafficEntity): Long

    @Update
    suspend fun update(entity: TrafficEntity)

    @Query("SELECT * FROM traffic WHERE sessionId = :sessionId ORDER BY startTimeMs DESC")
    fun observeBySession(sessionId: Long): Flow<List<TrafficEntity>>

    @Query("SELECT * FROM traffic ORDER BY startTimeMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 500): Flow<List<TrafficEntity>>

    @Query("SELECT * FROM traffic WHERE id = :id")
    suspend fun getById(id: Long): TrafficEntity?

    @Query("SELECT * FROM traffic WHERE id = :id")
    fun observeById(id: Long): Flow<TrafficEntity?>

    /** Full-text-ish search across host, path, headers and decoded bodies. */
    @Query(
        """
        SELECT * FROM traffic
        WHERE host LIKE '%' || :query || '%'
           OR path LIKE '%' || :query || '%'
           OR requestHeaders LIKE '%' || :query || '%'
           OR responseHeaders LIKE '%' || :query || '%'
           OR CAST(requestBody AS TEXT) LIKE '%' || :query || '%'
           OR CAST(responseBody AS TEXT) LIKE '%' || :query || '%'
        ORDER BY startTimeMs DESC
        """
    )
    fun search(query: String): Flow<List<TrafficEntity>>

    @Query("SELECT host, COUNT(*) AS count FROM traffic GROUP BY host ORDER BY count DESC LIMIT :limit")
    fun topHosts(limit: Int = 10): Flow<List<HostCount>>

    @Query("SELECT COUNT(*) FROM traffic WHERE sessionId = :sessionId")
    suspend fun countForSession(sessionId: Long): Int

    @Query("DELETE FROM traffic WHERE sessionId = :sessionId")
    suspend fun deleteBySession(sessionId: Long)

    @Query("DELETE FROM traffic")
    suspend fun clear()

    data class HostCount(val host: String, val count: Int)
}
