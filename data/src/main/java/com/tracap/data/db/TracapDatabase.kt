package com.tracap.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.tracap.data.dao.CookieDao
import com.tracap.data.dao.NoteDao
import com.tracap.data.dao.RuleDao
import com.tracap.data.dao.SessionDao
import com.tracap.data.dao.TrafficDao
import com.tracap.data.entity.Converters
import com.tracap.data.entity.CookieEntity
import com.tracap.data.entity.NoteEntity
import com.tracap.data.entity.RuleEntity
import com.tracap.data.entity.SessionEntity
import com.tracap.data.entity.TrafficEntity

@Database(
    entities = [
        TrafficEntity::class,
        SessionEntity::class,
        RuleEntity::class,
        CookieEntity::class,
        NoteEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class TracapDatabase : RoomDatabase() {
    abstract fun trafficDao(): TrafficDao
    abstract fun sessionDao(): SessionDao
    abstract fun ruleDao(): RuleDao
    abstract fun cookieDao(): CookieDao
    abstract fun noteDao(): NoteDao

    companion object {
        const val NAME = "tracap.db"
    }
}
