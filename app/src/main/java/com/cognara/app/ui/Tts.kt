package com.cognara.app.ui

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/** Android TextToSpeech wrapper for the teacher voice. */
class TeacherTts(context: Context) {
    @Volatile
    private var ready = false
    private var pending: String? = null
    private var rate = 1.0f

    private val engine: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
            ready = true
            engine.language = Locale.CHINA
            engine.setSpeechRate(rate)
            pending?.let { speak(it) }
            pending = null
        }
    }

    fun setRate(value: Float) {
        rate = value.coerceIn(0.5f, 2.0f)
        if (ready) engine.setSpeechRate(rate)
    }

    fun speak(text: String) {
        if (text.isBlank()) return
        if (!ready) {
            pending = text
            return
        }
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "cognara-teacher")
    }

    fun stop() {
        pending = null
        runCatching { engine.stop() }
    }

    fun shutdown() {
        runCatching {
            engine.stop()
            engine.shutdown()
        }
    }
}

@Composable
fun rememberTeacherTts(rate: Float): TeacherTts {
    val context = LocalContext.current
    val tts = remember { TeacherTts(context) }
    DisposableEffect(tts) {
        onDispose { tts.shutdown() }
    }
    androidx.compose.runtime.LaunchedEffect(rate) { tts.setRate(rate) }
    return tts
}
