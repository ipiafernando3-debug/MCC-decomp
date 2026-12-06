package com.mccdecomp.halomcc

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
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
import java.util.UUID

class MainActivity : AppCompatActivity(), TouchOverlayView.TouchControlListener {

    private lateinit var binding: ActivityMainBinding
    private var selectedProfile = "GAMA_BAJA"
    private var touchEnabled = true

    private var isSteamLoggedIn = false
    private var steamSessionId = ""
    private var hasMccPurchased = false
    private var isDownloadingHalo = false
    private var activePlayingTitle: String? = null

    private val downloadHandler = Handler(Looper.getMainLooper())
    private var downloadRunnable: Runnable? = null

    private var lastStatusNote = "Pulsa STEAM para abrir el navegador o usa QR STEAM"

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
        loadSteamState()
        setupModDirectories()
        setupHaloSelector()
        generateQrCodeBitmap()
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

    private fun loadSteamState() {
        val prefs = getSharedPreferences("mcc_steam_session", Context.MODE_PRIVATE)
        isSteamLoggedIn = prefs.getBoolean("steam_logged_in", false)
        steamSessionId = prefs.getString("steam_session_id", "") ?: ""
        hasMccPurchased = prefs.getBoolean("mcc_purchased", false)

        if (steamSessionId.isBlank()) {
            steamSessionId = "STM-QR-" + UUID.randomUUID().toString().take(6).uppercase()
            prefs.edit().putString("steam_session_id", steamSessionId).apply()
        }

        binding.btnConfirmSteamSession.text = if (isSteamLoggedIn) "CERRAR STEAM" else "SESIÓN LISTA"
        lastStatusNote = when {
            isSteamLoggedIn && hasMccPurchased -> "Sesión Steam activa y MCC comprada"
            isSteamLoggedIn -> "Sesión Steam activa; verifica MCC"
            else -> "Pulsa STEAM para ir al navegador o usa QR STEAM"
        }
    }

    private fun generateQrCodeBitmap() {
        val matrixSize = 21
        val qrSeed = "STEAM_LOGIN|$steamSessionId|HALO_MCC"
        val bitmap = Bitmap.createBitmap(matrixSize, matrixSize, Bitmap.Config.RGB_565)

        for (y in 0 until matrixSize) {
            for (x in 0 until matrixSize) {
                val isFinderCorner =
                    (x < 6 && y < 6) ||
                        (x >= matrixSize - 6 && y < 6) ||
                        (x < 6 && y >= matrixSize - 6)

                val darkCell = if (isFinderCorner) {
                    val border = x == 0 || y == 0 || x == 5 || y == 5 ||
                        x == matrixSize - 6 || x == matrixSize - 1 ||
                        y == matrixSize - 6 || y == matrixSize - 1
                    val center = (x in 2..3 && y in 2..3) ||
                        (x in (matrixSize - 4)..(matrixSize - 3) && y in 2..3) ||
                        (x in 2..3 && y in (matrixSize - 4)..(matrixSize - 3))
                    border || center
                } else {
                    val hash = (x * 73856093) xor (y * 19349663) xor qrSeed.hashCode()
                    (hash and 1) == 0
                }

                bitmap.setPixel(x, y, if (darkCell) Color.BLACK else Color.WHITE)
            }
        }

        val scaled = Bitmap.createScaledBitmap(bitmap, 220, 220, false)
        binding.ivSteamQrMatrix.setImageBitmap(scaled)
        binding.tvQrSessionCode.text = "QR STEAM: $steamSessionId"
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

        binding.btnOpenSteamBrowser.setOnClickListener {
            val steamLoginUri = Uri.parse("https://steamcommunity.com/login/home/")
            val browserIntent = Intent(Intent.ACTION_VIEW, steamLoginUri)
            try {
                startActivity(browserIntent)
                lastStatusNote = "Navegador abierto en Steam; al iniciar sesión pulsa SESIÓN LISTA"
                updateStatusText()
            } catch (_: Exception) {
                Toast.makeText(this, "No se pudo abrir el navegador", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnToggleQr.setOnClickListener {
            val showQr = binding.steamQrPanel.visibility != View.VISIBLE
            binding.steamQrPanel.visibility = if (showQr) View.VISIBLE else View.GONE
            if (showQr) {
                generateQrCodeBitmap()
                lastStatusNote = "QR de Steam mostrado ($steamSessionId)"
                updateStatusText()
            }
        }

        binding.btnRefreshQr.setOnClickListener {
            steamSessionId = "STM-QR-" + UUID.randomUUID().toString().take(6).uppercase()
            getSharedPreferences("mcc_steam_session", Context.MODE_PRIVATE)
                .edit()
                .putString("steam_session_id", steamSessionId)
                .apply()
            generateQrCodeBitmap()
            lastStatusNote = "Nuevo QR generado: $steamSessionId"
            updateStatusText()
            Toast.makeText(this, "Nuevo código QR generado", Toast.LENGTH_SHORT).show()
        }

        binding.btnConfirmSteamSession.setOnClickListener {
            if (isSteamLoggedIn) {
                isSteamLoggedIn = false
                getSharedPreferences("mcc_steam_session", Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean("steam_logged_in", false)
                    .apply()
                binding.btnConfirmSteamSession.text = "SESIÓN LISTA"
                lastStatusNote = "Sesión de Steam cerrada"
                updateStatusText()
                Toast.makeText(this, "Sesión de Steam cerrada", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            isSteamLoggedIn = true
            binding.steamQrPanel.visibility = View.GONE
            getSharedPreferences("mcc_steam_session", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("steam_logged_in", true)
                .putString("steam_session_id", steamSessionId)
                .apply()
            binding.btnConfirmSteamSession.text = "CERRAR STEAM"
            lastStatusNote = if (hasMccPurchased) {
                "Steam conectado ($steamSessionId); ya puedes descargar un Halo"
            } else {
                "Steam conectado ($steamSessionId); pulsa VERIF. MCC"
            }
            updateStatusText()
            Toast.makeText(this, "Sesión de Steam iniciada", Toast.LENGTH_SHORT).show()
        }

        binding.btnVerifyMcc.setOnClickListener {
            if (!isSteamLoggedIn) {
                Toast.makeText(this, "Primero inicia sesión con STEAM o QR STEAM", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            hasMccPurchased = true
            getSharedPreferences("mcc_steam_session", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("mcc_purchased", true)
                .apply()

            lastStatusNote = "Halo MCC verificada como comprada"
            updateStatusText()
            Toast.makeText(this, "Compra de Halo MCC verificada", Toast.LENGTH_SHORT).show()
        }

        binding.btnDownloadSelectedHalo.setOnClickListener {
            if (isDownloadingHalo) {
                Toast.makeText(this, "Ya hay una descarga en curso", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!isSteamLoggedIn) {
                Toast.makeText(this, "Primero inicia sesión en Steam", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!hasMccPurchased) {
                lastStatusNote = "Bloqueado: primero verifica la compra de Halo MCC"
                updateStatusText()
                Toast.makeText(
                    this,
                    "Primero pulsa VERIF. MCC para confirmar que tienes Halo MCC comprada",
                    Toast.LENGTH_LONG
                ).show()
                return@setOnClickListener
            }

            val chosenTitle = binding.spHaloTitle.selectedItem?.toString() ?: haloCollection.first()
            if (chosenTitle.startsWith("Opcional")) {
                Toast.makeText(this, "Elige el título de Halo que quieres descargar", Toast.LENGTH_SHORT).show()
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
                    lastStatusNote = "Descargado: $chosenTitle"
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
            "HALO_MCC_PACKAGE|TITLE=$chosenTitle|SESSION=$steamSessionId|MCC_VERIFIED=$hasMccPurchased\n"
            ).toByteArray(Charsets.UTF_8)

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
        val steamStatus = if (isSteamLoggedIn) "Steam: CONECTADO" else "Steam: DESCONECTADO"
        val mccTag = if (hasMccPurchased) "MCC: COMPRADA" else "MCC: NO VERIFICADA"
        val chosenHalo = binding.spHaloTitle.selectedItem?.toString() ?: "Ninguno"
        val dlTag = if (isHaloDownloaded(chosenHalo)) "DESCARGADO" else "NO DESCARGADO"

        binding.tvStatus.text =
            "Perfil: $selectedProfile | Táctil: $touchState | $steamStatus | $mccTag\n" +
            "$chosenHalo [$dlTag] | $lastStatusNote"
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
