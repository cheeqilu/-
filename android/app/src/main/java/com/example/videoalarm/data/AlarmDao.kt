package com.example.videoalarm.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.example.videoalarm.data.Alarm
import kotlinx.coroutines.flow.Flow

@Dao
interface AlarmDao {

    @Insert
    suspend fun insert(alarm: Alarm) : Long

    @Update
    suspend fun update(alarm: Alarm)

    @Delete
    suspend fun delete(alarm: Alarm)


    @Query("SELECT * FROM Alarm ORDER BY clockTime ASC")
    fun getAllAlarms(): Flow<List<Alarm>>

    @Query("SELECT * FROM Alarm WHERE id = :id")
    fun getAlarm(id : Long) : Flow<Alarm>

    @Query("SELECT * FROM Alarm WHERE id = :id")
    suspend fun getById(id: Long): Alarm?

    @Query("SELECT * FROM Alarm WHERE isActive = 1")
    suspend fun activeAlarms(): List<Alarm>

    // Only consume the occurrence we read. A concurrent change to its date or
    // time must not be overwritten by a delayed system broadcast.
    @Query("""
        UPDATE Alarm SET isActive = 0
        WHERE id = :id AND isActive = 1 AND daysOfWeek = '0000000'
          AND clockTime = :minuteOfDay AND date = :utcDateMillis
    """)
    suspend fun disableOneShot(id: Long, minuteOfDay: Int, utcDateMillis: Long): Int

}

//@Query("delete from Alarm where id = :id")
//    fun deleteAlarm(id : Long)
