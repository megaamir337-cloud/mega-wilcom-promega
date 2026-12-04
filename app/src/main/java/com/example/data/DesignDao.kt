package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DesignDao {
    @Query("SELECT * FROM designs ORDER BY updatedAt DESC")
    fun observeAllDesigns(): Flow<List<DesignEntity>>

    @Query("SELECT * FROM designs WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DesignEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DesignEntity)

    @Query("DELETE FROM designs WHERE id = :id")
    suspend fun deleteById(id: String)
}
