package com.tiagomaia.keystm

import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import android.media.midi.MidiReceiver
import android.os.Handler
import android.os.Looper

/**
 * USB/Bluetooth MIDI input bridge.
 * Handles channel voice messages and forwards normalized events to the app.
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
        enum class Type { NOTE_ON, NOTE_OFF, CONTROL_CHANGE, PITCH_BEND, PROGRAM_CHANGE }
    }

    private val manager = context.getSystemService(Context.MIDI_SERVICE) as MidiManager
    private val handler = Handler(Looper.getMainLooper())
    private var device: MidiDevice? = null
    private var output: android.media.midi.MidiOutputPort? = null
    private var receiver: MidiReceiver? = null
    private var selectedId: Int? = null

    fun availableDevices(): List<MidiDeviceInfo> =
        manager.devices.filter { info -> info.outputPortCount > 0 }

    fun deviceName(info: MidiDeviceInfo): String {
        val props = info.properties
        return props.getString(MidiDeviceInfo.PROPERTY_NAME)
            ?: "Dispositivo MIDI #${info.id}"
    }

    fun connect(info: MidiDeviceInfo) {
        disconnect()
        selectedId = info.id
        onStatus("Conectando a ${deviceName(info)}...")
        manager.openDevice(info, { opened ->
            if (opened == null) {
                onStatus("Não foi possível abrir o dispositivo MIDI.")
                return@openDevice
            }
            if (selectedId != info.id) {
                opened.close()
                return@openDevice
            }
            device = opened
            val port = opened.openOutputPort(0)
            if (port == null) {
                onStatus("O dispositivo não disponibilizou uma saída MIDI para receber dados do controlador.")
                opened.close()
                device = null
                return@openDevice
            }
            output = port
            val midiReceiver = object : MidiReceiver() {
                override fun onSend(data: ByteArray, offset: Int, count: Int, timestamp: Long) {
                    parseMessages(data, offset, count)
                }
            }
            receiver = midiReceiver
            port.connect(midiReceiver)
            onStatus("MIDI conectado: ${deviceName(info)}")
        }, handler)
    }

    private fun parseMessages(data: ByteArray, offset: Int, count: Int) {
        var index = offset
        val end = offset + count
        while (index < end) {
            val status = data[index].toInt() and 0xFF
            if (status < 0x80) {
                index++
                continue
            }
            val command = status and 0xF0
            val channel = status and 0x0F
            val length = when (command) {
                0xC0, 0xD0 -> 2
                0x80, 0x90, 0xA0, 0xB0, 0xE0 -> 3
                else -> 1
            }
            if (index + length > end) break
            val d1 = if (length > 1) data[index + 1].toInt() and 0x7F else 0
            val d2 = if (length > 2) data[index + 2].toInt() and 0x7F else 0
            val event = when (command) {
                0x80 -> MidiEvent(MidiEvent.Type.NOTE_OFF, channel, d1, d2)
                0x90 -> MidiEvent(
                    if (d2 == 0) MidiEvent.Type.NOTE_OFF else MidiEvent.Type.NOTE_ON,
                    channel, d1, d2
                )
                0xB0 -> MidiEvent(MidiEvent.Type.CONTROL_CHANGE, channel, d1, d2)
                0xE0 -> MidiEvent(MidiEvent.Type.PITCH_BEND, channel, d1, d2)
                0xC0 -> MidiEvent(MidiEvent.Type.PROGRAM_CHANGE, channel, d1, 0)
                else -> null
            }
            if (event != null) handler.post { onEvent(event) }
            index += length
        }
    }

    fun disconnect() {
        selectedId = null
        try { receiver?.let { output?.disconnect(it) } } catch (_: Exception) {}
        try { output?.close() } catch (_: Exception) {}
        try { device?.close() } catch (_: Exception) {}
        receiver = null
        output = null
        device = null
        onStatus("MIDI desconectado.")
    }

    fun close() = disconnect()
}
