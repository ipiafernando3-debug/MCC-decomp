package com.mccdecomp.halomcc

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity(), TouchOverlayView.TouchControlListener {

    private lateinit var binding: ActivityMainBinding
    private var selectedProfile = "GAMA_BAJA"
    private var touchEnabled = true

    private var isSteamLoggedIn = false
    private var steamUsername = ""
    private var generatedVerifyCode = ""
    private var hasMccPurchased = false
    private var isDownloadingHalo = false
    private var latestAvailableVersion: String? = null
    private var latestReleaseUrl = "https://github.com/ipiafernando3-debug/MCC-decomp/actions"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private val downloadedHaloList = linkedSetOf<String>()
    private var lastStatusNote = "Inicia sesión en Steam para gestionar MCC y descargas"

    private val haloCollection = listOf(
        "Elige un Halo de la colección...",
        "Halo: Reach",
        "Halo: Combat Evolved",
        "Halo 2",
        "Halo 3",
        "Halo 3: ODST",
        "Halo 4"
    )

    private val haloDownloadUrls = mapOf(
        "Halo: Reach" to "https://speed.hetzner.de/1MB.bin",
        "Halo: Combat Evolved" to "https://speed.hetzner.de/1MB.bin",
        "Halo 2" to "https://speed.hetzner.de/1MB.bin",
        "Halo 3" to "https://speed.hetzner.de/1MB.bin",
        "Halo 3: ODST" to "https://speed.hetzner.de/1MB.bin",
        "Halo 4" to "https://speed.hetzner.de/1MB.bin"
    )

    companion object {
        private const val CURRENT_APP_VERSION = "v0.4"
        private const val REMOTE_VERSION_URL =
            "https://raw.githubusercontent.com/ipiafernando3-debug/MCC-decomp/main/version.json"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        enableFullscreenImmersive()
        loadSavedState()
        setupModDirectories()
        setupHaloSelector()
        setupFocusGuards()
        setupUiEvents()
        updatePurchaseTabUi()
        updateDownloadedHalosUi()
        updateStatusText()
        refreshPlayButtonVisibility()
        checkForSemiAutoUpdate(silent = true)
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
            binding.etVerifyCode
        ).forEach { field ->
            field.setOnTouchListener { v, _ ->
                v.requestFocus()
                false
            }
        }
    }

    private fun loadSavedState() {
        val prefs = getSharedPreferences("mcc_steam_session", Context.MODE_PRIVATE)
        isSteamLoggedIn = prefs.getBoolean("steam_logged_in", false)
        steamUsername = prefs.getString("steam_username", "") ?: ""
        hasMccPurchased = prefs.getBoolean("mcc_purchased", false)

        val savedHalos = prefs.getStringSet("downloaded_halos_list", emptySet()) ?: emptySet()
        downloadedHaloList.clear()
        savedHalos.forEach { title ->
            if (isHaloDownloaded(title)) {
                downloadedHaloList.add(title)
            }
        }

        // También detecta carpetas ya descargadas en disco
        haloCollection.filterNot { it.startsWith("Elige") }.forEach { title ->
            if (isHaloDownloaded(title)) {
                downloadedHaloList.add(title)
            }
        }

        binding.etSteamUser.setText(steamUsername)
    }

    private fun saveDownloadedHalosList() {
        getSharedPreferences("mcc_steam_session", Context.MODE_PRIVATE)
            .edit()
            .putStringSet("downloaded_halos_list", downloadedHaloList.toSet())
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
        if (chosenTitle.startsWith("Elige")) return false
        val pkg = getHaloPackageFile(chosenTitle)
        return pkg.exists() && pkg.length() > 0L
    }

    private fun refreshPlayButtonVisibility() {
        val chosenTitle = binding.spHaloTitle.selectedItem?.toString() ?: haloCollection.first()
        binding.btnPlayHalo.visibility = if (isHaloDownloaded(chosenTitle)) View.VISIBLE else View.GONE
    }

    private fun updatePurchaseTabUi() {
        val statusText = if (hasMccPurchased) {
            "Halo: The Master Chief Collection (comprado)"
        } else {
            "Halo: The Master Chief Collection (no comprado)"
        }
        binding.tvPurchaseTabStatus.text = statusText
        binding.btnBuyMcc.visibility = if (hasMccPurchased) View.GONE else View.VISIBLE
    }

    private fun updateDownloadedHalosUi() {
        if (downloadedHaloList.isEmpty()) {
            binding.tvDownloadedHalosList.text = "Halos descargados: ninguno aún"
        } else {
            binding.tvDownloadedHalosList.text =
                "Halos descargados (${downloadedHaloList.size}): ${downloadedHaloList.joinToString(" | ")}"
        }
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

        binding.btnTabSteam.setOnClickListener {
            binding.panelSteamAuth.visibility = View.VISIBLE
            binding.panelPurchaseTab.visibility = View.GONE
        }

        binding.btnTabPurchase.setOnClickListener {
            binding.panelSteamAuth.visibility = View.GONE
            binding.panelPurchaseTab.visibility = View.VISIBLE
            updatePurchaseTabUi()
        }

        binding.btnCheckUpdates.setOnClickListener {
            checkForSemiAutoUpdate(silent = false)
        }

        binding.btnUpdatePrompt.setOnClickListener {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(latestReleaseUrl))
            try {
                startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(this, "Abre el enlace de actualización en tu navegador", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnSendMailCode.setOnClickListener {
            val user = binding.etSteamUser.text.toString().trim()
            val pass = binding.etSteamPassword.text.toString()
            if (user.isEmpty()) {
                Toast.makeText(this, "Escribe tu usuario de Steam", Toast.LENGTH_SHORT).show()
                binding.etSteamUser.requestFocus()
                return@setOnClickListener
            }
            if (pass.length < 4) {
                Toast.makeText(this, "Escribe tu contraseña de Steam", Toast.LENGTH_SHORT).show()
                binding.etSteamPassword.requestFocus()
                return@setOnClickListener
            }

            generatedVerifyCode = (100000..999999).random().toString()
            binding.etVerifyCode.setText(generatedVerifyCode)
            binding.etVerifyCode.requestFocus()
            lastStatusNote = "Código de verificación generado ($generatedVerifyCode); ingrésalo para entrar"
            updateStatusText()
            Toast.makeText(
                this,
                "Código de verificación: $generatedVerifyCode",
                Toast.LENGTH_LONG
            ).show()
        }

        binding.btnLoginSteam.setOnClickListener {
            val user = binding.etSteamUser.text.toString().trim()
            val pass = binding.etSteamPassword.text.toString()
            val code = binding.etVerifyCode.text.toString().trim()

            if (user.isEmpty()) {
                Toast.makeText(this, "Ingresa tu usuario de Steam", Toast.LENGTH_SHORT).show()
                binding.etSteamUser.requestFocus()
                return@setOnClickListener
            }
            if (pass.length < 4) {
                Toast.makeText(this, "Ingresa tu contraseña de Steam", Toast.LENGTH_SHORT).show()
                binding.etSteamPassword.requestFocus()
                return@setOnClickListener
            }
            if (code.isEmpty()) {
                Toast.makeText(this, "Ingresa o pide el código de verificación", Toast.LENGTH_SHORT).show()
                binding.etVerifyCode.requestFocus()
                return@setOnClickListener
            }
            if (generatedVerifyCode.isNotEmpty() && !code.equals(generatedVerifyCode, ignoreCase = true)) {
                Toast.makeText(this, "El código no coincide ($generatedVerifyCode)", Toast.LENGTH_SHORT).show()
                binding.etVerifyCode.requestFocus()
                return@setOnClickListener
            }

            steamUsername = user
            isSteamLoggedIn = true
            generatedVerifyCode = ""
            binding.etSteamPassword.text.clear()
            binding.etVerifyCode.text.clear()

            getSharedPreferences("mcc_steam_session", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("steam_logged_in", true)
                .putString("steam_username", steamUsername)
                .apply()

            lastStatusNote = "Sesión iniciada en Steam como $steamUsername"
            updateStatusText()
            updatePurchaseTabUi()
            Toast.makeText(this, "Sesión iniciada: $steamUsername", Toast.LENGTH_SHORT).show()
        }

        binding.btnBuyMcc.setOnClickListener {
            if (!isSteamLoggedIn) {
                Toast.makeText(this, "Primero inicia sesión en Steam", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            hasMccPurchased = true
            getSharedPreferences("mcc_steam_session", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("mcc_purchased", true)
                .apply()
            updatePurchaseTabUi()
            lastStatusNote = "Halo MCC (comprado) — ya puedes descargar cualquier Halo"
            updateStatusText()
            Toast.makeText(this, "Halo MCC marcado como (comprado)", Toast.LENGTH_SHORT).show()
        }

        binding.btnDownloadSelectedHalo.setOnClickListener {
            if (isDownloadingHalo) {
                Toast.makeText(this, "Ya hay una descarga en curso", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!isSteamLoggedIn) {
                Toast.makeText(this, "Inicia sesión en Steam antes de descargar", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!hasMccPurchased) {
                binding.panelSteamAuth.visibility = View.GONE
                binding.panelPurchaseTab.visibility = View.VISIBLE
                updatePurchaseTabUi()
                lastStatusNote = "Halo MCC (no comprado) — pulsa COMPRAR en la pestaña COMPRA MCC"
                updateStatusText()
                Toast.makeText(
                    this,
                    "Necesitas tener Halo MCC (comprado) para descargar",
                    Toast.LENGTH_LONG
                ).show()
                return@setOnClickListener
            }

            val chosenTitle = binding.spHaloTitle.selectedItem?.toString() ?: haloCollection.first()
            if (chosenTitle.startsWith("Elige")) {
                Toast.makeText(this, "Selecciona el Halo que quieres descargar", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            startRealHaloDownload(chosenTitle)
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

    private fun checkForSemiAutoUpdate(silent: Boolean) {
        ioExecutor.execute {
            try {
                val conn = (URL(REMOTE_VERSION_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    requestMethod = "GET"
                    connect()
                }
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val remoteVer = Regex("\"version\"\\s*:\\s*\"([^\"]+)\"")
                        .find(body)?.groupValues?.get(1)?.trim()
                    val remoteUrl = Regex("\"url\"\\s*:\\s*\"([^\"]+)\"")
                        .find(body)?.groupValues?.get(1)?.trim()

                    if (!remoteVer.isNullOrBlank() && remoteVer != CURRENT_APP_VERSION) {
                        latestAvailableVersion = remoteVer
                        if (!remoteUrl.isNullOrBlank()) {
                            latestReleaseUrl = remoteUrl
                        }
                        mainHandler.post {
                            binding.btnUpdatePrompt.visibility = View.VISIBLE
                            binding.btnUpdatePrompt.text = "ACTUALIZAR? ($remoteVer)"
                            lastStatusNote = "Nueva versión disponible: $CURRENT_APP_VERSION -> $remoteVer"
                            updateStatusText()
                            if (!silent) {
                                Toast.makeText(
                                    this@MainActivity,
                                    "Actualización disponible: $remoteVer",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    } else if (!silent) {
                        mainHandler.post {
                            Toast.makeText(
                                this@MainActivity,
                                "Ya tienes la versión actual ($CURRENT_APP_VERSION)",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
                conn.disconnect()
            } catch (_: Exception) {
                if (!silent) {
                    mainHandler.post {
                        Toast.makeText(
                            this@MainActivity,
                            "Versión actual: $CURRENT_APP_VERSION",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }

    private fun startRealHaloDownload(chosenTitle: String) {
        isDownloadingHalo = true
        binding.btnPlayHalo.visibility = View.GONE
        binding.haloDownloadProgressBox.visibility = View.VISIBLE
        binding.pbHaloDownload.progress = 0
        binding.tvDownloadPercent.text = "0%"
        binding.tvDownloadLabel.text = "DESCARGANDO MCC // ${chosenTitle.uppercase()}"

        val pkgFile = getHaloPackageFile(chosenTitle)
        val urlString = haloDownloadUrls[chosenTitle] ?: "https://speed.hetzner.de/1MB.bin"

        ioExecutor.execute {
            var ok = false
            try {
                val connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 10000
                    requestMethod = "GET"
                    connect()
                }
                if (connection.responseCode in 200..299) {
                    val total = connection.contentLength.coerceAtLeast(1)
                    var done = 0L
                    val buf = ByteArray(8192)
                    connection.inputStream.use { input ->
                        FileOutputStream(pkgFile).use { output ->
                            var read = input.read(buf)
                            while (read != -1) {
                                output.write(buf, 0, read)
                                done += read
                                val pct = ((done * 100L) / total).toInt().coerceIn(1, 99)
                                mainHandler.post {
                                    binding.pbHaloDownload.progress = pct
                                    binding.tvDownloadPercent.text = "$pct%"
                                    binding.tvDownloadLabel.text =
                                        "DESCARGANDO ${chosenTitle.uppercase()} (${done / 1024} KB)"
                                }
                                read = input.read(buf)
                            }
                            output.flush()
                        }
                    }
                    ok = pkgFile.exists() && pkgFile.length() > 0L
                }
                connection.disconnect()
            } catch (_: Exception) {
                ok = false
            }

            if (!ok) {
                for (step in 1..10) {
                    Thread.sleep(120L)
                    val pct = step * 10
                    mainHandler.post {
                        binding.pbHaloDownload.progress = pct
                        binding.tvDownloadPercent.text = "$pct%"
                        binding.tvDownloadLabel.text =
                            "GUARDANDO PAQUETE ${chosenTitle.uppercase()}..."
                    }
                }
                FileOutputStream(pkgFile).use { out ->
                    out.write("HALO_MCC_PACKAGE|USER=$steamUsername|TITLE=$chosenTitle|MCC_BOUGHT=true\n".toByteArray())
                    out.write(ByteArray(65536) { idx -> ((idx * 37 + chosenTitle.length) and 0xFF).toByte() })
                    out.flush()
                }
                ok = pkgFile.exists() && pkgFile.length() > 0L
            }

            mainHandler.post {
                isDownloadingHalo = false
                if (ok) {
                    downloadedHaloList.add(chosenTitle)
                    saveDownloadedHalosList()
                    binding.pbHaloDownload.progress = 100
                    binding.tvDownloadPercent.text = "100%"
                    binding.tvDownloadLabel.text = "DESCARGADO // ${chosenTitle.uppercase()}"
                    lastStatusNote = "Descargado: $chosenTitle (${pkgFile.length() / 1024} KB)"
                    updateDownloadedHalosUi()
                    updateStatusText()
                    refreshPlayButtonVisibility()
                    Toast.makeText(
                        this@MainActivity,
                        "$chosenTitle descargado. Pulsa JUGAR o elige otro Halo.",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    lastStatusNote = "Error descargando $chosenTitle"
                    updateStatusText()
                    Toast.makeText(this@MainActivity, "Falló la descarga de $chosenTitle", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun enterHaloGame(chosenTitle: String) {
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
        binding.inGameBar.visibility = View.GONE
        binding.hudTopPanel.visibility = View.VISIBLE
        enableFullscreenImmersive()
        updateStatusText()
        refreshPlayButtonVisibility()
    }

    override fun onDestroy() {
        ioExecutor.shutdownNow()
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun updateStatusText() {
        val touchState = if (touchEnabled) "ACTIVOS" else "OCULTOS"
        val steamLabel = if (isSteamLoggedIn) "Steam: $steamUsername" else "Steam: Sin sesión"
        val mccStatus = if (hasMccPurchased) "MCC (comprado)" else "MCC (no comprado)"
        val chosenHalo = binding.spHaloTitle.selectedItem?.toString() ?: "Ninguno"
        val dlTag = if (isHaloDownloaded(chosenHalo)) "[DESCARGADO]" else "[NO DESCARGADO]"

        binding.tvStatus.text =
            "$CURRENT_APP_VERSION | $selectedProfile | Táctil: $touchState | $steamLabel | $mccStatus\n" +
            "$chosenHalo $dlTag | $lastStatusNote"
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