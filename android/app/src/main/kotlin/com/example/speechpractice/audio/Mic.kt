package com.example.speechpractice.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.speechpractice.core.VoiceGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * The microphone, used for two optional things a grown-up can switch on for a child: noticing that the child has said
 * something (voice trigger), and letting the child record themselves and listen back. The app never judges or keeps the
 * speech: sound is held in memory only while a word is on screen and is dropped straight afterwards. Nothing is written to disk.
 */
class Mic(private val context: Context) {
    enum class State { IDLE, LISTENING, RECORDING, PLAYING }

    var state by mutableStateOf(State.IDLE); private set
    /** True while the sound coming in is above the room's background level (drives the little microphone on screen). */
    var loud by mutableStateOf(false); private set
    /** True while there is a recording of this word to listen back to. */
    var hasTake by mutableStateOf(false); private set

    private val scope = CoroutineScope(Dispatchers.Main)
    private var job: Job? = null
    private var take: ShortArray? = null
    private var takeCount = 0
    @Volatile private var stopAsked = false

    companion object {
        private const val RATE = 16_000
        private const val MAX_SECONDS = 30
        fun allowed(context: Context) = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    /** Voice trigger: calls [onHeard] once someone has spoken and then paused. Keeps listening until then or until cancelled. */
    fun listen(onHeard: () -> Unit) = start(State.LISTENING, onHeard)

    /** Press to start: records the child until [stopRecording] (or half a minute, whichever comes first), then calls [onStopped]. */
    fun startRecording(onStopped: () -> Unit): Boolean {
        take = null; takeCount = 0; hasTake = false
        return start(State.RECORDING, onStopped)
    }

    /** Press to stop. The recording is kept to listen back to until the word is finished. */
    fun stopRecording() { if (state == State.RECORDING) stopAsked = true }

    /** Plays the child's recording. It can be played as many times as they like. */
    fun playTake(then: () -> Unit = {}) {
        stop()
        val data = take
        if (!hasTake || data == null) { then(); return }
        state = State.PLAYING
        job = scope.launch {
            play(data, takeCount)
            state = State.IDLE
            job = null
            then()
        }
    }

    @SuppressLint("MissingPermission")
    private fun start(mode: State, done: () -> Unit): Boolean {
        stop()
        if (!allowed(context)) return false
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return false
        val rec = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, RATE / 2))
        } catch (e: Exception) {
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return false }
        state = mode
        stopAsked = false
        job = scope.launch {
            val kept = if (mode == State.RECORDING) ShortArray(RATE * MAX_SECONDS) else null
            var keptCount = 0
            val heard = withContext(Dispatchers.IO) {
                val gate = VoiceGate()
                val buf = ShortArray(RATE / 20) // 50 ms at a time
                var result = false
                try {
                    rec.startRecording()
                    while (isActive) {
                        val n = rec.read(buf, 0, buf.size)
                        if (n <= 0) break
                        var sum = 0.0
                        for (i in 0 until n) sum += buf[i].toDouble() * buf[i]
                        val rms = sqrt(sum / n) / 32768.0
                        val db = if (rms > 0.0) (20 * log10(rms)).toFloat() else -90f
                        if (kept != null && keptCount + n <= kept.size) { System.arraycopy(buf, 0, kept, keptCount, n); keptCount += n }
                        val finished = gate.feed(db, 50)
                        if (gate.loud != loud) loud = gate.loud
                        if (mode == State.LISTENING && finished) { result = true; break }
                        // Recording carries on until the button is pressed again, or the time runs out.
                        if (mode == State.RECORDING && (stopAsked || (kept != null && keptCount + buf.size > kept.size))) { result = true; break }
                    }
                } finally {
                    runCatching { rec.stop() }
                    rec.release()
                }
                result
            }
            loud = false
            if (mode == State.RECORDING && kept != null && keptCount > RATE / 5) {
                take = kept; takeCount = keptCount; hasTake = true
            }
            state = State.IDLE
            job = null
            if (heard) done()
        }
        return true
    }

    private suspend fun play(data: ShortArray, count: Int) {
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(count * 2).build()
        try {
            track.write(data, 0, count)
            track.play()
            delay(count * 1000L / RATE + 150)
        } finally {
            runCatching { track.stop() }
            track.release()
        }
    }

    /** Stops listening, recording or playing. A finished recording is kept. */
    fun stop() {
        job?.cancel()
        job = null
        if (state != State.IDLE) state = State.IDLE
        if (loud) loud = false
    }

    /** Stops everything and drops whatever was recorded. */
    fun cancel() {
        stop()
        take = null; takeCount = 0
        if (hasTake) hasTake = false
    }
}
