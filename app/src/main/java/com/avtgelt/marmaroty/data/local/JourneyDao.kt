package com.avtgelt.marmaroty.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface JourneyDao {
    @Insert
    suspend fun insertJourney(journey: JourneyLog)

    @Query("SELECT * FROM journey_logs ORDER BY endTime DESC")
    fun getAllJourneys(): Flow<List<JourneyLog>>

    @Query("SELECT * FROM journey_logs ORDER BY endTime DESC")
    fun getAllJourneysSync(): List<JourneyLog>

    @Query("SELECT * FROM journey_logs ORDER BY endTime DESC")
    suspend fun getSavedJourneys(): List<JourneyLog>

    @Query("SELECT COUNT(*) FROM journey_logs WHERE status = 'COMPLETED'")
    suspend fun getCompletedJourneyCount(): Int

    @Query("SELECT SUM(endTime - startTime) FROM journey_logs WHERE status = 'COMPLETED'")
    suspend fun getTotalJourneyDuration(): Long?

    @Query("DELETE FROM journey_logs")
    suspend fun clearAll()
}
