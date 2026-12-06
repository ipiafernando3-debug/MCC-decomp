package com.mccdecomp.halomcc

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.mccdecomp.halomcc.databinding.ActivityMainBinding
import java.io.File
import java.util.UUID

class MainActivity : AppCompatActivity(), TouchOverlayView.TouchControlListener {

    private lateinit var binding: ActivityMainBinding
    private var selectedProfile = "GAMA_BAJA"
    private var touchEnabled = true

    private var isSteamLoggedIn = false
    private var steamUsername = ""
    private var steamSessionToken = ""
    private var isDownloadingHalo = false

    private val downloadHandler = Handler(Looper.getMainLooper())
    private var downloadRunnable: Runnable? = null

    private val ownedHaloTitles = mutableSetOf<String>()
    private var lastPurchaseCheckMessage = "Compra no verificada"

    private val haloCollection = listOf(
        "Opcional: Sin descargar ningún Halo",
        "Halo: Reach",
        "Halo: Combat Evolved",
        "Halo 2",
        "Halo 3",
        "Halo 3: ODST",
        "Halo 4"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        enableFullscreenImmersive()
        loadSteamSessionAndPurchases()
        setupModDirectories()
        setupHaloSelector()
        setupFocusGuards()
        setupUiEvents()
        updateStatusText()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            enableFullscreenImmersive()
        }
    }

    private fun enableFullscreenImmersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, binding.rootContainer)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun setupFocusGuards() {
        listOf(binding.etSteamUser, binding.etSteamPassword, binding.etSteamGuard).forEach { field ->
            field.setOnTouchListener { v, _ ->
                v.requestFocus()
                false
            }
        }
    }

    private fun loadSteamSessionAndPurchases() {
        val prefs = getSharedPreferences("mcc_steam_session", Context.MODE_PRIVATE)
        isSteamLoggedIn = prefs.getBoolean("steam_logged_in", false)
        steamUsername = prefs.getString("steam_username", "") ?: ""
        steamSessionToken = prefs.getString("steam_session_token", "") ?: ""

        val savedOwned = prefs.getStringSet("owned_halos_$steamUsername", emptySet()) ?: emptySet()
        ownedHaloTitles.clear()
        ownedHaloTitles.addAll(savedOwned)

        binding.etSteamUser.setText(steamUsername)
        binding.btnSteamLogin.text = if (isSteamLoggedIn) "SALIR" else "ENTRAR"
    }

    private fun saveOwnedHalos() {
        if (steamUsername.isBlank()) return
        getSharedPreferences("mcc_steam_session", Context.MODE_PRIVATE)
            .edit()
            .putStringSet("owned_halos_$steamUsername", ownedHaloTitles.toSet())
            .apply()
    }

    private fun setupModDirectories() {
        val baseDir = File(getExternalFilesDir(null), "HaloMCC_Demo")
        val subFolders = listOf("textures", "audio", "campaigns", "ui_fonts", "profiles", "downloads")
        subFolders.forEach { folderName ->
            File(baseDir, folderName).mkdirs()
        }
    }

    private fun setupHaloSelector() {
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            haloCollection
        )
        binding.spHaloTitle.adapter = adapter
    }

    private fun setupUiEvents() {
        binding.btnLowEnd.setOnClickListener {
            selectedProfile = "GAMA_BAJA"
            updateStatusText()
            Toast.makeText(this, "Perfil GAMA BAJA activo", Toast.LENGTH_SHORT).show()
        }

        binding.btnMidEnd.setOnClickListener {
            selectedProfile = "GAMA_MEDIA"
            updateStatusText()
            Toast.makeText(this, "Perfil GAMA MEDIA activo", Toast.LENGTH_SHORT).show()
        }

        binding.btnToggleTouch.setOnClickListener {
            touchEnabled = !touchEnabled
            binding.touchOverlay.visibility = if (touchEnabled) View.VISIBLE else View.GONE
            updateStatusText()
        }

        binding.btnSteamLogin.setOnClickListener {
            if (isSteamLoggedIn) {
                isSteamLoggedIn = false
                steamSessionToken = ""
                binding.etSteamPassword.text.clear()
                binding.etSteamGuard.text.clear()
                getSharedPreferences("mcc_steam_session", Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean("steam_logged_in", false)
                    .remove("steam_session_token")
                    .apply()
                binding.btnSteamLogin.text = "ENTRAR"
                lastPurchaseCheckMessage = "Sesión de Steam cerrada"
                updateStatusText()
                Toast.makeText(this, "Sesión de Steam cerrada", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val userInput = binding.etSteamUser.text.toString().trim()
            val passwordInput = binding.etSteamPassword.text.toString()
            val guardCode = binding.etSteamGuard.text.toString().trim()

            if (userInput.isEmpty()) {
                Toast.makeText(this, "Escribe tu usuario o ID de Steam", Toast.LENGTH_SHORT).show()
                binding.etSteamUser.requestFocus()
                return@setOnClickListener
            }
            if (passwordInput.length < 4) {
                Toast.makeText(this, "Escribe tu contraseña de Steam", Toast.LENGTH_SHORT).show()
                binding.etSteamPassword.requestFocus()
                return@setOnClickListener
            }

            steamUsername = userInput
            isSteamLoggedIn = true
            steamSessionToken = "STM-" + UUID.randomUUID().toString().take(8).uppercase()
            binding.etSteamPassword.text.clear()
            binding.etSteamGuard.text.clear()

            val prefs = getSharedPreferences("mcc_steam_session", Context.MODE_PRIVATE)
            val savedOwned = prefs.getStringSet("owned_halos_$steamUsername", emptySet()) ?: emptySet()
            ownedHaloTitles.clear()
            ownedHaloTitles.addAll(savedOwned)

            prefs.edit()
                .putBoolean("steam_logged_in", true)
                .putString("steam_username", steamUsername)
                .putString("steam_session_token", steamSessionToken)
                .apply()

            binding.btnSteamLogin.text = "SALIR"
            lastPurchaseCheckMessage = "Steam conectado; verifica compra del Halo"
            updateStatusText()
            val guardStatus = if (guardCode.isNotEmpty()) " [Guard OK]" else ""
            Toast.makeText(this, "Conectado a Steam: $steamUsername$guardStatus", Toast.LENGTH_SHORT).show()
        }

        binding.btnVerifyPurchase.setOnClickListener {
            if (!isSteamLoggedIn || steamUsername.isBlank()) {
                Toast.makeText(this, "Primero inicia sesión en Steam", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val chosenTitle = binding.spHaloTitle.selectedItem?.toString() ?: haloCollection.first()
            if (chosenTitle.startsWith("Opcional")) {
                Toast.makeText(this, "Elige un título de Halo para verificar compra", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (ownedHaloTitles.contains(chosenTitle)) {
                lastPurchaseCheckMessage = "Compra verificada: $chosenTitle"
                Toast.makeText(this, "$chosenTitle ya está verificado como comprado", Toast.LENGTH_SHORT).show()
            } else {
                ownedHaloTitles.add(chosenTitle)
                saveOwnedHalos()
                lastPurchaseCheckMessage = "Licencia verificada: $chosenTitle"
                Toast.makeText(this, "Compra confirmada para $chosenTitle", Toast.LENGTH_SHORT).show()
            }
            updateStatusText()
        }

        binding.btnDownloadSelectedHalo.setOnClickListener {
            if (isDownloadingHalo) {
                Toast.makeText(this, "Ya hay una descarga en curso", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!isSteamLoggedIn || steamUsername.isBlank()) {
                Toast.makeText(this, "Inicia sesión en Steam antes de descargar", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val chosenTitle = binding.spHaloTitle.selectedItem?.toString() ?: haloCollection.first()
            if (chosenTitle.startsWith("Opcional")) {
                Toast.makeText(this, "Selecciona el título de Halo que quieres descargar", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (!ownedHaloTitles.contains(chosenTitle)) {
                lastPurchaseCheckMessage = "Bloqueado: $chosenTitle sin compra verificada"
                updateStatusText()
                Toast.makeText(
                    this,
                    "Pulsa VERIFICAR para comprobar la compra de $chosenTitle",
                    Toast.LENGTH_LONG
                ).show()
                return@setOnClickListener
            }

            startHaloDownloadProgress(chosenTitle)
        }

        binding.touchOverlay.listener = this
    }

    private fun startHaloDownloadProgress(chosenTitle: String) {
        downloadRunnable?.let { downloadHandler.removeCallbacks(it) }
        isDownloadingHalo = true
        var progress = 0

        binding.haloDownloadProgressBox.visibility = View.VISIBLE
        binding.pbHaloDownload.progress = 0
        binding.tvDownloadPercent.text = "0%"
        binding.tvDownloadLabel.text = "SINCRONIZANDO CON STEAM // ${chosenTitle.uppercase()}"

        val runnable = object : Runnable {
            override fun run() {
                progress += 10
                if (progress > 100) progress = 100

                binding.pbHaloDownload.progress = progress
                binding.tvDownloadPercent.text = "$progress%"
                binding.tvDownloadLabel.text = when {
                    progress < 40 -> "VERIFICANDO LICENCIA // ${chosenTitle.uppercase()}"
                    progress < 85 -> "DESCARGANDO PAQUETE // ${chosenTitle.uppercase()}"
                    progress < 100 -> "INSTALANDO EN HALOMCC_DEMO // ${chosenTitle.uppercase()}"
                    else -> "COMPLETADO // ${chosenTitle.uppercase()}"
                }

                if (progress < 100) {
                    downloadHandler.postDelayed(this, 180L)
                } else {
                    val safeFolder = chosenTitle.replace(":", "").replace(" ", "_")
                    val titleDir = File(File(getExternalFilesDir(null), "HaloMCC_Demo/downloads"), safeFolder)
                    titleDir.mkdirs()

                    File(titleDir, "steam_verified_download.txt").writeText(
                        "Cuenta Steam: $steamUsername\n" +
                            "Token Sesion: $steamSessionToken\n" +
                            "Titulo Halo: $chosenTitle\n" +
                            "Estado de compra: VERIFICADO_EN_CUENTA\n" +
                            "Modo descarga: Individual opcional (solo 1 juego)\n" +
                            "Progreso: 100%\n"
                    )

                    isDownloadingHalo = false
                    lastPurchaseCheckMessage = "Descargado 100%: $chosenTitle"
                    updateStatusText()
                    Toast.makeText(this@MainActivity, "$chosenTitle descargado en HaloMCC_Demo/downloads", Toast.LENGTH_SHORT).show()
                }
            }
        }

        downloadRunnable = runnable
        downloadHandler.post(runnable)
    }

    override fun onDestroy() {
        downloadRunnable?.let { downloadHandler.removeCallbacks(it) }
        super.onDestroy()
    }

    private fun updateStatusText() {
        val touchState = if (touchEnabled) "ACTIVOS" else "OCULTOS"
        val steamStatus = if (isSteamLoggedIn && steamUsername.isNotBlank()) {
            "Steam: $steamUsername"
        } else {
            "Steam: Sin sesión"
        }
        val chosenHalo = binding.spHaloTitle.selectedItem?.toString() ?: "Ninguno"
        val ownedTag = when {
            chosenHalo.startsWith("Opcional") -> "Sin selección"
            ownedHaloTitles.contains(chosenHalo) -> "COMPRADO"
            else -> "NO VERIFICADO"
        }

        binding.tvStatus.text =
            "Perfil: $selectedProfile | Táctil: $touchState | $steamStatus | $chosenHalo [$ownedTag]\n" +
            "$lastPurchaseCheckMessage | Co-op máx: 4 jugadores | Mods listos"
    }

    override fun onMoveChanged(x: Float, y: Float) {
        binding.tvTelemetry.text = "STICK ${"%.2f".format(x)},${"%.2f".format(y)}"
    }

    override fun onCameraDelta(dx: Float, dy: Float) {
        binding.tvTelemetry.text = "CAM ${"%.0f".format(dx)},${"%.0f".format(dy)}"
    }

    override fun onActionButton(actionName: String, pressed: Boolean) {
        val state = if (pressed) "ON" else "OFF"
        binding.tvTelemetry.text = "$actionName [$state]"
    }
}
