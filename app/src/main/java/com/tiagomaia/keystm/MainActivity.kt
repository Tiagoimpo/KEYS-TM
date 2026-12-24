package com.tiagomaia.keystm

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

class MainActivity : Activity() {
    private val audioEngine = AudioEngine()
    private lateinit var midiController: MidiController
    private lateinit var updater: AppUpdater
    private lateinit var status: TextView
    private lateinit var content: LinearLayout
    private lateinit var updateButton: Button
    private var latestUpdate: AppUpdater.UpdateInfo? = null
    private var selectedPart = 0
    private val partVolumes = IntArray(8) { 80 }
    private var masterVolume = 85

    private val bg = Color.rgb(8, 12, 19)
    private val panel = Color.rgb(22, 29, 40)
    private val accent = Color.rgb(40, 164, 235)
    private val muted = Color.rgb(145, 160, 178)
    private val raised = Color.rgb(31, 41, 55)
    private val edge = Color.rgb(53, 68, 86)

    private fun surface(color: Int, radius: Int = 12, stroke: Int = edge) = GradientDrawable().apply { setColor(color); cornerRadius = radius.toFloat(); setStroke(1, stroke) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updater = AppUpdater(this)
        midiController = MidiController(this, { event ->
            when (event.type) {
                MidiController.MidiEvent.Type.NOTE_ON -> {
                    val hz = 440.0 * Math.pow(2.0, (event.data1 - 69) / 12.0)
                    audioEngine.playNote(selectedPart, hz)
                }
                MidiController.MidiEvent.Type.NOTE_OFF -> audioEngine.stopNote(selectedPart)
                MidiController.MidiEvent.Type.CONTROL_CHANGE -> {
                    if (event.data1 == 7) audioEngine.setPartVolume(selectedPart, event.data2 / 127f)
                    if (event.data1 == 123) audioEngine.stopAll()
                }
                else -> Unit
            }
        }, { message -> runOnUiThread { status.text = message } })
        window.statusBarColor = bg
        window.navigationBarColor = bg

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 10, 16, 10)
            setBackgroundColor(bg)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(label("KEYS TM", 25f, Color.WHITE, true))
        brand.addView(label("PROFESSIONAL PERFORMANCE WORKSTATION", 9f, accent, true))
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        status = label("INICIALIZANDO ÁUDIO", 10f, muted, true)
        header.addView(status)
        root.addView(header)

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 10, 0, 10)
        }
        nav.addView(navButton("TECLADO") { showKeyboard() }, weighted())
        nav.addView(navButton("MIXER / FADER") { showMixer() }, weighted())
        nav.addView(navButton("CONFIGURAÇÕES") { showSettings() }, weighted())
        root.addView(nav)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = surface(panel, 16)
            setPadding(14, 12, 14, 12)
        }
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        showKeyboard()
    }


    // Decorative hardware-style graphic panel; the real volume controls remain the SeekBars below.
    private inner class StudioGraphic(private val mixerMode: Boolean) : View(this@MainActivity) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val cyan = Color.rgb(45, 190, 255)
        private val green = Color.rgb(80, 220, 150)
        private val amber = Color.rgb(255, 184, 75)
        private fun color(c: Int) { p.color = c; p.style = Paint.Style.FILL; p.strokeWidth = 1f }
        private fun box(c: Canvas, x: Float, y: Float, w: Float, h: Float, fill: Int, radius: Float = 8f, stroke: Int? = null) {
            color(fill); c.drawRoundRect(RectF(x, y, x+w, y+h), radius, radius, p)
            if (stroke != null) { p.style = Paint.Style.STROKE; p.strokeWidth = 1.4f; p.color = stroke; c.drawRoundRect(RectF(x, y, x+w, y+h), radius, radius, p); p.style = Paint.Style.FILL }
        }
        private fun txt(c: Canvas, s: String, x: Float, y: Float, size: Float, col: Int = muted, bold: Boolean = false) {
            color(col); p.textSize = size; p.typeface = if (bold) android.graphics.Typeface.create("sans-serif",  android.graphics.Typeface.BOLD) else android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL); c.drawText(s, x, y, p)
        }
        private fun knob(c: Canvas, cx: Float, cy: Float, r: Float, value: Float, caption: String) {
            color(Color.rgb(8, 13, 20)); c.drawCircle(cx, cy+2, r+3, p)
            color(Color.rgb(65, 78, 94)); c.drawCircle(cx, cy, r, p)
            color(Color.rgb(24, 34, 47)); c.drawCircle(cx, cy, r-4, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2.2f; p.color = Color.rgb(93, 111, 132); c.drawCircle(cx, cy, r-7, p); p.style = Paint.Style.FILL
            val a = Math.toRadians((-135.0 + 270.0 * value).toDouble())
            color(cyan); c.drawLine(cx, cy, cx + kotlin.math.cos(a).toFloat()*(r-8), cy + kotlin.math.sin(a).toFloat()*(r-8), p)
            color(Color.WHITE); c.drawCircle(cx, cy, 2.5f, p)
            txt(c, caption, cx-r-5, cy+r+14, 9f, Color.rgb(185, 200, 216), true)
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val save = canvas.save()
            canvas.scale(width / 800f, height / 180f)
            box(canvas, 0f, 0f, 800f, 180f, Color.rgb(10, 16, 24), 12f, Color.rgb(58, 78, 99))
            // top metal rail and screws
            box(canvas, 8f, 8f, 784f, 20f, Color.rgb(29, 41, 55), 5f)
            txt(canvas, if (mixerMode) "TM  DIGITAL MIXING CONSOLE     /     CHANNEL STRIP" else "KEYS TM  PERFORMANCE DISPLAY     /     SOUND ENGINE", 20f, 22f, 10f, cyan, true)
            for (x in listOf(14f, 778f)) { color(Color.rgb(115, 130, 148)); canvas.drawCircle(x, 18f, 2.4f, p) }
            if (mixerMode) {
                // Eight channel strips with LED meters, fader rails and rotary sends.
                for (i in 0..7) {
                    val x = 12f + i * 97f
                    box(canvas, x, 36f, 89f, 133f, Color.rgb(24, 33, 45), 6f, if (i == selectedPart) cyan else Color.rgb(56, 69, 84))
                    txt(canvas, "PART %02d".format(i+1), x+8, 51f, 9f, if (i == selectedPart) Color.WHITE else muted, true)
                    // LED level meter
                    for (j in 0..7) {
                        val ledColor = if (j > 5) amber else green
                        box(canvas, x+8, 60f+j*8f, 7f, 5f, if (j < (partVolumes[i]*8/100)) ledColor else Color.rgb(43, 54, 65), 2f)
                    }
                    // fader slot and silver cap
                    box(canvas, x+25, 60f, 5f, 82f, Color.rgb(5, 9, 14), 3f)
                    color(Color.rgb(105, 125, 145)); canvas.drawRoundRect(RectF(x+17, 94f, x+39, 107f), 3f, 3f, p)
                    color(Color.rgb(210, 222, 233)); canvas.drawRoundRect(RectF(x+19, 96f, x+37, 105f), 2f, 2f, p)
                    knob(canvas, x+65, 83f, 13f, partVolumes[i]/100f, "PAN")
                    txt(canvas, "MUTE", x+47, 151f, 7f, muted, true)
                    color(Color.rgb(42, 57, 72)); canvas.drawCircle(x+74, 148f, 4f, p)
                    color(if (i == selectedPart) cyan else Color.rgb(66, 83, 100)); canvas.drawCircle(x+74, 148f, 2f, p)
                }
            } else {
                // Main LCD, waveform, stereo meters and hardware knobs.
                box(canvas, 15f, 39f, 390f, 128f, Color.rgb(4, 18, 27), 8f, Color.rgb(38, 111, 145))
                txt(canvas, "PART %02d  /  ACTIVE LAYER".format(selectedPart+1), 29f, 59f, 10f, cyan, true)
                txt(canvas, "ANALOG SYNTH  •  PERFORMANCE MODE", 29f, 76f, 8f, muted, true)
                val path = Path()
                for (i in 0..180) {
                    val x = 29f + i*1.95f
                    val y = 117f + kotlin.math.sin(i*0.17).toFloat()*17f*kotlin.math.sin(i*0.025).toFloat()
                    if (i == 0) path.moveTo(x,y) else path.lineTo(x,y)
                }
                p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = cyan; canvas.drawPath(path,p); p.style = Paint.Style.FILL
                txt(canvas, "WAVEFORM / OSCILLATOR", 29f, 153f, 8f, muted, true)
                txt(canvas, "STEREO", 430f, 51f, 8f, muted, true)
                for (ch in 0..1) {
                    for (j in 0..9) box(canvas, 430f+ch*23f, 61f+j*9f, 14f, 6f, if (j < 7) green else if (j < 9) amber else Color.rgb(45,55,65), 2f)
                }
                knob(canvas, 535f, 100f, 25f, 0.62f, "CUTOFF")
                knob(canvas, 615f, 100f, 25f, 0.38f, "RESONANCE")
                knob(canvas, 695f, 100f, 25f, 0.74f, "ATTACK")
                knob(canvas, 760f, 100f, 18f, 0.52f, "LEVEL")
            }
            canvas.restoreToCount(save)
        }
    }

    private fun graphicPanel(mixerMode: Boolean, heightDp: Int): View =
        StudioGraphic(mixerMode).apply {
            layoutParams = LinearLayout.LayoutParams(-1, heightDp)
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        }

    private fun weighted() = LinearLayout.LayoutParams(0, 48, 1f).apply {
        setMargins(3, 0, 3, 0)
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun navButton(text: String, action: () -> Unit) = Button(this).apply {
        this.text = text
        textSize = 10f
        isAllCaps = false
        setTextColor(Color.WHITE)
        background = surface(raised, 10)
        setOnClickListener { action() }
    }

    private fun clearContent(title: String) {
        content.removeAllViews()
        val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(3, 2, 3, 12) }
        titleRow.addView(label(title, 17f, Color.WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
        titleRow.addView(label("●  LIVE", 9f, accent, true))
        content.addView(titleRow)
    }

    private fun showKeyboard() {
        clearContent("TECLADO • 8 PARTS")
        val info = label("Parte selecionada: PART ${(selectedPart + 1).toString().padStart(2, '0')}  •  Toque e segure uma tecla para tocar", 12f, Color.LTGRAY)
        content.addView(info)
        content.addView(graphicPanel(false, 180))
        val partRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in 0 until 8) {
            partRow.addView(Button(this).apply {
                text = "PART ${(i + 1).toString().padStart(2, '0')}"
                textSize = 9f
                setOnClickListener {
                    selectedPart = i
                    showKeyboard()
                }
            }, LinearLayout.LayoutParams(0, 44, 1f))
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
                setTextColor(Color.rgb(25, 32, 42))
                background = surface(if (index % 7 == 0) Color.rgb(218, 228, 239) else Color.WHITE, 5, Color.rgb(165, 180, 196))
                setOnTouchListener { _, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> audioEngine.playNote(selectedPart, frequencies[index])
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> audioEngine.stopNote(selectedPart)
                    }
                    true
                }
            }
            keys.addView(key, LinearLayout.LayoutParams(0, 190, 1f).apply { setMargins(2, 18, 2, 0) })
        }
        content.addView(keys)
        content.addView(label("Saída de áudio Android • motor básico de síntese em desenvolvimento", 12f, Color.LTGRAY).apply {
            setPadding(4, 18, 4, 0)
        })
    }

    private fun showMixer() {
        clearContent("MIXER • FADER")
        content.addView(graphicPanel(true, 180))
        val scroll = ScrollView(this)
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (i in 0 until 8) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(4, 3, 4, 3)
            }
            row.addView(label("PART ${(i + 1).toString().padStart(2, '0')}", 13f, Color.WHITE, true),
                LinearLayout.LayoutParams(90, 48))
            val value = label("${partVolumes[i]}%", 12f, Color.LTGRAY)
            val seek = SeekBar(this).apply {
                max = 100
                progress = partVolumes[i]
                progressTintList = android.content.res.ColorStateList.valueOf(accent)
                thumbTintList = android.content.res.ColorStateList.valueOf(Color.rgb(205, 225, 240))
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        partVolumes[i] = progress
                        audioEngine.setPartVolume(i, progress / 100f)
                        value.text = "${progress}%"
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                })
            }
            row.addView(seek, LinearLayout.LayoutParams(0, 48, 1f))
            row.addView(value, LinearLayout.LayoutParams(48, 48))
            rows.addView(row)
        }
        val masterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 8, 4, 4)
        }
        masterRow.background = surface(Color.rgb(13, 54, 77), 10, accent)
        masterRow.addView(label("MASTER", 13f, Color.WHITE, true), LinearLayout.LayoutParams(90, 52))
        val masterValue = label("${masterVolume}%", 12f, Color.WHITE)
        masterRow.addView(SeekBar(this).apply {
            max = 100
            progress = masterVolume
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    masterVolume = progress
                    audioEngine.setMasterVolume(progress / 100f)
                    masterValue.text = "${progress}%"
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }, LinearLayout.LayoutParams(0, 52, 1f))
        masterRow.addView(masterValue, LinearLayout.LayoutParams(48, 52))
        rows.addView(masterRow)
        scroll.addView(rows)
        content.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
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
