package com.cognara.app.ui

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

/** Android TextToSpeech wrapper for the teacher voice. */
class TeacherTts(context: Context) {
    @Volatile
    private var ready = false
    private var pending: String? = null
    private var pendingPitch: Float? = null
    private var rate = 1.0f
    private var pitch = 1.0f

    private val engine: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
            ready = true
            engine.language = Locale.CHINA
            engine.setSpeechRate(rate)
            engine.setPitch(pitch)
            pending?.let { text ->
                val p = pendingPitch
                if (p != null) speak(text, p) else speak(text)
            }
            pending = null
            pendingPitch = null
        }
    }

    fun setRate(value: Float) {
        rate = value.coerceIn(0.5f, 2.0f)
        if (ready) engine.setSpeechRate(rate)
    }

    fun setPitch(value: Float) {
        pitch = value.coerceIn(0.5f, 2.0f)
        if (ready) engine.setPitch(pitch)
    }

    fun speak(text: String) {
        if (text.isBlank()) return
        if (!ready) {
            pending = text
            pendingPitch = null
            return
        }
        engine.setPitch(pitch)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "cognara-teacher")
    }

    /** Speak with a one-off pitch (does not change the stored pitch). */
    fun speak(text: String, pitch: Float) {
        if (text.isBlank()) return
        val clamped = pitch.coerceIn(0.5f, 2.0f)
        if (!ready) {
            pending = text
            pendingPitch = clamped
            return
        }
        engine.setPitch(clamped)
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "cognara-teacher")
    }

    fun stop() {
        pending = null
        pendingPitch = null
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
fun rememberTeacherTts(rate: Float): TeacherTts = rememberTeacherTts(rate, 1.0f)

@Composable
fun rememberTeacherTts(rate: Float, pitch: Float): TeacherTts {
    val context = LocalContext.current
    val tts = remember { TeacherTts(context) }
    DisposableEffect(tts) {
        onDispose { tts.shutdown() }
    }
    LaunchedEffect(rate) { tts.setRate(rate) }
    LaunchedEffect(pitch) { tts.setPitch(pitch) }
    return tts
}
