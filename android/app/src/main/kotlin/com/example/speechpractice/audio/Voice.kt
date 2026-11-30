package com.example.speechpractice.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID

/**
 * Audio engine with separate voice and effects channels (TEC-11, SET-07).
 *
 * PLACEHOLDER: the voice uses the device's own British English text-to-speech until the studio
 * recordings in spec 9.4 exist. Recorded clips, named by item id, should replace [speak] calls
 * for content items; the interface stays the same.
 */
class Voice(context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val callbacks = HashMap<String, () -> Unit>()
    private var ready = false
    private var pending: Pair<String, (() -> Unit)?>? = null
    var voiceVolume = 1f
    var effectsVolume = 0.7f

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
        if (ready) {
            val r = tts.setLanguage(Locale.UK)
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) tts.language = Locale.ENGLISH
            tts.setSpeechRate(0.85f)
            tts.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            pending?.let { (t, cb) -> speak(t, cb) }
            pending = null
        }
    }.also {
        it.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {}
            override fun onDone(id: String) = fire(id)
            @Deprecated("Deprecated in Java")
            override fun onError(id: String) = fire(id)
            override fun onError(id: String, errorCode: Int) = fire(id)
        })
    }

    private fun fire(id: String) {
        val cb = synchronized(callbacks) { callbacks.remove(id) } ?: return
        main.post(cb)
    }

    /** Speaks [text]; [onDone] runs on the main thread when it finishes, or at once if speech is unavailable. */
    fun speak(text: String, onDone: (() -> Unit)? = null) {
        if (!ready) {
            pending = text to onDone
            // If the engine never starts, don't hold the child up (ENG-07 timer still applies).
            main.postDelayed({ if (!ready) { pending = null; onDone?.invoke() } }, 2500)
            return
        }
        val id = UUID.randomUUID().toString()
        if (onDone != null) synchronized(callbacks) { callbacks[id] = onDone }
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, voiceVolume) }
        if (voiceVolume <= 0f) { onDone?.let { main.post(it) }; return }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, id)
    }

    fun stop() {
        tts.stop()
        val cbs = synchronized(callbacks) { callbacks.values.toList().also { callbacks.clear() } }
        cbs.forEach { main.post(it) }
    }

    // Simple effect tones until the commissioned sound design exists (9.4 / 10.3).
    private var tones: ToneGenerator? = null
    private var toneVolume = -1

    fun effect(kind: Effect) {
        val vol = (effectsVolume * 60).toInt()
        if (vol <= 0) return
        if (tones == null || toneVolume != vol) {
            tones?.release()
            tones = try { ToneGenerator(AudioManager.STREAM_MUSIC, vol) } catch (_: RuntimeException) { null }
            toneVolume = vol
        }
        tones?.startTone(
            when (kind) {
                Effect.TAP -> ToneGenerator.TONE_PROP_BEEP
                Effect.POP -> ToneGenerator.TONE_PROP_ACK
                Effect.CHEER -> ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD
            },
            if (kind == Effect.CHEER) 300 else 80,
        )
    }

    fun shutdown() {
        tts.shutdown()
        tones?.release()
    }
}

enum class Effect { TAP, POP, CHEER }
