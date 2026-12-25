package com.tiagomaia.keystm

import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import android.media.midi.MidiInputPort
import android.media.midi.MidiReceiver
import android.os.Handler
import android.os.Looper

/**
 * MIDI input bridge. Parses complete channel messages across callback boundaries
 * and supports MIDI Running Status without moving note events onto the UI thread.
 */
class MidiController(
    context: Context,
    private val onEvent: (MidiEvent) -> Unit,
    private val onStatus: (String) -> Unit
) {
    data class MidiEvent(
        val type: Type,
        val channel: Int,
        val data1: Int = 0,
        val data2: Int = 0
    ) {
        enum class Type { NOTE_ON, NOTE_OFF, POLY_AFTERTOUCH, CONTROL_CHANGE, PROGRAM_CHANGE, CHANNEL_PRESSURE, PITCH_BEND }
    }

    private val manager = context.getSystemService(Context.MIDI_SERVICE) as? MidiManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var device: MidiDevice? = null
    private var outputPort: android.media.midi.MidiOutputPort? = null
    private var inputPort: MidiInputPort? = null
    private var receiver: MidiReceiver? = null
    @Volatile private var selectedDeviceId: Int? = null

    // Parser state is accessed only by the MIDI receiver callback.
    private var runningStatus = 0
    private var currentStatus = 0
    private var expectedData = 0
    private var receivedData = 0
    private var firstData = 0
    private var inSysEx = false

    fun availableDevices(): List<MidiDeviceInfo> =
        manager?.devices?.filter { it.outputPortCount > 0 || it.inputPortCount > 0 }.orEmpty()

    fun deviceName(info: MidiDeviceInfo): String =
        info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "Dispositivo MIDI #${info.id}"

    fun connect(info: MidiDeviceInfo) {
        val midiManager = manager
        if (midiManager == null) {
            postStatus("Este Android não disponibiliza o serviço MIDI.")
            return
        }
        disconnect()
        resetParser()
        selectedDeviceId = info.id
        postStatus("Conectando a ${deviceName(info)}...")
        midiManager.openDevice(info, { opened ->
            if (opened == null) {
                postStatus("Não foi possível abrir o dispositivo MIDI.")
                return@openDevice
            }
            if (selectedDeviceId != info.id) {
                opened.close()
                return@openDevice
            }
            val receivePort = if (info.outputPortCount > 0) opened.openOutputPort(0) else null
            val sendPort = if (info.inputPortCount > 0) opened.openInputPort(0) else null
            if (receivePort == null && sendPort == null) {
                postStatus("O dispositivo não disponibilizou portas MIDI compatíveis.")
                opened.close()
                return@openDevice
            }
            val midiReceiver = object : MidiReceiver() {
                override fun onSend(data: ByteArray, offset: Int, count: Int, timestamp: Long) {
                    parseBytes(data, offset, count)
                }
            }
            try {
                receivePort?.connect(midiReceiver)
                device = opened
                outputPort = receivePort
                inputPort = sendPort
                receiver = midiReceiver
                val directions = listOfNotNull(
                    if (receivePort != null) "IN" else null,
                    if (sendPort != null) "OUT" else null
                ).joinToString("/")
                postStatus("MIDI $directions conectado: ${deviceName(info)}")
            } catch (error: Exception) {
                try { receivePort?.close() } catch (_: Exception) {}
                try { sendPort?.close() } catch (_: Exception) {}
                opened.close()
                postStatus("Falha ao conectar MIDI: ${error.message ?: "erro desconhecido"}")
            }
        }, mainHandler)
    }

    @Synchronized
    private fun resetParser() {
        runningStatus = 0
        currentStatus = 0
        expectedData = 0
        receivedData = 0
        firstData = 0
        inSysEx = false
    }

    @Synchronized
    private fun parseBytes(data: ByteArray, offset: Int, count: Int) {
        val end = (offset + count).coerceAtMost(data.size)
        var index = offset.coerceAtLeast(0)
        while (index < end) {
            val value = data[index].toInt() and 0xFF
            index++

            // MIDI real-time bytes may appear anywhere and do not affect parser state.
            if (value >= 0xF8) continue

            if (inSysEx) {
                if (value == 0xF7) inSysEx = false
                continue
            }

            if ((value and 0x80) != 0) {
                if (value == 0xF0) {
                    inSysEx = true
                    runningStatus = 0
                    currentStatus = 0
                    expectedData = 0
                    receivedData = 0
                    continue
                }
                if (value >= 0xF0) {
                    runningStatus = 0
                    currentStatus = 0
                    expectedData = 0
                    receivedData = 0
                    continue
                }
                runningStatus = value
                currentStatus = value
                expectedData = messageLength(value)
                receivedData = 0
                continue
            }

            if (currentStatus == 0) {
                if (runningStatus == 0) continue
                currentStatus = runningStatus
                expectedData = messageLength(currentStatus)
                receivedData = 0
            }

            if (expectedData <= 0) continue
            if (receivedData == 0) {
                firstData = value and 0x7F
                receivedData = 1
                if (expectedData == 1) {
                    dispatch(currentStatus, firstData, 0)
                    receivedData = 0
                    currentStatus = runningStatus
                    expectedData = if (currentStatus == 0) 0 else messageLength(currentStatus)
                }
            } else {
                val secondData = value and 0x7F
                receivedData++
                if (receivedData >= expectedData) {
                    dispatch(currentStatus, firstData, secondData)
                    receivedData = 0
                    // Channel voice messages use Running Status until another status byte.
                    currentStatus = runningStatus
                    expectedData = if (currentStatus == 0) 0 else messageLength(currentStatus)
                }
            }
        }
    }

    private fun messageLength(status: Int): Int =
        when (status and 0xF0) {
            0xC0, 0xD0 -> 1
            0x80, 0x90, 0xA0, 0xB0, 0xE0 -> 2
            else -> 0
        }

    private fun dispatch(status: Int, data1: Int, data2: Int) {
        val command = status and 0xF0
        val channel = status and 0x0F
        val event = when (command) {
            0x80 -> MidiEvent(MidiEvent.Type.NOTE_OFF, channel, data1, data2)
            0x90 -> MidiEvent(
                if (data2 == 0) MidiEvent.Type.NOTE_OFF else MidiEvent.Type.NOTE_ON,
                channel, data1, data2
            )
            0xA0 -> MidiEvent(MidiEvent.Type.POLY_AFTERTOUCH, channel, data1, data2)
            0xB0 -> MidiEvent(MidiEvent.Type.CONTROL_CHANGE, channel, data1, data2)
            0xD0 -> MidiEvent(MidiEvent.Type.CHANNEL_PRESSURE, channel, data1, 0)
            0xE0 -> MidiEvent(MidiEvent.Type.PITCH_BEND, channel, data1, data2)
            0xC0 -> MidiEvent(MidiEvent.Type.PROGRAM_CHANGE, channel, data1, 0)
            else -> null
        }
        if (event != null) onEvent(event)
    }

    private fun sendMessage(status: Int, data1: Int, data2: Int = 0, length: Int = 3) {
        val port = inputPort ?: return
        val bytes = if (length == 2) byteArrayOf(status.toByte(), (data1 and 0x7F).toByte())
            else byteArrayOf(status.toByte(), (data1 and 0x7F).toByte(), (data2 and 0x7F).toByte())
        try { port.send(bytes, 0, bytes.size, System.nanoTime()) } catch (error: Exception) {
            postStatus("Falha no MIDI OUT: ${error.message ?: "erro desconhecido"}")
        }
    }

    fun sendNoteOn(channel: Int, note: Int, velocity: Int) {
        if (channel in 0..15 && note in 0..127) sendMessage(0x90 or channel, note, velocity.coerceIn(0, 127))
    }

    fun sendNoteOff(channel: Int, note: Int, velocity: Int = 0) {
        if (channel in 0..15 && note in 0..127) sendMessage(0x80 or channel, note, velocity.coerceIn(0, 127))
    }

    fun sendControlChange(channel: Int, controller: Int, value: Int) {
        if (channel in 0..15 && controller in 0..127) sendMessage(0xB0 or channel, controller, value.coerceIn(0, 127))
    }

    fun sendPitchBend(channel: Int, value14Bit: Int) {
        if (channel in 0..15) {
            val value = value14Bit.coerceIn(0, 16383)
            sendMessage(0xE0 or channel, value and 0x7F, (value shr 7) and 0x7F)
        }
    }

    fun sendProgramChange(channel: Int, program: Int) {
        if (channel in 0..15) sendMessage(0xC0 or channel, program, length = 2)
    }

    private fun postStatus(message: String) {
        mainHandler.post { onStatus(message) }
    }

    fun disconnect() {
        selectedDeviceId = null
        try { receiver?.let { outputPort?.disconnect(it) } } catch (_: Exception) {}
        try { outputPort?.close() } catch (_: Exception) {}
        try { inputPort?.close() } catch (_: Exception) {}
        try { device?.close() } catch (_: Exception) {}
        receiver = null
        outputPort = null
        inputPort = null
        device = null
        resetParser()
        postStatus("MIDI desconectado.")
    }

    fun close() = disconnect()
}
