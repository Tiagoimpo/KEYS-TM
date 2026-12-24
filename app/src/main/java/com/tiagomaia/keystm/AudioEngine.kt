package com.tiagomaia.keystm

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin

/**
 * First-stage Android output test.
 * Uses shared-mode AudioTrack PCM16; no Oboe or SoundFont dependency.
 */
class AudioEngine {
    @Volatile private var running = false
    @Volatile private var currentTrack: AudioTrack? = null
    private var worker: Thread? = null

    fun playTestTone(onStatus: (String) -> Unit) {
        stop()
        running = true
        worker = Thread {
            var track: AudioTrack? = null
            try {
                val sampleRate = 48_000
                val minBuffer = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBuffer <= 0) {
                    throw IllegalStateException("Android retornou buffer de áudio inválido: $minBuffer")
                }

                val bufferSize = maxOf(minBuffer, 4_096)
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                if (track.state != AudioTrack.STATE_INITIALIZED) {
                    throw IllegalStateException("AudioTrack não inicializou (state=${track.state})")
                }

                currentTrack = track
                track.play()
                onStatus("Áudio iniciado: PCM 16-bit • 48 kHz • modo compartilhado")

                val tone = ShortArray(1_024)
                var phase = 0.0
                val phaseStep = 2.0 * PI * 440.0 / sampleRate
                var framesRemaining = sampleRate * 2

                while (running && framesRemaining > 0) {
                    val count = minOf(tone.size, framesRemaining)
                    for (i in 0 until count) {
                        tone[i] = (sin(phase) * 7_000.0).toInt().toShort()
                        phase += phaseStep
                        if (phase >= 2.0 * PI) phase -= 2.0 * PI
                    }
                    val written = track.write(tone, 0, count)
                    if (written < 0) {
                        throw IllegalStateException("Falha ao escrever áudio: código $written")
                    }
                    framesRemaining -= written
                }
                if (running) onStatus("Teste concluído: tom de 440 Hz reproduzido.")
            } catch (error: Exception) {
                onStatus("Falha no teste de áudio: ${error.message ?: error.javaClass.simpleName}")
            } finally {
                running = false
                try {
                    track?.stop()
                } catch (_: Exception) {
                }
                track?.release()
                if (currentTrack === track) currentTrack = null
            }
        }.also { it.name = "KEYS-TM-Audio-Test"; it.start() }
    }

    fun stop() {
        running = false
        try {
            currentTrack?.pause()
            currentTrack?.flush()
        } catch (_: Exception) {
        }
    }

    fun release() {
        stop()
        worker = null
    }
}
