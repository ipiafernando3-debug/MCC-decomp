package com.mccdecomp.halomcc

import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.mccdecomp.halomcc.databinding.ActivityMainBinding
import java.io.File

class MainActivity : AppCompatActivity(), TouchOverlayView.TouchControlListener {

    private lateinit var binding: ActivityMainBinding
    private var selectedProfile = "GAMA_BAJA"
    private var touchEnabled = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupModDirectories()
        setupUiEvents()
        updateStatusText()
    }

    private fun setupModDirectories() {
        val baseDir = File(getExternalFilesDir(null), "HaloMCC_Demo")
        val subFolders = listOf("textures", "audio", "campaigns", "ui_fonts", "profiles")
        subFolders.forEach { folderName ->
            File(baseDir, folderName).mkdirs()
        }
    }

    private fun setupUiEvents() {
        binding.btnLowEnd.setOnClickListener {
            selectedProfile = "GAMA_BAJA"
            updateStatusText()
            Toast.makeText(this, "Perfil Gama Baja activado", Toast.LENGTH_SHORT).show()
        }

        binding.btnMidEnd.setOnClickListener {
            selectedProfile = "GAMA_MEDIA"
            updateStatusText()
            Toast.makeText(this, "Perfil Gama Media activado", Toast.LENGTH_SHORT).show()
        }

        binding.btnToggleTouch.setOnClickListener {
            touchEnabled = !touchEnabled
            binding.touchOverlay.visibility = if (touchEnabled) View.VISIBLE else View.GONE
            updateStatusText()
        }

        binding.touchOverlay.listener = this
    }

    private fun updateStatusText() {
        val touchState = if (touchEnabled) "ACTIVOS" else "OCULTOS"
        binding.tvStatus.text =
            "Halo MCC (Demo v0.1) | Perfil: $selectedProfile | Controles táctiles: $touchState\n" +
            "Co-op máx: 4 jugadores (según título) | Steam + Cuenta Microsoft | Mods listos"
    }

    override fun onMoveChanged(x: Float, y: Float) {
        binding.tvTelemetry.text = "Stick: X=${"%.2f".format(x)} Y=${"%.2f".format(y)}"
    }

    override fun onCameraDelta(dx: Float, dy: Float) {
        binding.tvTelemetry.text = "Cámara: dX=${"%.1f".format(dx)} dY=${"%.1f".format(dy)}"
    }

    override fun onActionButton(actionName: String, pressed: Boolean) {
        val state = if (pressed) "PULSADO" else "SOLTADO"
        binding.tvTelemetry.text = "Acción: $actionName ($state)"
    }
}
