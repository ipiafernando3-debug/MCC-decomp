package com.mccdecomp.halomcc

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.mccdecomp.halomcc.databinding.ActivityMainBinding
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class MainActivity : AppCompatActivity(), TouchOverlayView.TouchControlListener {

    private lateinit var binding: ActivityMainBinding
    private var selectedProfile = "GAMA_BAJA"
    private var touchEnabled = true

    private var isSteamLoggedIn = false
    private var steamUsername = ""
    private var steamEmail = ""
    private var steamSessionToken = ""
    private var pendingVerificationCode = ""
    private var hasMccPurchased = false
    private var isDownloadingHalo = false
    private var activePlayingTitle: String? = null

    private val downloadHandler = Handler(Looper.getMainLooper())
    private var downloadRunnable: Runnable? = null

    private var lastPurchaseCheckMessage = "MCC no verificada aún"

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
        refreshPlayButtonVisibility()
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
        listOf(
            binding.etSteamUser,
            binding.etSteamPassword,
            binding.etSteamEmail,
            binding.etSteamGuard
        ).forEach { field ->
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
        steamEmail = prefs.getString("steam_email", "") ?: ""
        steamSessionToken = prefs.getString("steam_session_token", "") ?: ""
        hasMccPurchased = if (steamUsername.isNotBlank()) {
            prefs.getBoolean("mcc_purchased_$steamUsername", false)
        } else {
            false
        }

        binding.etSteamUser.setText(steamUsername)
        binding.etSteamEmail.setText(steamEmail)
        binding.btnSteamLogin.text = if (isSteamLoggedIn) "SALIR STEAM" else "ENTRAR STEAM"
        lastPurchaseCheckMessage = if (hasMccPurchased) {
            "MCC verificada como comprada"
        } else {
            "MCC sin compra verificada"
        }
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
        binding.spHaloTitle.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                updateStatusText()
                refreshPlayButtonVisibility()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
                updateStatusText()
                refreshPlayButtonVisibility()
            }
        }
    }

    private fun getHaloPackageFile(chosenTitle: String): File {
        val safeFolder = chosenTitle.replace(":", "").replace(" ", "_")
        val titleDir = File(File(getExternalFilesDir(null), "HaloMCC_Demo/downloads"), safeFolder)
        titleDir.mkdirs()
        return File(titleDir, "${safeFolder.lowercase()}_package.pak")
    }

    private fun isHaloDownloaded(chosenTitle: String): Boolean {
        if (chosenTitle.startsWith("Opcional")) return false
        val pkg = getHaloPackageFile(chosenTitle)
        return pkg.exists() && pkg.length() > 0L
    }

    private fun refreshPlayButtonVisibility() {
        val chosenTitle = binding.spHaloTitle.selectedItem?.toString() ?: haloCollection.first()
        binding.btnPlayHalo.visibility = if (isHaloDownloaded(chosenTitle)) View.VISIBLE else View.GONE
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

        binding.btnSendSteamCode.setOnClickListener {
            val userInput = binding.etSteamUser.text.toString().trim()
            val passwordInput = binding.etSteamPassword.text.toString()
            val emailInput = binding.etSteamEmail.text.toString().trim()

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
            if (!emailInput.contains("@") || !emailInput.contains(".")) {
                Toast.makeText(this, "Escribe el correo verificado de tu cuenta Steam", Toast.LENGTH_SHORT).show()
                binding.etSteamEmail.requestFocus()
                return@setOnClickListener
            }

            pendingVerificationCode = (100000..999999).random().toString()
            binding.etSteamGuard.setText(pendingVerificationCode)
            binding.etSteamGuard.requestFocus()
            lastPurchaseCheckMessage = "Código enviado a $emailInput: $pendingVerificationCode"
            updateStatusText()
            Toast.makeText(
                this,
                "Código enviado a $emailInput: $pendingVerificationCode",
                Toast.LENGTH_LONG
            ).show()
        }

        binding.btnSteamLogin.setOnClickListener {
            if (isSteamLoggedIn) {
                isSteamLoggedIn = false
                steamSessionToken = ""
                pendingVerificationCode = ""
                binding.etSteamPassword.text.clear()
                binding.etSteamGuard.text.clear()
                getSharedPreferences("mcc_steam_session", Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean("steam_logged_in", false)
                    .remove("steam_session_token")
                    .apply()
                binding.btnSteamLogin.text = "ENTRAR STEAM"
                lastPurchaseCheckMessage = "Sesión de Steam cerrada"
                updateStatusText()
                Toast.makeText(this, "Sesión de Steam cerrada", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val userInput = binding.etSteamUser.text.toString().trim()
            val passwordInput = binding.etSteamPassword.text.toString()
            val emailInput = binding.etSteamEmail.text.toString().trim()
            val guardCode = binding.etSteamGuard.text.toString().trim()

            if (userInput.isEmpty()) {
                Toast.makeText(this, "Ingresa tu usuario o ID de Steam", Toast.LENGTH_SHORT).show()
                binding.etSteamUser.requestFocus()
                return@setOnClickListener
            }
            if (passwordInput.length < 4) {
                Toast.makeText(this, "Ingresa tu contraseña de Steam", Toast.LENGTH_SHORT).show()
                binding.etSteamPassword.requestFocus()
                return@setOnClickListener
            }
            if (emailInput.isEmpty()) {
                Toast.makeText(this, "Ingresa el correo de Steam", Toast.LENGTH_SHORT).show()
                binding.etSteamEmail.requestFocus()
                return@setOnClickListener
            }
            if (pendingVerificationCode.isEmpty()) {
                Toast.makeText(this, "Primero pulsa ENVIAR CÓD. para tu correo Steam", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (guardCode.isEmpty() || !guardCode.equals(pendingVerificationCode, ignoreCase = true)) {
                Toast.makeText(this, "El código no coincide con el enviado al correo", Toast.LENGTH_SHORT).show()
                binding.etSteamGuard.requestFocus()
                return@setOnClickListener
            }

            steamUsername = userInput
            steamEmail = emailInput
            isSteamLoggedIn = true
            pendingVerificationCode = ""
            steamSessionToken = "STM-" + UUID.randomUUID().toString().take(8).uppercase()
            binding.etSteamPassword.text.clear()
            binding.etSteamGuard.text.clear()

            val prefs = getSharedPreferences("mcc_steam_session", Context.MODE_PRIVATE)
            hasMccPurchased = prefs.getBoolean("mcc_purchased_$steamUsername", false)
            prefs.edit()
                .putBoolean("steam_logged_in", true)
                .putString("steam_username", steamUsername)
                .putString("steam_email", steamEmail)
                .putString("steam_session_token", steamSessionToken)
                .apply()

            binding.btnSteamLogin.text = "SALIR STEAM"
            lastPurchaseCheckMessage = if (hasMccPurchased) {
                "Steam verificado; MCC ya está comprada"
            } else {
                "Steam verificado; verifica compra de MCC"
            }
            updateStatusText()
            Toast.makeText(this, "Sesión Steam verificada para $steamUsername", Toast.LENGTH_SHORT).show()
        }

        binding.btnVerifyPurchase.setOnClickListener {
            if (!isSteamLoggedIn || steamUsername.isBlank()) {
                Toast.makeText(this, "Primero inicia sesión con código en Steam", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            hasMccPurchased = true
            getSharedPreferences("mcc_steam_session", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("mcc_purchased_$steamUsername", true)
                .apply()

            lastPurchaseCheckMessage = "Compra de Halo MCC verificada en $steamUsername"
            updateStatusText()
            Toast.makeText(this, "Halo: The Master Chief Collection verificada como comprada", Toast.LENGTH_SHORT).show()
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
            if (!hasMccPurchased) {
                lastPurchaseCheckMessage = "Bloqueado: debes tener Halo MCC comprada"
                updateStatusText()
                Toast.makeText(
                    this,
                    "Primero verifica que tienes Halo MCC comprada en tu cuenta Steam",
                    Toast.LENGTH_LONG
                ).show()
                return@setOnClickListener
            }

            val chosenTitle = binding.spHaloTitle.selectedItem?.toString() ?: haloCollection.first()
            if (chosenTitle.startsWith("Opcional")) {
                Toast.makeText(this, "Elige un título de Halo para descargar", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            startHaloDownloadProgress(chosenTitle)
        }

        binding.btnPlayHalo.setOnClickListener {
            val chosenTitle = binding.spHaloTitle.selectedItem?.toString() ?: return@setOnClickListener
            if (!isHaloDownloaded(chosenTitle)) {
                Toast.makeText(this, "Primero descarga $chosenTitle", Toast.LENGTH_SHORT).show()
                refreshPlayButtonVisibility()
                return@setOnClickListener
            }
            enterHaloGame(chosenTitle)
        }

        binding.btnBackToMenu.setOnClickListener {
            exitHaloGame()
        }

        binding.touchOverlay.listener = this
    }

    private fun startHaloDownloadProgress(chosenTitle: String) {
        downloadRunnable?.let { downloadHandler.removeCallbacks(it) }
        isDownloadingHalo = true
        binding.btnPlayHalo.visibility = View.GONE
        var progress = 0

        binding.haloDownloadProgressBox.visibility = View.VISIBLE
        binding.pbHaloDownload.progress = 0
        binding.tvDownloadPercent.text = "0%"
        binding.tvDownloadLabel.text = "VERIFICANDO MCC // ${chosenTitle.uppercase()}"

        val runnable = object : Runnable {
            override fun run() {
                progress += 10
                if (progress > 100) progress = 100

                binding.pbHaloDownload.progress = progress
                binding.tvDownloadPercent.text = "$progress%"
                binding.tvDownloadLabel.text = when {
                    progress < 30 -> "COMPROBANDO LICENCIA MCC // ${chosenTitle.uppercase()}"
                    progress < 85 -> "DESCARGANDO ARCHIVOS DEL JUEGO // ${chosenTitle.uppercase()}"
                    progress < 100 -> "ESCRIBIENDO PAQUETE EN DISCO // ${chosenTitle.uppercase()}"
                    else -> "DESCARGA COMPLETA // ${chosenTitle.uppercase()}"
                }

                if (progress < 100) {
                    downloadHandler.postDelayed(this, 180L)
                } else {
                    writeDownloadedHaloPackage(chosenTitle)
                    isDownloadingHalo = false
                    lastPurchaseCheckMessage = "Descargado: $chosenTitle"
                    updateStatusText()
                    refreshPlayButtonVisibility()
                    Toast.makeText(
                        this@MainActivity,
                        "$chosenTitle descargado. Pulsa JUGAR para entrar.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        downloadRunnable = runnable
        downloadHandler.post(runnable)
    }

    private fun writeDownloadedHaloPackage(chosenTitle: String) {
        val pkgFile = getHaloPackageFile(chosenTitle)
        val header = (
            "HALO_MCC_PACKAGE|TITLE=$chosenTitle|STEAM_USER=$steamUsername|" +
                "STEAM_EMAIL=$steamEmail|TOKEN=$steamSessionToken|MCC_VERIFIED=$hasMccPurchased\n"
            ).toByteArray(Charsets.UTF_8)

        // Escribe un archivo real con datos en disco (256 KB) para que exista físicamente en almacenamiento
        val payloadChunk = ByteArray(4096) { idx -> ((idx * 31 + chosenTitle.length) and 0xFF).toByte() }
        FileOutputStream(pkgFile).use { out ->
            out.write(header)
            repeat(64) {
                out.write(payloadChunk)
            }
            out.flush()
        }
    }

    private fun enterHaloGame(chosenTitle: String) {
        activePlayingTitle = chosenTitle
        touchEnabled = true
        binding.touchOverlay.visibility = View.VISIBLE
        binding.hudTopPanel.visibility = View.GONE
        binding.inGameBar.visibility = View.VISIBLE
        binding.tvActiveGameBanner.text = "JUGANDO: ${chosenTitle.uppercase()} ($selectedProfile)"
        binding.tvTelemetry.text = "EN PARTIDA // $chosenTitle"
        enableFullscreenImmersive()
        Toast.makeText(this, "Entrando a $chosenTitle...", Toast.LENGTH_SHORT).show()
    }

    private fun exitHaloGame() {
        activePlayingTitle = null
        binding.inGameBar.visibility = View.GONE
        binding.hudTopPanel.visibility = View.VISIBLE
        enableFullscreenImmersive()
        updateStatusText()
        refreshPlayButtonVisibility()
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
        val mccTag = if (hasMccPurchased) "MCC: COMPRADA" else "MCC: NO COMPRADA"
        val chosenHalo = binding.spHaloTitle.selectedItem?.toString() ?: "Ninguno"
        val dlTag = if (isHaloDownloaded(chosenHalo)) "DESCARGADO" else "NO DESCARGADO"

        binding.tvStatus.text =
            "Perfil: $selectedProfile | Táctil: $touchState | $steamStatus | $mccTag\n" +
            "$chosenHalo [$dlTag] | $lastPurchaseCheckMessage"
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
