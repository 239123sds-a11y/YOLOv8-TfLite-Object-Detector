package com.surendramaran.yolov8tflite
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var projectionManager: MediaProjectionManager

    // Recibe la autorización de lectura de pantalla y arranca el filtro en vivo
    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serviceIntent = Intent(this, ScreenReaderService::class.java).apply {
                putExtra("RESULT_CODE", result.resultCode)
                putExtra("DATA", result.data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
            Toast.makeText(this, "✅ Filtro activo. ¡Abre Wild Rift!", Toast.LENGTH_LONG).show()
            moveTaskToBack(true) // Minimiza la app para que entres directo al juego
        } else {
            Toast.makeText(this, "❌ Permiso de pantalla denegado", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

        // Interfaz limpia con un botón central (sin depender de archivos XML)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }

        val btnStart = Button(this).apply {
            text = "ACTIVAR FILTRO WILD RIFT"
            textSize = 18f
            setOnClickListener { iniciarFiltro() }
        }

        val btnStop = Button(this).apply {
            text = "DETENER FILTRO"
            textSize = 14f
            setOnClickListener {
                stopService(Intent(this@MainActivity, ScreenReaderService::class.java))
                Toast.makeText(this@MainActivity, "Filtro detenido", Toast.LENGTH_SHORT).show()
            }
        }

        layout.addView(btnStart)
        layout.addView(btnStop)
        setContentView(layout)
    }

    private fun iniciarFiltro() {
        // 1. Verificar permiso para dibujar encima de Wild Rift
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Activa 'Mostrar sobre otras apps' y vuelve aquí", Toast.LENGTH_LONG).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            return
        }

        // 2. Pedir permiso de lectura de pantalla en tiempo real
        screenCaptureLauncher.launch(projectionManager.createScreenCaptureIntent())
    }
}
