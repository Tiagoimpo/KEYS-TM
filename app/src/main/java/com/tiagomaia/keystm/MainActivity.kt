package com.tiagomaia.keystm

import android.app.Activity
import android.app.AlertDialog
import android.content.pm.ActivityInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private val audioEngine = AudioEngine()
    private lateinit var midiController: MidiController
    private lateinit var updater: AppUpdater
    private lateinit var status: TextView
    private lateinit var content: LinearLayout
    private lateinit var updateButton: Button
    private var latestUpdate: AppUpdater.UpdateInfo? = null
    private var selectedPart = 0
    private val partVolumes = IntArray(5) { 80 }
    private var masterVolume = 85

    private val bg = Color.rgb(7, 12, 19)
    private val panel = Color.rgb(17, 27, 39)
    private val accent = Color.rgb(35, 160, 240)
    private val partNames = listOf("PIANO", "HOME ORGAN", "STRINGS", "BRASS", "SYNTH")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        updater = AppUpdater(this)
        midiController = MidiController(this, { event ->
            when (event.type) {
                MidiController.MidiEvent.Type.NOTE_ON -> {
                    val hz = 440.0 * Math.pow(2.0, (event.data1 - 69) / 12.0)
                    audioEngine.playNote(selectedPart, hz)
                }
                MidiController.MidiEvent.Type.NOTE_OFF -> audioEngine.stopNote(selectedPart)
                MidiController.MidiEvent.Type.CONTROL_CHANGE -> {
                    if (event.data1 == 7) {
                        partVolumes[selectedPart] = (event.data2 * 100 / 127)
                        audioEngine.setPartVolume(selectedPart, event.data2 / 127f)
                    }
                    if (event.data1 == 123) audioEngine.stopAll()
                }
                else -> Unit
            }
        }, { message -> runOnUiThread { status.text = message } })

        window.statusBarColor = bg
        window.navigationBarColor = bg
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 8, 14, 8)
            setBackgroundColor(bg)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(label("KEYS TM", 24f, Color.WHITE, true), LinearLayout.LayoutParams(0, 44, 1f))
        status = label("Pronto para tocar", 11f, Color.LTGRAY)
        header.addView(status)
        root.addView(header)

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 3, 0, 7)
        }
        nav.addView(navButton("TECLADO") { showKeyboard() }, weighted())
        nav.addView(navButton("MIXER / FADER") { showMixer() }, weighted())
        nav.addView(navButton("CONFIGURAÇÕES") { showSettings() }, weighted())
        root.addView(nav)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackground(panel, 14)
            setPadding(12, 10, 12, 10)
        }
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        showMixer()
    }

    private fun weighted() = LinearLayout.LayoutParams(0, 42, 1f).apply {
        setMargins(3, 0, 3, 0)
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1
        }

    private fun navButton(text: String, action: () -> Unit) = Button(this).apply {
        this.text = text
        textSize = 10f
        isAllCaps = false
        setTextColor(Color.WHITE)
        setOnClickListener { action() }
    }

    private fun LinearLayout.setBackground(color: Int, radius: Int) {
        background = GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
            setStroke(1, Color.rgb(43, 63, 82))
        }
    }

    private fun clearContent(title: String) {
        content.removeAllViews()
        content.addView(label(title, 17f, Color.WHITE, true).apply {
            setPadding(3, 0, 3, 7)
        })
    }

    private fun showKeyboard() {
        clearContent("TECLADO")
        content.addView(label(
            "Parte selecionada: PART ${(selectedPart + 1).toString().padStart(2, '0')}  •  Toque e segure uma tecla para tocar",
            12f, Color.LTGRAY
        ))
        val partRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in 0 until 5) {
            partRow.addView(Button(this).apply {
                text = "PART ${(i + 1).toString().padStart(2, '0')}"
                textSize = 10f
                isAllCaps = false
                setOnClickListener {
                    selectedPart = i
                    showKeyboard()
                }
            }, LinearLayout.LayoutParams(0, 40, 1f).apply { setMargins(3, 5, 3, 5) })
        }
        content.addView(partRow)
        val keys = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val notes = listOf("DÓ", "RÉ", "MI", "FÁ", "SOL", "LÁ", "SI", "DÓ", "RÉ", "MI", "FÁ", "SOL")
        val frequencies = doubleArrayOf(261.63,293.66,329.63,349.23,392.00,440.00,493.88,523.25,587.33,659.25,698.46,783.99)
        notes.forEachIndexed { index, note ->
            val key = Button(this).apply {
                text = note
                textSize = 10f
                setTextColor(Color.BLACK)
                setBackgroundColor(if (index % 7 == 0) Color.rgb(218, 229, 240) else Color.WHITE)
                setOnTouchListener { _, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> audioEngine.playNote(selectedPart, frequencies[index])
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> audioEngine.stopNote(selectedPart)
                    }
                    true
                }
            }
            keys.addView(key, LinearLayout.LayoutParams(0, 150, 1f).apply { setMargins(2, 12, 2, 0) })
        }
        content.addView(keys)
    }

    private fun showMixer() {
        clearContent("PART CHANNELS  •  5 CANAIS PADRONIZADOS")
        val masterPanel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(10, 2, 10, 2)
            setBackground(Color.rgb(10, 19, 29), 10)
        }
        masterPanel.addView(label("MASTER", 13f, Color.rgb(100, 210, 255), true),
            LinearLayout.LayoutParams(82, 42))
        val masterValue = label("$masterVolume%", 12f, Color.WHITE, true)
        masterPanel.addView(SeekBar(this).apply {
            max = 100
            progress = masterVolume
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.rgb(125, 215, 255))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    masterVolume = progress
                    audioEngine.setMasterVolume(progress / 100f)
                    masterValue.text = "$progress%"
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }, LinearLayout.LayoutParams(0, 42, 1f))
        masterPanel.addView(masterValue, LinearLayout.LayoutParams(48, 42))
        content.addView(masterPanel)

        val channels = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 0)
        }
        for (i in 0 until 5) {
            val channel = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(5, 5, 5, 5)
                setBackground(Color.rgb(11, 20, 30), 10)
            }
            channel.addView(label("PART ${(i + 1).toString().padStart(2, '0')}", 10f,
                Color.rgb(105, 195, 245), true).apply { gravity = Gravity.CENTER })
            channel.addView(label(partNames[i], 11f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                textAlignment = View.TEXT_ALIGNMENT_CENTER
            }, LinearLayout.LayoutParams(-1, 30))

            val value = label("${partVolumes[i]}%", 12f, Color.rgb(100, 205, 255), true).apply {
                gravity = Gravity.CENTER
            }
            channel.addView(value, LinearLayout.LayoutParams(-1, 24))

            val fader = VerticalSeekBar(this).apply {
                max = 100
                progress = partVolumes[i]
                progressTintList = android.content.res.ColorStateList.valueOf(accent)
                thumbTintList = android.content.res.ColorStateList.valueOf(Color.rgb(130, 220, 255))
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        partVolumes[i] = progress
                        audioEngine.setPartVolume(i, progress / 100f)
                        value.text = "$progress%"
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                })
            }
            channel.addView(fader, LinearLayout.LayoutParams(54, 0, 1f).apply {
                topMargin = 5
                bottomMargin = 5
            })
            channel.addView(Button(this).apply {
                text = if (selectedPart == i) "SELECIONADA" else "SELECIONAR"
                textSize = 9f
                isAllCaps = false
                setPadding(2, 0, 2, 0)
                setOnClickListener {
                    selectedPart = i
                    showMixer()
                }
            }, LinearLayout.LayoutParams(-1, 34))
            channels.addView(channel, LinearLayout.LayoutParams(0, -1, 1f).apply {
                setMargins(4, 0, 4, 0)
            })
        }
        content.addView(channels, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun showSettings() {
        clearContent("CONFIGURAÇÕES")
        content.addView(label("Atualização do aplicativo", 15f, Color.WHITE, true))
        content.addView(label("Verifique se existe uma nova versão do KEYS TM.", 13f, Color.LTGRAY).apply {
            setPadding(0, 8, 0, 12)
        })
        updateButton = Button(this).apply {
            text = "PROCURAR ATUALIZAÇÃO"
            setOnClickListener { checkForUpdates(true) }
        }
        content.addView(updateButton)
        content.addView(Button(this).apply {
            text = "TESTAR SOM • 440 HZ"
            setOnClickListener {
                status.text = "Executando teste de áudio..."
                audioEngine.playTestTone { message -> runOnUiThread { status.text = message } }
            }
        })
        content.addView(Button(this).apply {
            text = "CONECTAR CONTROLADOR MIDI USB"
            setOnClickListener { showMidiDevices() }
        })
        content.addView(Button(this).apply {
            text = "DESCONECTAR MIDI"
            setOnClickListener { midiController.disconnect() }
        })
        content.addView(Button(this).apply {
            text = "PARAR ÁUDIO"
            setOnClickListener { audioEngine.stopAll(); status.text = "Áudio parado." }
        })
    }

    override fun onStart() {
        super.onStart()
        checkForUpdates(false)
    }

    override fun onResume() {
        super.onResume()
        if (::updater.isInitialized) updater.resumePendingDownload { message -> status.text = message }
    }

    private fun checkForUpdates(manual: Boolean) {
        if (manual) status.text = "Procurando atualização..."
        updater.check { update, error ->
            if (error != null) {
                if (manual) status.text = "Não foi possível verificar: $error"
                return@check
            }
            latestUpdate = update
            if (update != null) {
                status.text = "Nova versão disponível: ${update.versionName}"
                if (::updateButton.isInitialized) {
                    updateButton.visibility = View.VISIBLE
                    updateButton.text = "BAIXAR ATUALIZAÇÃO ${update.versionName}"
                    updateButton.setOnClickListener {
                        updater.downloadAndInstall(update.apkUrl) { message -> status.text = message }
                    }
                }
            } else {
                status.text = "KEYS TM atualizado."
                if (::updateButton.isInitialized) updateButton.visibility = View.GONE
            }
        }
    }

    private fun showMidiDevices() {
        val devices = midiController.availableDevices()
        if (devices.isEmpty()) {
            status.text = "Nenhum dispositivo MIDI encontrado. Conecte o controlador por USB-OTG."
            return
        }
        val names = devices.map { midiController.deviceName(it) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Controladores MIDI disponíveis")
            .setItems(names) { _, which -> midiController.connect(devices[which]) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    override fun onDestroy() {
        midiController.close()
        audioEngine.release()
        super.onDestroy()
    }
}

private class VerticalSeekBar(context: android.content.Context) : SeekBar(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(heightMeasureSpec, widthMeasureSpec)
        setMeasuredDimension(measuredHeight, measuredWidth)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(h, w, oldh, oldw)
    }

    override fun onDraw(canvas: Canvas) {
        val save = canvas.save()
        canvas.rotate(-90f)
        canvas.translate(-height.toFloat(), 0f)
        super.onDraw(canvas)
        canvas.restoreToCount(save)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                val value = (max * (1f - (event.y / height.coerceAtLeast(1)))).roundToInt()
                progress = value.coerceIn(0, max)
                if (event.action == MotionEvent.ACTION_UP) performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> return true
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
