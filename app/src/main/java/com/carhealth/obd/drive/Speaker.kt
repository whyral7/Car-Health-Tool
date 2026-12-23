package com.carhealth.obd.drive

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** Speaks through the phone or, when connected, the car's speakers. Lowers music while talking. */
class Speaker(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes).build()

    private var engine: TextToSpeech? = null
    private var ready = false
    private var waiting: Pair<String, () -> Unit>? = null
    private var onDone: () -> Unit = {}

    /** Call on the main thread. [done] runs on the main thread when speech ends or fails. */
    fun say(line: String, done: () -> Unit = {}) {
        val text = line.replace("°C", "degrees").replace("psi", "P S I").replace(Regex("(\\d) V\\b"), "$1 volts")
        if (ready) return speak(text, done)
        waiting = text to done
        if (engine != null) return
        engine = TextToSpeech(context) { status ->
            main.post {
                val (pendingText, pendingDone) = waiting ?: return@post
                waiting = null
                if (status == TextToSpeech.SUCCESS) {
                    ready = true
                    setUp()
                    speak(pendingText, pendingDone)
                } else {
                    engine = null
                    pendingDone()
                }
            }
        }
    }

    fun stop() {
        engine?.stop()
        finish()
    }

    private fun setUp() = engine?.apply {
        val indian = Locale.forLanguageTag("en-IN")
        language = if (isLanguageAvailable(indian) >= TextToSpeech.LANG_AVAILABLE) indian else Locale.UK
        setAudioAttributes(attributes)
        setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) { main.post(::finish) }
            @Suppress("OVERRIDE_DEPRECATION")
            override fun onError(id: String?) { main.post(::finish) }
        })
    }

    private fun speak(text: String, done: () -> Unit) {
        onDone = done
        audio.requestAudioFocus(focus)
        if (engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "health") != TextToSpeech.SUCCESS) finish()
    }

    private fun finish() {
        audio.abandonAudioFocusRequest(focus)
        onDone.also { onDone = {} }()
    }
}
