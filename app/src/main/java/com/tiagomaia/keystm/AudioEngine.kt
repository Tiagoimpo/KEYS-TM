package com.tiagomaia.keystm

/**
 * Kotlin control surface for the native Oboe synthesizer.
 * Audio rendering runs on Oboe's real-time callback; no Kotlin work is done per sample.
 */
class AudioEngine {
    private var handle: Long = 0L
    @Volatile private var testToneMode = false
    @Volatile private var testCallback: ((String) -> Unit)? = null

    init {
        handle = nativeCreate()
        if (handle == 0L || !nativeStart(handle)) {
            if (handle != 0L) nativeDestroy(handle)
            handle = 0L
            throw IllegalStateException("Não foi possível iniciar o motor nativo Oboe.")
        }
    }

    fun setPartVolume(part: Int, value: Float) {
        if (part in 0..7 && handle != 0L) nativeSetPartVolume(handle, part, value.coerceIn(0f, 1f))
    }

    fun setPartPan(part: Int, value: Float) {
        if (part in 0..7 && handle != 0L) nativeSetPartPan(handle, part, value.coerceIn(-1f, 1f))
    }

    fun setMasterVolume(value: Float) {
        if (handle != 0L) nativeSetMasterVolume(handle, value.coerceIn(0f, 1f))
    }

    fun playNote(part: Int, frequency: Double) = playNote(part, 0, frequency)

    fun playNote(part: Int, noteId: Int, frequency: Double) {
        if (part in 0..7 && noteId in 0..127 && handle != 0L) {
            nativeNoteOn(handle, part, noteId, frequency.coerceIn(20.0, 4_000.0).toFloat())
        }
    }

    fun stopNote(part: Int) {
        if (part in 0..7 && handle != 0L) nativeStopPart(handle, part)
    }

    fun stopNote(part: Int, noteId: Int) {
        if (part in 0..7 && noteId in 0..127 && handle != 0L) nativeNoteOff(handle, part, noteId)
    }

    fun stopAll() {
        if (handle != 0L) nativeStopAll(handle)
        stopTestTone()
    }

    fun playTestTone(onStatus: (String) -> Unit) {
        stopAll()
        playNote(0, 127, 440.0)
        testToneMode = true
        testCallback = onStatus
        onStatus("Teste de 440 Hz iniciado. Toque PARAR para interromper.")
    }

    private fun stopTestTone() {
        if (testToneMode) testCallback?.invoke("Teste de áudio interrompido.")
        testToneMode = false
        testCallback = null
    }

    fun stop() = stopAll()

    @Synchronized
    fun release() {
        stopAll()
        val current = handle
        handle = 0L
        if (current != 0L) nativeDestroy(current)
    }

    private external fun nativeCreate(): Long
    private external fun nativeStart(handle: Long): Boolean
    private external fun nativeDestroy(handle: Long)
    private external fun nativeSetPartVolume(handle: Long, part: Int, value: Float)
    private external fun nativeSetPartPan(handle: Long, part: Int, value: Float)
    private external fun nativeSetMasterVolume(handle: Long, value: Float)
    private external fun nativeNoteOn(handle: Long, part: Int, noteId: Int, frequency: Float)
    private external fun nativeNoteOff(handle: Long, part: Int, noteId: Int)
    private external fun nativeStopPart(handle: Long, part: Int)
    private external fun nativeStopAll(handle: Long)

    companion object {
        init {
            System.loadLibrary("keystm_audio")
        }
    }
}
