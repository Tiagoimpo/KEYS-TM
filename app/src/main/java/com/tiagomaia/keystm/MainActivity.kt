package com.tiagomaia.keystm

import android.app.Activity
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
import android.widget.TextView

class MainActivity : Activity() {
    private val audioEngine = AudioEngine()
    private lateinit var updater: AppUpdater
    private lateinit var status: TextView
    private lateinit var content: LinearLayout
    private lateinit var updateButton: Button
    private var latestUpdate: AppUpdater.UpdateInfo? = null
    private var selectedPart = 0
    private val partVolumes = IntArray(8) { 80 }
    private var masterVolume = 85

    private val bg = Color.rgb(10, 14, 22)
    private val panel = Color.rgb(23, 31, 45)
    private val accent = Color.rgb(35, 150, 230)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updater = AppUpdater(this)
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

        val root = LinearLayout(this).apply {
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
            setBackgroundColor(panel)
            setPadding(12, 12, 12, 12)
        }
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        root.requestApplyInsets()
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
        textSize = 11f
        setOnClickListener { action() }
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
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1f)
            paint.color = Color.rgb(73, 82, 94)
            canvas.drawRoundRect(RectF(cx - dp(7f), top - dp(2f), cx + dp(7f), bottom + dp(2f)), dp(5f), dp(5f), paint)
            paint.style = Paint.Style.FILL

            // Ten red LED increments are integrated into the slot, with no side scale.
            val litCount = kotlin.math.round(currentValue / 10f).toInt()
            for (index in 0 until 10) {
                val segmentY = bottom - (index + 0.5f) * trackHeight / 10f
                paint.color = if (index < litCount) Color.rgb(255, 48, 61) else Color.rgb(66, 24, 31)
                if (index < litCount) paint.setShadowLayer(dp(3f), 0f, 0f, Color.rgb(190, 20, 35))
                canvas.drawRoundRect(
                    RectF(cx - dp(2f), segmentY - dp(2.2f), cx + dp(2f), segmentY + dp(2.2f)),
                    dp(2f), dp(2f), paint
                )
                paint.clearShadowLayer()
            }

            // Machined silver fader cap with a red illuminated center and value inside it.
            val thumbY = bottom - (currentValue / 100f) * trackHeight
            val thumb = RectF(cx - dp(17f), thumbY - dp(11f), cx + dp(17f), thumbY + dp(11f))
            paint.color = Color.argb(110, 0, 0, 0)
            canvas.drawRoundRect(RectF(thumb.left, thumb.top + dp(2f), thumb.right, thumb.bottom + dp(2f)), dp(4f), dp(4f), paint)
            paint.shader = LinearGradient(
                thumb.left, thumb.top, thumb.left, thumb.bottom,
                intArrayOf(Color.rgb(238, 242, 246), Color.rgb(105, 117, 130), Color.rgb(207, 215, 224)),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(thumb, dp(4f), dp(4f), paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp(1f)
            paint.color = Color.rgb(47, 56, 67)
            canvas.drawRoundRect(thumb, dp(4f), dp(4f), paint)
            paint.style = Paint.Style.FILL
            paint.color = Color.rgb(190, 28, 42)
            canvas.drawRoundRect(
                RectF(thumb.left + dp(3f), thumb.centerY - dp(1.2f), thumb.right - dp(3f), thumb.centerY + dp(1.2f)),
                dp(1f), dp(1f), paint
            )
            paint.color = Color.rgb(28, 32, 39)
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = dp(8f)
            paint.typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD)
            canvas.drawText(currentValue.toString(), cx, thumb.centerY + dp(3f), paint)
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

    private fun showKeyboard() {
        clearContent("TECLADO • 8 PARTS")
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
        val partForKeys = selectedPart
        notes.forEachIndexed { index, note ->
            val key = Button(this).apply {
                text = note
                textSize = 10f
                setTextColor(Color.BLACK)
                setBackgroundColor(if (index % 7 == 0) Color.rgb(225, 230, 238) else Color.WHITE)
                setOnTouchListener { _, event ->
                    when (event.action) {
                        MotionEvent.ACTION_DOWN -> audioEngine.playNote(partForKeys, index, frequencies[index])
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> audioEngine.stopNote(partForKeys, index)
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
                },
                LinearLayout.LayoutParams(0, 178, 1f)
            )
            faderRow.addView(column, LinearLayout.LayoutParams(0, -2, 1f))
        }
        rows.addView(faderRow, LinearLayout.LayoutParams(-1, -2))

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

    override fun onDestroy() {
        audioEngine.release()
        super.onDestroy()
    }
}
