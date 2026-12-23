package com.tracap.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.tracap.data.entity.RuleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RuleDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: RuleEntity): Long

    @Update
    suspend fun update(entity: RuleEntity)

    @Delete
    suspend fun delete(entity: RuleEntity)

    @Query("DELETE FROM rules WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM rules ORDER BY priority DESC, id ASC")
    fun observeAll(): Flow<List<RuleEntity>>

    @Query("SELECT * FROM rules WHERE type = :type AND enabled = 1 ORDER BY priority DESC")
    suspend fun getEnabledByType(type: String): List<RuleEntity>

    @Query("SELECT * FROM rules WHERE type = :type ORDER BY priority DESC, id ASC")
    suspend fun getByType(type: String): List<RuleEntity>

    @Query("SELECT * FROM rules WHERE type = :type ORDER BY priority DESC")
    fun observeByType(type: String): Flow<List<RuleEntity>>
}
