package com.tiagomaia.keystm

import android.app.Activity
import android.os.Bundle
import android.os.Build
import android.view.WindowInsets
import android.graphics.Color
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
        masterRow.addView(label("MASTER", 15f, Color.rgb(100, 210, 255), true), LinearLayout.LayoutParams(90, 52))
        val masterValue = label("${masterVolume}%", 12f, Color.WHITE)
        masterRow.addView(SeekBar(this).apply {
            max = 100
            progress = masterVolume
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
