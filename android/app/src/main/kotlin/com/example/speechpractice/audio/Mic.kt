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
 * something (voice trigger), and letting the child hear themselves back. The app never judges or keeps the speech:
 * sound is held in memory only while a word is on screen and is dropped straight afterwards. Nothing is written to disk.
 */
class Mic(private val context: Context) {
    enum class State { IDLE, LISTENING, RECORDING, PLAYING }

    var state by mutableStateOf(State.IDLE); private set
    /** True while the sound coming in is above the room's background level (drives the little microphone on screen). */
    var loud by mutableStateOf(false); private set

    private val scope = CoroutineScope(Dispatchers.Main)
    private var job: Job? = null

    companion object {
        private const val RATE = 16_000
        fun allowed(context: Context) = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    /** Voice trigger: calls [onHeard] once someone has spoken and then paused. Keeps listening until then or until cancelled. */
    fun listen(onHeard: () -> Unit) = start(State.LISTENING, onHeard)

    /** Record and play back: records one go at the word (it stops by itself after a pause), plays it back, then calls [then]. */
    fun record(then: () -> Unit) = start(State.RECORDING, then)

    @SuppressLint("MissingPermission")
    private fun start(mode: State, done: () -> Unit): Boolean {
        cancel()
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
        job = scope.launch {
            val kept = if (mode == State.RECORDING) ShortArray(RATE * 6) else null
            var keptCount = 0
            val heard = withContext(Dispatchers.IO) {
                val gate = VoiceGate()
                val buf = ShortArray(RATE / 20) // 50 ms at a time
                var elapsed = 0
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
                        elapsed += 50
                        val finished = gate.feed(db, 50)
                        if (gate.loud != loud) loud = gate.loud
                        if (mode == State.LISTENING && finished) { result = true; break }
                        // Recording stops after the word and a pause, after 6 seconds, or after 3 seconds if nothing has been said.
                        if (mode == State.RECORDING && (finished || elapsed >= 6000 || (!gate.heard && elapsed >= 3000))) { result = gate.heard; break }
                    }
                } finally {
                    runCatching { rec.stop() }
                    rec.release()
                }
                result
            }
            loud = false
            if (mode == State.RECORDING && heard && kept != null && keptCount > 0) {
                state = State.PLAYING
                play(kept, keptCount)
            }
            state = State.IDLE
            job = null
            if (mode == State.RECORDING || heard) done()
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

    /** Stops everything and drops whatever was recorded. */
    fun cancel() {
        job?.cancel()
        job = null
        if (state != State.IDLE) state = State.IDLE
        if (loud) loud = false
    }
}
