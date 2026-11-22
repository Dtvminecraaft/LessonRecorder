package com.example.lessonrecorder.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface LessonDao {
    @Query("SELECT * FROM lessons ORDER BY createdAt DESC") fun observeAll(): Flow<List<LessonEntity>>
    @Query("SELECT * FROM lessons WHERE id = :id") fun observe(id: String): Flow<LessonEntity?>
    @Query("SELECT * FROM lessons") suspend fun all(): List<LessonEntity>
    @Query("SELECT subject FROM lessons GROUP BY subject ORDER BY MAX(createdAt) DESC LIMIT 6")
    suspend fun recentSubjects(): List<String>
    @Upsert suspend fun upsert(e: LessonEntity)
    @Query("DELETE FROM lessons WHERE id = :id") suspend fun delete(id: String)
    @Query("DELETE FROM lessons") suspend fun clear()
}
