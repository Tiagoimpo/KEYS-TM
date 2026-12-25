package com.tiagomaia.keystm

/** Kotlin control surface for the native Oboe synthesizer. */
class AudioEngine {
    private var handle: Long = 0L
    @Volatile var errorMessage: String? = null
        private set
    val isReady: Boolean get() = handle != 0L
    @Volatile private var testToneMode = false
    @Volatile private var testCallback: ((String) -> Unit)? = null

    init {
        try {
            System.loadLibrary("keystm_audio")
            handle = nativeCreate()
            if (handle == 0L || !nativeStart(handle)) {
                if (handle != 0L) nativeDestroy(handle)
                handle = 0L
                errorMessage = "Não foi possível abrir a saída de áudio Oboe."
            }
        } catch (error: Throwable) {
            if (handle != 0L) {
                try { nativeDestroy(handle) } catch (_: Throwable) {}
            }
            handle = 0L
            errorMessage = error.message ?: "Falha ao carregar o motor nativo."
        }
    }

    fun setPartVolume(part: Int, value: Float) {
        if (part in 0..7 && handle != 0L) nativeSetPartVolume(handle, part, value.coerceIn(0f, 1f))
    }

    fun setPartPan(part: Int, value: Float) {
        if (part in 0..7 && handle != 0L) nativeSetPartPan(handle, part, value.coerceIn(-1f, 1f))
    }

    fun setPartWaveform(part: Int, waveform: Int) {
        if (part in 0..7 && handle != 0L) nativeSetPartWaveform(handle, part, waveform.coerceIn(0, 3))
    }

    fun setMasterVolume(value: Float) {
        if (handle != 0L) nativeSetMasterVolume(handle, value.coerceIn(0f, 1f))
    }

    fun setPartSustain(part: Int, enabled: Boolean) {
        if (part in 0..7 && handle != 0L) nativeSetPartSustain(handle, part, enabled)
    }

    fun setPartPitchBend(part: Int, normalized: Float) {
        if (part in 0..7 && handle != 0L) nativeSetPartPitchBend(handle, part, normalized.coerceIn(-1f, 1f))
    }

    fun setPartModulation(part: Int, normalized: Float) {
        if (part in 0..7 && handle != 0L) nativeSetPartModulation(handle, part, normalized.coerceIn(0f, 1f))
    }

    fun setPartPressure(part: Int, normalized: Float) {
        if (part in 0..7 && handle != 0L) nativeSetPartPressure(handle, part, normalized.coerceIn(0f, 1f))
    }

    fun setNotePressure(part: Int, noteId: Int, normalized: Float) {
        if (part in 0..7 && noteId in 0..127 && handle != 0L) {
            nativeSetNotePressure(handle, part, noteId, normalized.coerceIn(0f, 1f))
        }
    }

    fun playNote(part: Int, frequency: Double) = playNote(part, 0, frequency)

    fun playNote(part: Int, noteId: Int, frequency: Double, velocity: Float = 1f) {
        if (part in 0..7 && noteId in 0..127 && handle != 0L) {
            nativeNoteOn(handle, part, noteId, frequency.coerceIn(20.0, 4_000.0).toFloat(), velocity.coerceIn(0f, 1f))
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
        if (!isReady) {
            onStatus("Motor de áudio indisponível: ${errorMessage ?: "erro desconhecido"}")
            return
        }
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
        if (current != 0L) {
            try { nativeDestroy(current) } catch (_: Throwable) {}
        }
    }

    private external fun nativeCreate(): Long
    private external fun nativeStart(handle: Long): Boolean
    private external fun nativeDestroy(handle: Long)
    private external fun nativeSetPartVolume(handle: Long, part: Int, value: Float)
    private external fun nativeSetPartPan(handle: Long, part: Int, value: Float)
    private external fun nativeSetPartWaveform(handle: Long, part: Int, waveform: Int)
    private external fun nativeSetMasterVolume(handle: Long, value: Float)
    private external fun nativeSetPartSustain(handle: Long, part: Int, enabled: Boolean)
    private external fun nativeSetPartPitchBend(handle: Long, part: Int, value: Float)
    private external fun nativeSetPartModulation(handle: Long, part: Int, value: Float)
    private external fun nativeSetPartPressure(handle: Long, part: Int, value: Float)
    private external fun nativeSetNotePressure(handle: Long, part: Int, noteId: Int, value: Float)
    private external fun nativeNoteOn(handle: Long, part: Int, noteId: Int, frequency: Float, velocity: Float)
    private external fun nativeNoteOff(handle: Long, part: Int, noteId: Int)
    private external fun nativeStopPart(handle: Long, part: Int)
    private external fun nativeStopAll(handle: Long)
}
