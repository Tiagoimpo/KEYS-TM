package com.tiagomaia.keystm

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Build
import android.view.WindowInsets
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.LinearGradient
import android.graphics.Shader
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.TextView

private data class KeyboardTheme(
    val id: String, val name: String, val accent: Int, val panel: Int,
    val background: Int, val display: Int, val button: Int, val faderCap: Int
) {
    companion object {
        val all = listOf(
            KeyboardTheme("hybrid", "TM Híbrido • Nord + órgão", Color.rgb(224,55,65), Color.rgb(23,27,31), Color.rgb(10,13,17), Color.rgb(7,12,13), Color.rgb(43,47,51), Color.rgb(213,218,221)),
            KeyboardTheme("nord-stage", "Nord Stage 4", Color.rgb(211,45,53), Color.rgb(28,27,29), Color.rgb(12,12,14), Color.rgb(7,13,13), Color.rgb(38,39,41), Color.rgb(218,220,222)),
            KeyboardTheme("montage-m", "Yamaha Montage M", Color.rgb(230,48,55), Color.rgb(24,29,36), Color.rgb(9,13,19), Color.rgb(7,12,18), Color.rgb(42,48,56), Color.rgb(190,199,208)),
            KeyboardTheme("modx", "Yamaha MODX+", Color.rgb(34,164,218), Color.rgb(22,31,41), Color.rgb(8,14,22), Color.rgb(8,16,24), Color.rgb(37,49,61), Color.rgb(190,205,218)),
            KeyboardTheme("fantom", "Roland Fantom", Color.rgb(229,67,54), Color.rgb(29,29,32), Color.rgb(12,12,15), Color.rgb(9,11,15), Color.rgb(45,45,49), Color.rgb(207,210,214)),
            KeyboardTheme("electro", "Nord Electro", Color.rgb(220,47,54), Color.rgb(31,29,28), Color.rgb(14,13,12), Color.rgb(9,13,12), Color.rgb(48,44,42), Color.rgb(218,216,209)),
            KeyboardTheme("nautilus", "Korg Nautilus", Color.rgb(45,174,157), Color.rgb(24,33,35), Color.rgb(9,15,17), Color.rgb(7,16,17), Color.rgb(38,52,53), Color.rgb(196,211,208))
        )
        fun byId(id: String) = all.firstOrNull { it.id == id } ?: all.first()
    }
}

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
    private val partPans = IntArray(8) { 0 }
    private var masterVolume = 85
    private var selectedProgram = 0
    private var selectedTheme = KeyboardTheme.all.first()
    private val partWaveforms = IntArray(8) { 0 }
    private val waveformNames = listOf("SENO", "SERRA", "QUADRADA", "TRIÂNGULO")
    private var selectedFaderStyle = "montage"
    private var selectedBarStyle = "led"
    private var selectedFaderBorder = true
    private lateinit var rootContainer: LinearLayout
    private val navigationButtons = mutableListOf<Button>()
    private var bg = selectedTheme.background
    private var panel = selectedTheme.panel
    private var accent = selectedTheme.accent

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences = getSharedPreferences("tm_teclas_preferences", MODE_PRIVATE)
        selectedTheme = KeyboardTheme.byId(preferences.getString("keyboard_theme", "hybrid") ?: "hybrid")
        selectedFaderStyle = preferences.getString("fader_style", "montage") ?: "montage"
        selectedBarStyle = preferences.getString("fader_bar_style", "led") ?: "led"
        selectedFaderBorder = preferences.getBoolean("fader_border", true)
        for (part in 0 until 8) {
            partWaveforms[part] = preferences.getInt("part_waveform_$part", 0).coerceIn(0, 3)
            audioEngine.setPartWaveform(part, partWaveforms[part])
        }
        bg = selectedTheme.background
        panel = selectedTheme.panel
        accent = selectedTheme.accent
        updater = AppUpdater(this)
        midiController = MidiController(this, { event ->
            val part = event.channel
            if (part in 0..7) {
                when (event.type) {
                    MidiController.MidiEvent.Type.NOTE_ON -> {
                        val frequency = 440.0 * Math.pow(2.0, (event.data1 - 69) / 12.0)
                        audioEngine.playNote(part, event.data1, frequency, event.data2 / 127f)
                    }
                    MidiController.MidiEvent.Type.NOTE_OFF -> audioEngine.stopNote(part, event.data1)
                    MidiController.MidiEvent.Type.POLY_AFTERTOUCH ->
                        audioEngine.setNotePressure(part, event.data1, event.data2 / 127f)
                    MidiController.MidiEvent.Type.CHANNEL_PRESSURE ->
                        audioEngine.setPartPressure(part, event.data1 / 127f)
                    MidiController.MidiEvent.Type.CONTROL_CHANGE -> when (event.data1) {
                        1 -> audioEngine.setPartModulation(part, event.data2 / 127f)
                        7 -> audioEngine.setPartVolume(part, event.data2 / 127f)
                        64 -> audioEngine.setPartSustain(part, event.data2 >= 64)
                        120, 123 -> audioEngine.stopNote(part)
                        121 -> {
                            audioEngine.setPartModulation(part, 0f)
                            audioEngine.setPartPressure(part, 0f)
                            audioEngine.setPartPitchBend(part, 0f)
                            audioEngine.setPartSustain(part, false)
                        }
                    }
                    MidiController.MidiEvent.Type.PITCH_BEND -> {
                        val raw = (event.data2 shl 7) or event.data1
                        audioEngine.setPartPitchBend(part, (raw - 8192) / 8192f)
                    }
                    MidiController.MidiEvent.Type.PROGRAM_CHANGE -> Unit
                }
            }
        }, { message ->
            runOnUiThread { if (::status.isInitialized) status.text = message }
        })
        window.statusBarColor = bg
        window.navigationBarColor = bg
        // Android 15+ applies edge-to-edge automatically for targetSdk 35+.
        // Handle system-bar insets ourselves so they never cover app controls.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }

        rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 12, 18, 10)
            setBackgroundColor(bg)
            setOnApplyWindowInsetsListener { view, insets ->
                val left: Int
                val top: Int
                val right: Int
                val bottom: Int
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                    left = bars.left
                    top = bars.top
                    right = bars.right
                    bottom = bars.bottom
                } else {
                    @Suppress("DEPRECATION")
                    val legacyLeft = insets.systemWindowInsetLeft
                    @Suppress("DEPRECATION")
                    val legacyTop = insets.systemWindowInsetTop
                    @Suppress("DEPRECATION")
                    val legacyRight = insets.systemWindowInsetRight
                    @Suppress("DEPRECATION")
                    val legacyBottom = insets.systemWindowInsetBottom
                    left = legacyLeft
                    top = legacyTop
                    right = legacyRight
                    bottom = legacyBottom
                }
                view.setPadding(18 + left, 12 + top, 18 + right, 10 + bottom)
                insets
            }
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(label("KEYS TM", 25f, Color.WHITE, true), LinearLayout.LayoutParams(0, -2, 1f))
        status = label("Preparando motor de áudio...", 12f, Color.LTGRAY)
        header.addView(status, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(Button(this).apply {
            text = "PANIC"
            textSize = 11f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(190, 35, 45))
            setPadding(14, 0, 14, 0)
            minHeight = 42
            setOnClickListener {
                audioEngine.stopAll()
                status.text = "PANIC • todas as notas interrompidas"
            }
        }, LinearLayout.LayoutParams(-2, 42).apply { setMargins(10, 0, 0, 0) })
        rootContainer.addView(header)

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 10, 0, 10)
        }
        nav.addView(navButton("TECLADO") { showKeyboard() }, weighted())
        nav.addView(navButton("MIXER / FADER") { showMixer() }, weighted())
        nav.addView(navButton("CONFIGURAÇÕES") { showSettings() }, weighted())
        rootContainer.addView(nav)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(panel)
            setPadding(12, 12, 12, 12)
        }
        rootContainer.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(rootContainer)
        rootContainer.requestApplyInsets()
        status.text = if (audioEngine.isReady) "Motor Oboe ativo • PCM estéreo" else "Falha no motor: ${audioEngine.errorMessage}"
        showKeyboard()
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
        setTextColor(Color.WHITE)
        setBackgroundColor(selectedTheme.button)
        setOnClickListener { action() }
        navigationButtons.add(this)
    }

    private fun applySelectedTheme() {
        bg = selectedTheme.background
        panel = selectedTheme.panel
        accent = selectedTheme.accent
        window.statusBarColor = bg
        window.navigationBarColor = bg
        rootContainer.setBackgroundColor(bg)
        content.setBackgroundColor(panel)
        navigationButtons.forEach {
            it.setBackgroundColor(selectedTheme.button)
            it.setTextColor(Color.WHITE)
        }
    }

    private fun clearContent(title: String) {
        content.removeAllViews()
        content.addView(label(title, 19f, Color.WHITE, true).apply {
            setPadding(4, 2, 4, 12)
        })
    }

    // Realistic MONTAGE-inspired red LED fader. Touch input remains connected to the audio engine.
    private inner class MontageRedFader(
        private val part: Int,
        initialValue: Int,
        private val onValueChanged: (Int) -> Unit
    ) : View(this@MainActivity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val density = resources.displayMetrics.density
        private var currentValue = initialValue.coerceIn(0, 100)
        private fun dp(value: Float) = value * density

        init {
            isFocusable = true
            contentDescription = "Fader da PART ${part + 1}, volume ${currentValue}%"
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val desiredWidth = dp(42f).toInt()
            val desiredHeight = dp(178f).toInt()
            setMeasuredDimension(
                resolveSize(desiredWidth, widthMeasureSpec),
                resolveSize(desiredHeight, heightMeasureSpec)
            )
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val top = dp(9f)
            val bottom = height - dp(9f)
            val trackHeight = bottom - top

            // Recessed black slot and subtle metal surround.
            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(5, 8, 12)
            canvas.drawRoundRect(RectF(cx - dp(5f), top, cx + dp(5f), bottom), dp(5f), dp(5f), paint)
            if (selectedFaderBorder) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = dp(1f)
                paint.color = Color.rgb(73, 82, 94)
                canvas.drawRoundRect(RectF(cx - dp(7f), top - dp(2f), cx + dp(7f), bottom + dp(2f)), dp(5f), dp(5f), paint)
                paint.style = Paint.Style.FILL
            }

            val thumbY = bottom - (currentValue / 100f) * trackHeight
            when (selectedBarStyle) {
                "solid" -> {
                    paint.color = Color.argb(150, Color.red(selectedTheme.accent), Color.green(selectedTheme.accent), Color.blue(selectedTheme.accent))
                    canvas.drawRoundRect(RectF(cx - dp(2.5f), thumbY, cx + dp(2.5f), bottom), dp(2f), dp(2f), paint)
                }
                "meter" -> {
                    val litCount = kotlin.math.round(currentValue / 6.25f).toInt()
                    for (index in 0 until 16) {
                        val segmentY = bottom - (index + 0.5f) * trackHeight / 16f
                        paint.color = if (index < litCount) selectedTheme.accent else Color.rgb(48, 53, 61)
                        canvas.drawRoundRect(RectF(cx - dp(3f), segmentY - dp(1.5f), cx + dp(3f), segmentY + dp(1.5f)), dp(1f), dp(1f), paint)
                    }
                }
                else -> {
                    val litCount = kotlin.math.round(currentValue / 10f).toInt()
                    for (index in 0 until 10) {
                        val segmentY = bottom - (index + 0.5f) * trackHeight / 10f
                        paint.color = if (index < litCount) selectedTheme.accent else Color.rgb(66, 24, 31)
                        if (index < litCount) paint.setShadowLayer(dp(3f), 0f, 0f, selectedTheme.accent)
                        canvas.drawRoundRect(RectF(cx - dp(2f), segmentY - dp(2.2f), cx + dp(2f), segmentY + dp(2.2f)), dp(2f), dp(2f), paint)
                        paint.clearShadowLayer()
                    }
                }
            }

            // Montage M-inspired narrow cap, with alternate compact designs.
            val capHalfWidth = when (selectedFaderStyle) { "nord" -> 15f; "slim" -> 12f; else -> 17f }
            val thumb = RectF(cx - dp(capHalfWidth), thumbY - dp(11f), cx + dp(capHalfWidth), thumbY + dp(11f))
            paint.color = Color.argb(110, 0, 0, 0)
            canvas.drawRoundRect(RectF(thumb.left, thumb.top + dp(2f), thumb.right, thumb.bottom + dp(2f)), dp(4f), dp(4f), paint)
            paint.shader = LinearGradient(
                thumb.left, thumb.top, thumb.left, thumb.bottom,
                intArrayOf(
                    Color.rgb((Color.red(selectedTheme.faderCap) + 25).coerceAtMost(255), (Color.green(selectedTheme.faderCap) + 25).coerceAtMost(255), (Color.blue(selectedTheme.faderCap) + 25).coerceAtMost(255)),
                    selectedTheme.faderCap,
                    Color.rgb((Color.red(selectedTheme.faderCap) - 25).coerceAtLeast(0), (Color.green(selectedTheme.faderCap) - 25).coerceAtLeast(0), (Color.blue(selectedTheme.faderCap) - 25).coerceAtLeast(0))
                ),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(thumb, dp(4f), dp(4f), paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1f)
            paint.color = Color.rgb(47, 56, 67)
            canvas.drawRoundRect(thumb, dp(4f), dp(4f), paint)
            paint.style = Paint.Style.FILL
            paint.color = selectedTheme.accent
            canvas.drawRoundRect(
                RectF(thumb.left + dp(3f), thumb.centerY() - dp(1.2f), thumb.right - dp(3f), thumb.centerY() + dp(1.2f)),
                dp(1f), dp(1f), paint
            )
            paint.color = Color.rgb(28, 32, 39)
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = dp(8f)
            paint.typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)
            canvas.drawText(currentValue.toString(), cx, thumb.centerY() + dp(3f), paint)
        }

        private fun updateFromTouch(y: Float) {
            val top = dp(9f)
            val bottom = height - dp(9f)
            val fraction = (1f - ((y - top) / (bottom - top))).coerceIn(0f, 1f)
            val next = kotlin.math.round(fraction * 100f).toInt()
            if (next != currentValue) {
                currentValue = next
                contentDescription = "Fader da PART ${part + 1}, volume ${currentValue}%"
                onValueChanged(currentValue)
                invalidate()
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    updateFromTouch(event.y)
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    updateFromTouch(event.y)
                    performClick()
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

    // Compact physical-style PAN knob; drag horizontally to change the real PART pan.
    private inner class HardwarePanKnob(
        private val part: Int,
        initialValue: Int,
        private val onValueChanged: (Int) -> Unit
    ) : View(this@MainActivity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val density = resources.displayMetrics.density
        private var value = initialValue.coerceIn(-100, 100)
        private fun dp(v: Float) = v * density

        init { isFocusable = true; contentDescription = "Pan da PART ${part + 1}: ${value}" }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            setMeasuredDimension(resolveSize(dp(48f).toInt(), widthMeasureSpec), resolveSize(dp(52f).toInt(), heightMeasureSpec))
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f - dp(2f)
            val radius = dp(17f)
            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(5, 7, 9)
            canvas.drawCircle(cx, cy + dp(2f), radius + dp(2f), paint)
            paint.shader = LinearGradient(cx - radius, cy - radius, cx + radius, cy + radius,
                intArrayOf(Color.rgb(91, 98, 105), selectedTheme.button, Color.rgb(12, 15, 18)), null, Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, radius, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1f)
            paint.color = Color.rgb(115, 123, 130)
            canvas.drawCircle(cx, cy, radius, paint)
            paint.style = Paint.Style.FILL
            val angle = Math.toRadians((-135.0 + (value + 100) / 200.0 * 270.0))
            val endX = cx + kotlin.math.cos(angle).toFloat() * dp(12f)
            val endY = cy + kotlin.math.sin(angle).toFloat() * dp(12f)
            paint.color = selectedTheme.accent
            canvas.drawCircle(endX, endY, dp(2.3f), paint)
            paint.color = Color.WHITE
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = dp(8f)
            paint.typeface = android.graphics.Typeface.DEFAULT_BOLD
            canvas.drawText(value.toString(), cx, height - dp(1f), paint)
        }

        private fun updateFromTouch(x: Float) {
            val next = (((x / width.coerceAtLeast(1)) * 200f) - 100f).toInt().coerceIn(-100, 100)
            if (next != value) {
                value = next
                contentDescription = "Pan da PART ${part + 1}: ${value}"
                onValueChanged(value)
                invalidate()
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    updateFromTouch(event.x)
                    return true
                }
                MotionEvent.ACTION_UP -> { updateFromTouch(event.x); performClick(); return true }
                MotionEvent.ACTION_CANCEL -> return true
            }
            return true
        }

        override fun performClick(): Boolean { super.performClick(); return true }
    }

    private fun showKeyboard() {
        clearContent("TECLADO • 8 PARTS")
        val display = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12, 10, 12, 10)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(selectedTheme.display)
                setStroke(resources.displayMetrics.density.toInt().coerceAtLeast(1), selectedTheme.accent)
                cornerRadius = 5f * resources.displayMetrics.density
            }
        }
        display.addView(label("PROGRAM  ${(selectedProgram + 1).toString().padStart(3, '0')}     BANK A", 10f, selectedTheme.accent, true))
        display.addView(label(
            listOf("CONCERT GRAND", "BRIGHT GRAND", "STUDIO GRAND", "VINTAGE EP")[selectedProgram % 4],
            20f, Color.WHITE, true
        ).apply { setPadding(0, 5, 0, 2) })
        display.addView(label("SELETOR VISUAL • TIMBRES POR PART NO MIXER", 9f, Color.LTGRAY))
        content.addView(display, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 0, 0, 10) })
        val programButtons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        for (i in 0 until 4) {
            programButtons.addView(Button(this).apply {
                text = "P${i + 1}"
                textSize = 10f
                setTextColor(Color.WHITE)
                setBackgroundColor(if (selectedProgram == i) selectedTheme.accent else selectedTheme.button)
                setOnClickListener { selectedProgram = i; midiController.sendProgramChange(selectedPart, selectedProgram); showKeyboard() }
            }, LinearLayout.LayoutParams(0, 38, 1f).apply { setMargins(2, 0, 2, 8) })
        }
        content.addView(programButtons)
        val info = label("Parte selecionada: PART ${(selectedPart + 1).toString().padStart(2, '0')}  •  Toque e segure uma tecla para tocar", 12f, Color.LTGRAY)
        content.addView(info)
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
        val midiNotes = intArrayOf(60, 62, 64, 65, 67, 69, 71, 72, 74, 76, 77, 79)
        val partForKeys = selectedPart
        notes.forEachIndexed { index, note ->
            val key = Button(this).apply {
                text = note
                textSize = 10f
                setTextColor(Color.BLACK)
                setBackgroundColor(if (index % 7 == 0) Color.rgb(225, 230, 238) else Color.WHITE)
                setOnTouchListener { _, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> {
                            audioEngine.playNote(partForKeys, midiNotes[index], frequencies[index])
                            midiController.sendNoteOn(partForKeys, midiNotes[index], 100)
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            audioEngine.stopNote(partForKeys, midiNotes[index])
                            midiController.sendNoteOff(partForKeys, midiNotes[index])
                        }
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
        val scroll = ScrollView(this)
        val rows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        // Eight compact vertical hardware-style faders stay together on one mixer screen.
        val faderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 4, 0, 8)
        }
        for (i in 0 until 8) {
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(1, 0, 1, 0)
            }
            column.addView(
                label("PART ${(i + 1).toString().padStart(2, '0')}", 8f, Color.rgb(210, 218, 228), true).apply {
                    gravity = Gravity.CENTER
                },
                LinearLayout.LayoutParams(-1, 24)
            )
            column.addView(
                MontageRedFader(i, partVolumes[i]) { progress ->
                    partVolumes[i] = progress
                    audioEngine.setPartVolume(i, progress / 100f)
                    midiController.sendControlChange(i, 7, (progress * 127 / 100))
                },
                LinearLayout.LayoutParams(-1, 178)
            )
            faderRow.addView(column, LinearLayout.LayoutParams(0, -2, 1f))
        }
        rows.addView(faderRow, LinearLayout.LayoutParams(-1, -2))

        rows.addView(label("MÓDULOS DE SOM • TIMBRE POR PART", 11f, Color.WHITE, true).apply {
            setPadding(4, 8, 4, 4)
        })
        val soundModuleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        for (i in 0 until 8) {
            soundModuleRow.addView(Button(this).apply {
                text = "P${i + 1}\n${waveformNames[partWaveforms[i]]}"
                textSize = 7f
                minHeight = 46
                setPadding(1, 0, 1, 0)
                setTextColor(Color.WHITE)
                setBackgroundColor(if (i == selectedPart) selectedTheme.accent else selectedTheme.button)
                setOnClickListener {
                    val choices = arrayOf("Seno • suave", "Serra • synth", "Quadrada • lead", "Triangular • macio")
                    android.app.AlertDialog.Builder(this@MainActivity)
                        .setTitle("SOM DA PART ${(i + 1).toString().padStart(2, '0')}")
                        .setItems(choices) { _, which ->
                            partWaveforms[i] = which
                            audioEngine.setPartWaveform(i, which)
                            getSharedPreferences("tm_teclas_preferences", MODE_PRIVATE).edit()
                                .putInt("part_waveform_$i", which).apply()
                            showMixer()
                        }
                        .show()
                }
            }, LinearLayout.LayoutParams(0, 48, 1f).apply { setMargins(1, 0, 1, 0) })
        }
        rows.addView(soundModuleRow, LinearLayout.LayoutParams(-1, -2))

        // Eight compact hardware-style PAN knobs, wired to the existing audio engine.
        val panRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 2, 0, 8)
        }
        for (i in 0 until 8) {
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            column.addView(label("PAN", 8f, Color.LTGRAY, true).apply { gravity = Gravity.CENTER })
            column.addView(HardwarePanKnob(i, partPans[i]) { value ->
                partPans[i] = value
                audioEngine.setPartPan(i, value / 100f)
            })
            panRow.addView(column, LinearLayout.LayoutParams(0, -2, 1f))
        }
        rows.addView(panRow, LinearLayout.LayoutParams(-1, -2))

        // Master control is preserved independently from the eight PART faders.
        val masterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 8, 4, 4)
        }
        masterRow.addView(label("MASTER", 15f, Color.rgb(100, 210, 255), true), LinearLayout.LayoutParams(90, 52))
        val masterValue = label("${masterVolume}%", 12f, Color.WHITE)
        masterRow.addView(SeekBar(this).apply {
            max = 100
            progress = masterVolume
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(255, 48, 61))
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
        content.addView(label("MODELO VISUAL DO TECLADO", 15f, Color.WHITE, true))
        content.addView(label("Troque a aparência dos faders, botões, knobs e display. Sons e controles musicais permanecem iguais.", 12f, Color.LTGRAY).apply {
            setPadding(0, 6, 0, 10)
        })
        val themeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, KeyboardTheme.all.map { it.name })
            setSelection(KeyboardTheme.all.indexOfFirst { it.id == selectedTheme.id }.coerceAtLeast(0))
        }
        themeSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                val nextTheme = KeyboardTheme.all[position]
                if (nextTheme.id != selectedTheme.id) {
                    selectedTheme = nextTheme
                    getSharedPreferences("tm_teclas_preferences", MODE_PRIVATE).edit()
                        .putString("keyboard_theme", selectedTheme.id).apply()
                    applySelectedTheme()
                    showSettings()
                }
            }
        }
        content.addView(themeSpinner, LinearLayout.LayoutParams(-1, 48).apply { setMargins(0, 0, 0, 18) })
        content.addView(label("ESTILO DO FADER", 14f, Color.WHITE, true).apply { setPadding(0, 12, 0, 4) })
        val faderStyleSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("Yamaha Montage M • Realista", "Nord • Compacto", "Slim • Minimalista"))
            setSelection(when (selectedFaderStyle) { "nord" -> 1; "slim" -> 2; else -> 0 })
        }
        faderStyleSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedFaderStyle = listOf("montage", "nord", "slim")[position]
                getSharedPreferences("tm_teclas_preferences", MODE_PRIVATE).edit().putString("fader_style", selectedFaderStyle).apply()
            }
        }
        content.addView(faderStyleSpinner, LinearLayout.LayoutParams(-1, 48))
        content.addView(label("ESTILO DA BARRA", 14f, Color.WHITE, true).apply { setPadding(0, 10, 0, 4) })
        val barStyleSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("LED segmentado", "Barra contínua", "Medidor de 16 níveis"))
            setSelection(when (selectedBarStyle) { "solid" -> 1; "meter" -> 2; else -> 0 })
        }
        barStyleSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedBarStyle = listOf("led", "solid", "meter")[position]
                getSharedPreferences("tm_teclas_preferences", MODE_PRIVATE).edit().putString("fader_bar_style", selectedBarStyle).apply()
            }
        }
        content.addView(barStyleSpinner, LinearLayout.LayoutParams(-1, 48))
        content.addView(Button(this).apply {
            text = if (selectedFaderBorder) "BORDA DO FADER: ATIVADA" else "BORDA DO FADER: DESATIVADA"
            setOnClickListener {
                selectedFaderBorder = !selectedFaderBorder
                getSharedPreferences("tm_teclas_preferences", MODE_PRIVATE).edit().putBoolean("fader_border", selectedFaderBorder).apply()
                showSettings()
            }
        }, LinearLayout.LayoutParams(-1, 48))
        content.addView(label("Atualização do aplicativo", 15f, Color.WHITE, true).apply { setPadding(0, 14, 0, 0) })
        content.addView(label("Verifique se existe uma nova versão do KEYS TM.", 13f, Color.LTGRAY).apply {
            setPadding(0, 8, 0, 12)
        })
        updateButton = Button(this).apply {
            text = "PROCURAR ATUALIZAÇÃO"
            setOnClickListener { checkForUpdates(true) }
        }
        content.addView(updateButton)
        content.addView(Button(this).apply {
            text = "CONECTAR CONTROLADOR MIDI"
            setOnClickListener { showMidiDevices() }
        })
        content.addView(Button(this).apply {
            text = "DESCONECTAR MIDI"
            setOnClickListener { midiController.disconnect() }
        })
        content.addView(Button(this).apply {
            text = "TESTAR SOM • 440 HZ"
            setOnClickListener {
                status.text = "Executando teste de áudio..."
                audioEngine.playTestTone { message -> runOnUiThread { status.text = message } }
            }
        })
        content.addView(Button(this).apply {
            text = "PARAR ÁUDIO"
            setOnClickListener { audioEngine.stopAll(); status.text = "Áudio parado." }
        })
    }

    private fun showMidiDevices() {
        val devices = midiController.availableDevices()
        if (devices.isEmpty()) {
            status.text = "Nenhum controlador MIDI encontrado. Conecte por USB-OTG ou Bluetooth MIDI."
            return
        }
        val names = devices.map { midiController.deviceName(it) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Controladores MIDI disponíveis")
            .setItems(names) { _, which -> midiController.connect(devices[which]) }
            .setNegativeButton("Cancelar", null)
            .show()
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

    override fun onDestroy() {
        if (::midiController.isInitialized) midiController.close()
        audioEngine.release()
        super.onDestroy()
    }
}
