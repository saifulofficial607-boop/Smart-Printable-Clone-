package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ConvertedPdfDao {
    @Query("SELECT * FROM converted_pdfs ORDER BY createdAt DESC")
    fun getAll(): Flow<List<ConvertedPdfEntity>>

    @Query("SELECT * FROM converted_pdfs WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ConvertedPdfEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ConvertedPdfEntity): Long

    @Query("UPDATE converted_pdfs SET title = :newTitle WHERE id = :id")
    suspend fun rename(id: Long, newTitle: String)

    @Query("DELETE FROM converted_pdfs WHERE id = :id")
    suspend fun deleteById(id: Long)
}
