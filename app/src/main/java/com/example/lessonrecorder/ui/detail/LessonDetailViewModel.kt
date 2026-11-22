package com.example.lessonrecorder.ui.detail

import android.content.Context
import android.media.MediaPlayer
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.lessonrecorder.data.db.LessonDao
import com.example.lessonrecorder.data.model.Lesson
import com.example.lessonrecorder.util.FileUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import javax.inject.Inject

@HiltViewModel
class LessonDetailViewModel @Inject constructor(
    handle: SavedStateHandle, @ApplicationContext ctx: Context, dao: LessonDao
) : ViewModel() {
    data class Texts(val transcript: List<String> = emptyList(), val analysis: String = "", val summary: String = "")

    private val id: String = checkNotNull(handle["id"])
    private val root = FileUtils.root(ctx)
    val lesson: StateFlow<Lesson?> = dao.observe(id).map { it?.toLesson(root) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val texts = MutableStateFlow(Texts())
    val audio = MutableStateFlow<List<File>>(emptyList())
    val playing = MutableStateFlow<File?>(null)
    val pos = MutableStateFlow(0)
    val dur = MutableStateFlow(1)
    private var mp: MediaPlayer? = null

    init {
        viewModelScope.launch {
            lesson.filterNotNull().collect { l ->
                withContext(Dispatchers.IO) {
                    fun rd(n: String) = File(l.dir, n).takeIf { it.exists() }?.readText().orEmpty()
                    texts.value = Texts(rd("transcript.txt").lines().filter { it.isNotBlank() }, rd("analysis.txt"), rd("summary.txt"))
                    audio.value = listOfNotNull(l.raw.takeIf { it.exists() }, FileUtils.denoisedOf(l.dir))
                }
            }
        }
        viewModelScope.launch { while (isActive) { if (playing.value != null) pos.value = mp?.currentPosition ?: 0; delay(POLL_MS) } }
    }

    fun toggle(f: File) {
        if (playing.value == f) { mp?.pause(); playing.value = null; return }
        mp?.release()
        mp = MediaPlayer().apply {
            setDataSource(f.path); prepare(); start()
            setOnCompletionListener { playing.value = null }
        }
        dur.value = (mp?.duration ?: 1).coerceAtLeast(1)
        playing.value = f
    }

    fun seek(ms: Int) { mp?.seekTo(ms); pos.value = ms }

    override fun onCleared() { mp?.release(); super.onCleared() }

    private companion object { const val POLL_MS = 500L }
}
