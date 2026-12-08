package com.example.speechpractice.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.speechpractice.ui.Media
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/**
 * Audio engine with separate voice and effects channels (TEC-11, SET-07).
 *
 * The voice plays the recorded clips in assets/media/audio (manifest.json maps the exact spoken text to a file).
 * A phrase such as "I can see a cat" is built from a recorded opener plus the recorded word. Anything without a
 * recording falls back to the device's British English text-to-speech, so new or custom words always work.
 *
 * While it talks, the voice asks other apps (music, a podcast) to go quiet, and it stays silent during a phone call.
 * If a call or another app takes the sound away mid-line, the line counts as finished so a game waiting for it carries on.
 */
class Voice(context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val callbacks = HashMap<String, () -> Unit>()
    private var ready = false
    private var pending: Pair<String, (() -> Unit)?>? = null
    var voiceVolume = 1f
    var effectsVolume = 0.7f

    private val manifest: Map<String, String>
    private var player: MediaPlayer? = null
    private var queue: List<String> = emptyList()
    private var clipDone: (() -> Unit)? = null
    private var token = 0

    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val pool: SoundPool = SoundPool.Builder().setMaxStreams(4)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val sounds = HashMap<Effect, Int>()

    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var hasFocus = false
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attrs)
        .setOnAudioFocusChangeListener({ change ->
            if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                hasFocus = false
                stop()
            }
        }, main)
        .build()

    /** Gives the sound back to other apps once the voice has been quiet for a moment (so back-to-back lines don't flicker). */
    private val releaseFocus = object : Runnable {
        override fun run() {
            if (!hasFocus) return
            val talking = player != null || queue.isNotEmpty() || pending != null || tts.isSpeaking || synchronized(callbacks) { callbacks.isNotEmpty() }
            if (talking) { main.postDelayed(this, 1000); return }
            audio.abandonAudioFocusRequest(focusRequest)
            hasFocus = false
        }
    }

    init {
        Media.init(context)
        manifest = Media.text("audio/manifest.json")?.let { raw ->
            try {
                val o = JSONObject(raw)
                o.keys().asSequence().associateWith { o.getString(it) }
            } catch (_: Exception) { emptyMap() }
        } ?: emptyMap()
        for (e in Effect.entries) {
            Media.fd("sfx", e.name.lowercase() + ".wav")?.use { fd -> sounds[e] = pool.load(fd, 1) }
        }
    }

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
        if (ready) {
            val r = tts.setLanguage(Locale.UK)
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) tts.language = Locale.ENGLISH
            tts.setSpeechRate(0.88f)
            tts.setPitch(1.08f)
            // Only used for text with no recording. A woman's British voice is preferred, to sit beside the recorded one.
            runCatching {
                val women = listOf("female", "en-gb-x-gba", "en-gb-x-gbc", "en-gb-x-gbg", "en-gb-x-fis")
                tts.voices?.filter { v ->
                    v.locale == Locale.UK && !v.isNetworkConnectionRequired && women.any { v.name.lowercase().contains(it) } &&
                        v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true
                }?.maxByOrNull { it.quality }?.let { tts.voice = it }
            }
            tts.setAudioAttributes(attrs)
            pending?.let { (t, cb) -> speakWithDevice(t, cb) }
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

    private fun file(text: String): String? {
        val key = text.trim()
        return manifest[key] ?: manifest[key.replace("'", "’")] ?: manifest[key.replace("’", "'")]
    }

    /** A word recorded on its own, said at the end of a sentence ("cat!" in "It's a cat!", "cat?" in "Is it a cat?"). */
    private fun fileWithoutStop(text: String): String? {
        val bare = text.trim().trimEnd('.', '!', '?')
        return if (bare == text.trim()) null else file(bare)
    }

    /** Recorded clips that together say [text]: the whole line, or a recorded opener plus a recorded word. */
    private fun recorded(text: String): List<String>? {
        file(text)?.let { return listOf(it) }
        var i = text.indexOf(' ')
        while (i >= 0) {
            val a = file(text.substring(0, i))
            val b = file(text.substring(i + 1)) ?: fileWithoutStop(text.substring(i + 1))
            if (a != null && b != null) return listOf(a, b)
            i = text.indexOf(' ', i + 1)
        }
        return null
    }

    fun hasRecording(text: String) = recorded(text) != null

    /** Speaks [text]; [onDone] runs on the main thread when it finishes, or at once if speech is unavailable. */
    fun speak(text: String, onDone: (() -> Unit)? = null) = speak(listOf(text), onDone)

    /**
     * Says one speech sound on its own, as the pure sound said once ("k", not "kay"), from its recording. Until a sound
     * has been recorded the device voice says [fallback].
     */
    fun speakSound(soundId: String, fallback: String, onDone: (() -> Unit)? = null) =
        speak(if (hasRecording("sound:$soundId")) "sound:$soundId" else fallback, onDone)

    /**
     * Asks other apps to go quiet while the voice talks. False only during a phone call or video call, when the app should
     * not talk over it. If the phone refuses for any other reason the voice still plays.
     */
    private fun takeFocus(): Boolean {
        main.removeCallbacks(releaseFocus)
        if (hasFocus) return true
        hasFocus = audio.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return hasFocus || (audio.mode != AudioManager.MODE_IN_CALL && audio.mode != AudioManager.MODE_IN_COMMUNICATION)
    }

    private fun releaseFocusSoon() {
        main.removeCallbacks(releaseFocus)
        main.postDelayed(releaseFocus, 1200)
    }

    /** Speaks several lines one after another. A new call interrupts the previous one. */
    fun speak(lines: List<String>, onDone: (() -> Unit)? = null) {
        stop()
        if (voiceVolume <= 0f) { onDone?.let { main.post(it) }; return }
        if (!takeFocus()) { onDone?.let { main.post(it) }; return }
        val finished: () -> Unit = { releaseFocusSoon(); onDone?.invoke() }
        val clips = ArrayList<String>()
        for (l in lines) {
            val r = recorded(l)
            if (r == null) { clips.clear(); break }
            clips += r
        }
        if (clips.isNotEmpty()) {
            queue = clips
            clipDone = finished
            token++
            playNext(token)
        } else {
            speakWithDevice(lines.joinToString(" "), finished)
        }
    }

    private fun playNext(t: Int) {
        if (t != token) return
        player?.release()
        player = null
        if (queue.isEmpty()) {
            val cb = clipDone
            clipDone = null
            cb?.invoke()
            return
        }
        val name = queue.first()
        queue = queue.drop(1)
        val fd = Media.fd("audio", name)
        if (fd == null) { playNext(t); return }
        try {
            val p = MediaPlayer()
            p.setAudioAttributes(attrs)
            fd.use { p.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            p.setVolume(voiceVolume, voiceVolume)
            p.setOnCompletionListener { main.post { playNext(t) } }
            p.setOnErrorListener { _, _, _ -> main.post { playNext(t) }; true }
            p.prepare()
            p.start()
            player = p
        } catch (_: Exception) {
            main.post { playNext(t) }
        }
    }

    private fun speakWithDevice(text: String, onDone: (() -> Unit)?) {
        if (!ready) {
            pending = text to onDone
            // If the engine never starts, don't hold the child up (ENG-07 timer still applies).
            main.postDelayed({ if (!ready) { pending = null; onDone?.invoke() } }, 2500)
            return
        }
        val id = UUID.randomUUID().toString()
        if (onDone != null) synchronized(callbacks) { callbacks[id] = onDone }
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, voiceVolume) }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, id)
    }

    fun stop() {
        token++
        queue = emptyList()
        player?.release()
        player = null
        val clipCb = clipDone
        clipDone = null
        clipCb?.let { main.post(it) }
        tts.stop()
        val cbs = synchronized(callbacks) { callbacks.values.toList().also { callbacks.clear() } }
        cbs.forEach { main.post(it) }
    }

    fun effect(kind: Effect) {
        val vol = effectsVolume.coerceIn(0f, 1f)
        if (vol <= 0f) return
        sounds[kind]?.let { pool.play(it, vol, vol, 1, 0, 1f) }
    }

    fun shutdown() {
        stop()
        main.removeCallbacks(releaseFocus)
        if (hasFocus) { audio.abandonAudioFocusRequest(focusRequest); hasFocus = false }
        tts.shutdown()
        pool.release()
    }
}

enum class Effect { TAP, POP, CHEER, STEP, FLIP, DING, COIN, MUNCH, WHOOSH, SLIDE, CLIMB, SPARKLE, MATCH, STICKER, RATTLE }
