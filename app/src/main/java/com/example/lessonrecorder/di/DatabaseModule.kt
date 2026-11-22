package com.example.lessonrecorder.di

import android.content.Context
import androidx.room.Room
import com.example.lessonrecorder.data.db.LessonDao
import com.example.lessonrecorder.data.db.LessonDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun db(@ApplicationContext c: Context): LessonDatabase = Room.databaseBuilder(c, LessonDatabase::class.java, "lessons.db").build()

    @Provides fun dao(db: LessonDatabase): LessonDao = db.dao()
}
