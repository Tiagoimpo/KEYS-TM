package com.tiagomaia.keystm

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private val audioEngine = AudioEngine()
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
            text = "Pronto para testar a saída de áudio compartilhada."
            textSize = 15f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 22, 0, 22)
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
        root.addView(testButton)
        root.addView(stopButton)
        setContentView(root)
    }

    override fun onDestroy() {
        audioEngine.release()
        super.onDestroy()
    }
}
