package com.tiagomaia.keystm

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private val audioEngine = AudioEngine()
    private lateinit var status: TextView
    private lateinit var updateButton: Button
    private lateinit var updater: AppUpdater
    private var latestUpdate: AppUpdater.UpdateInfo? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updater = AppUpdater(this)
        window.statusBarColor = Color.rgb(10, 14, 22)
        window.navigationBarColor = Color.rgb(10, 14, 22)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 24, 28, 24)
            setBackgroundColor(Color.rgb(10, 14, 22))
        }

        val title = TextView(this).apply {
            text = "KEYS TM"
            textSize = 32f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "FASE 2 • TESTE DO MOTOR DE ÁUDIO ANDROID"
            textSize = 14f
            setTextColor(Color.rgb(120, 190, 255))
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 0)
        }

        status = TextView(this).apply {
            text = "Verificando atualizações..."
            textSize = 15f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 18, 0, 18)
        }

        updateButton = Button(this).apply {
            text = "ATUALIZAR"
            visibility = View.GONE
            setOnClickListener {
                latestUpdate?.let { update ->
                    updater.downloadAndInstall(update.apkUrl) { message -> status.text = message }
                }
            }
        }

        val settingsButton = Button(this).apply {
            text = "CONFIGURAÇÕES • PROCURAR ATUALIZAÇÃO"
            setOnClickListener { checkForUpdates(manual = true) }
        }

        val testButton = Button(this).apply {
            text = "TESTAR SOM • 440 Hz"
            setOnClickListener {
                status.text = "Iniciando teste de áudio..."
                audioEngine.playTestTone { message ->
                    runOnUiThread { status.text = message }
                }
            }
        }

        val stopButton = Button(this).apply {
            text = "PARAR"
            setOnClickListener {
                audioEngine.stop()
                status.text = "Teste interrompido."
            }
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(status)
        root.addView(updateButton)
        root.addView(settingsButton)
        root.addView(testButton)
        root.addView(stopButton)
        setContentView(root)
    }

    override fun onStart() {
        super.onStart()
        checkForUpdates(manual = false)
    }

    override fun onResume() {
        super.onResume()
        if (::updater.isInitialized) {
            updater.resumePendingDownload { message -> status.text = message }
        }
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
                updateButton.visibility = View.VISIBLE
            } else {
                updateButton.visibility = View.GONE
                status.text = if (manual) "Seu KEYS TM já está atualizado." else "KEYS TM atualizado."
            }
        }
    }

    override fun onDestroy() {
        audioEngine.release()
        super.onDestroy()
    }
}
