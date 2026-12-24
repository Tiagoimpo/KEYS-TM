package com.tiagomaia.keystm

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin

/**
 * Simple eight-voice PCM synthesizer foundation.
 * SoundFont/SF2 sample playback is a later engine milestone.
 */
class AudioEngine {
    @Volatile private var running = false
    @Volatile private var track: AudioTrack? = null
    private var worker: Thread? = null
    private val frequencies = DoubleArray(8)
    private val volumes = FloatArray(8) { 0.8f }
    @Volatile private var master = 0.85f
    private val phases = DoubleArray(8)

    @Synchronized fun setPartVolume(part: Int, value: Float) {
        if (part in 0..7) volumes[part] = value.coerceIn(0f, 1f)
    }

    fun setMasterVolume(value: Float) {
        master = value.coerceIn(0f, 1f)
    }

    @Synchronized fun playNote(part: Int, frequency: Double) {
        if (part !in 0..7) return
        frequencies[part] = frequency.coerceIn(20.0, 4_000.0)
        ensureMixer()
    }

    @Synchronized fun stopNote(part: Int) {
        if (part in 0..7) frequencies[part] = 0.0
    }

    @Synchronized fun stopAll() {
        for (i in frequencies.indices) frequencies[i] = 0.0
        stopTestTone()
    }

    private fun ensureMixer() {
        if (running) return
        running = true
        worker = Thread {
            var localTrack: AudioTrack? = null
            try {
                val sampleRate = 48_000
                val minBuffer = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                if (minBuffer <= 0) throw IllegalStateException("Buffer de áudio inválido: $minBuffer")
                localTrack = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(maxOf(minBuffer, 8_192))
                    .setTransferMode(AudioTrack.MODE_STREAM).build()
                if (localTrack.state != AudioTrack.STATE_INITIALIZED) throw IllegalStateException("AudioTrack não inicializou")
                track = localTrack
                localTrack.play()
                val buffer = ShortArray(512)
                while (running) {
                    for (frame in buffer.indices) {
                        var sample = 0.0
                        synchronized(this) {
                            for (part in 0..7) {
                                val hz = frequencies[part]
                                if (hz > 0.0) {
                                    sample += sin(phases[part]) * volumes[part]
                                    phases[part] += 2.0 * PI * hz / sampleRate
                                    if (phases[part] >= 2.0 * PI) phases[part] -= 2.0 * PI
                                }
                            }
                        }
                        val scaled = (sample / 8.0 * master * 24_000.0).toInt()
                        buffer[frame] = scaled.coerceIn(-32_000, 32_000).toShort()
                    }
                    val written = localTrack.write(buffer, 0, buffer.size)
                    if (written < 0) throw IllegalStateException("Falha de áudio: $written")
                }
            } catch (_: Exception) {
            } finally {
                try { localTrack?.stop() } catch (_: Exception) {}
                localTrack?.release()
                if (track === localTrack) track = null
                running = false
            }
        }.also { it.name = "KEYS-TM-Mixer"; it.start() }
    }

    fun playTestTone(onStatus: (String) -> Unit) {
        stopAll()
        playNote(0, 440.0)
        onStatus("Teste de 440 Hz iniciado. Toque PARAR para interromper.")
        testToneMode = true
        testCallback = onStatus
    }

    @Volatile private var testToneMode = false
    @Volatile private var testCallback: ((String) -> Unit)? = null

    private fun stopTestTone() {
        if (testToneMode) testCallback?.invoke("Teste de áudio interrompido.")
        testToneMode = false
        testCallback = null
    }

    fun stop() = stopAll()

    fun release() {
        stopAll()
        running = false
        try { track?.pause(); track?.flush() } catch (_: Exception) {}
        worker = null
    }
}
