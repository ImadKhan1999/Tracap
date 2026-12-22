package com.tracap.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.tracap.data.entity.CookieEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CookieDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CookieEntity): Long

    @Update
    suspend fun update(entity: CookieEntity)

    @Query("SELECT * FROM cookies ORDER BY domain, name")
    fun observeAll(): Flow<List<CookieEntity>>

    @Query("SELECT * FROM cookies WHERE domain = :domain ORDER BY name")
    fun observeByDomain(domain: String): Flow<List<CookieEntity>>

    @Query("DELETE FROM cookies WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM cookies WHERE domain = :domain")
    suspend fun deleteByDomain(domain: String)
}
