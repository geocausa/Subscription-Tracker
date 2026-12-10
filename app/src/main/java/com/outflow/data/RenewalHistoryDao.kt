package com.outflow.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RenewalHistoryDao {
    @Query("SELECT * FROM renewal_history ORDER BY id")
    suspend fun snapshot(): List<RenewalHistory>

    @Query("SELECT * FROM renewal_history ORDER BY confirmedOn DESC, id DESC")
    fun getAll(): Flow<List<RenewalHistory>>

    @Query("SELECT * FROM renewal_history WHERE subscriptionId = :subscriptionId ORDER BY confirmedOn DESC, id DESC")
    fun getForSubscription(subscriptionId: Long): Flow<List<RenewalHistory>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: RenewalHistory): Long

    @Query("DELETE FROM renewal_history WHERE subscriptionId = :subscriptionId")
    suspend fun deleteForSubscription(subscriptionId: Long)

    @Query("DELETE FROM renewal_history")
    suspend fun deleteAll()
}
