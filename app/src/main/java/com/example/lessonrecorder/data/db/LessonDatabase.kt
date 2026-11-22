package com.example.lessonrecorder.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [LessonEntity::class], version = 1, exportSchema = false)
abstract class LessonDatabase : RoomDatabase() {
    abstract fun dao(): LessonDao
}
