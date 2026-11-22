package com.example.lessonrecorder.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.lessonrecorder.data.model.Lesson
import com.example.lessonrecorder.data.model.Meta
import com.example.lessonrecorder.util.FileUtils
import kotlinx.serialization.encodeToString
import java.io.File

/** Индекс для UI; источник истины — meta.json на диске. */
@Entity(tableName = "lessons")
data class LessonEntity(
    @PrimaryKey val id: String,
    val subject: String,
    val createdAt: Long,
    val keep: Boolean,
    val metaJson: String
) {
    fun meta(): Meta = FileUtils.json.decodeFromString(Meta.serializer(), metaJson)
    fun toLesson(root: File) = Lesson(id, File(root, id), meta())

    companion object {
        fun of(id: String, m: Meta) =
            LessonEntity(id, m.subject, m.createdAt, m.keep, FileUtils.json.encodeToString(m))
    }
}
