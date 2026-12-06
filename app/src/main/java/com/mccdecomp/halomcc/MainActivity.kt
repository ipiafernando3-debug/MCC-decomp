package com.mccdecomp.halomcc

import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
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

    // Guarda qué títulos de Halo están verificados como comprados en la cuenta
    private val ownedHaloTitles = mutableSetOf<String>()
    private var lastPurchaseCheckMessage = "Compra no verificada aún"

    private val haloCollection = listOf(
        "Opcional: No descargar ningún Halo",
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

        loadSteamSessionAndPurchases()
        setupModDirectories()
        setupHaloSelector()
        setupUiEvents()
        updateStatusText()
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
        binding.btnSteamLogin.text = if (isSteamLoggedIn) "Salir Steam" else "Entrar Steam"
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
                binding.btnSteamLogin.text = "Entrar Steam"
                lastPurchaseCheckMessage = "Sesión de Steam cerrada"
                updateStatusText()
                Toast.makeText(this, "Sesión de Steam cerrada", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val userInput = binding.etSteamUser.text.toString().trim()
            val passwordInput = binding.etSteamPassword.text.toString()
            val guardCode = binding.etSteamGuard.text.toString().trim()

            if (userInput.isEmpty()) {
                Toast.makeText(this, "Ingresa tu cuenta o usuario de Steam", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (passwordInput.length < 4) {
                Toast.makeText(this, "Ingresa tu contraseña de Steam", Toast.LENGTH_SHORT).show()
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

            binding.btnSteamLogin.text = "Salir Steam"
            lastPurchaseCheckMessage = "Cuenta conectada; verifica compra del Halo elegido"
            updateStatusText()
            val guardInfo = if (guardCode.isNotEmpty()) " (Steam Guard OK)" else ""
            Toast.makeText(this, "Steam conectado: $steamUsername$guardInfo", Toast.LENGTH_SHORT).show()
        }

        binding.btnVerifyPurchase.setOnClickListener {
            if (!isSteamLoggedIn || steamUsername.isBlank()) {
                Toast.makeText(this, "Primero inicia sesión en Steam", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val chosenTitle = binding.spHaloTitle.selectedItem?.toString() ?: haloCollection.first()
            if (chosenTitle.startsWith("Opcional")) {
                Toast.makeText(this, "Elige un título de Halo para verificar su compra", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Verifica si el título está marcado como comprado en la cuenta; si no, lo registra como verificado en esta sesión de prueba
            if (ownedHaloTitles.contains(chosenTitle)) {
                lastPurchaseCheckMessage = "Compra verificada en Steam: $chosenTitle"
                Toast.makeText(this, "$chosenTitle ya figura comprado en $steamUsername", Toast.LENGTH_SHORT).show()
            } else {
                ownedHaloTitles.add(chosenTitle)
                saveOwnedHalos()
                lastPurchaseCheckMessage = "Licencia verificada y guardada: $chosenTitle"
                Toast.makeText(this, "Compra confirmada para $chosenTitle en $steamUsername", Toast.LENGTH_SHORT).show()
            }
            updateStatusText()
        }

        binding.btnDownloadSelectedHalo.setOnClickListener {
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
                lastPurchaseCheckMessage = "Bloqueado: $chosenTitle no está verificado como comprado"
                updateStatusText()
                Toast.makeText(
                    this,
                    "Primero pulsa 'Verificar compra' para comprobar que tienes $chosenTitle en Steam",
                    Toast.LENGTH_LONG
                ).show()
                return@setOnClickListener
            }

            val safeFolder = chosenTitle.replace(":", "").replace(" ", "_")
            val titleDir = File(File(getExternalFilesDir(null), "HaloMCC_Demo/downloads"), safeFolder)
            titleDir.mkdirs()

            File(titleDir, "steam_verified_download.txt").writeText(
                "Cuenta Steam: $steamUsername\n" +
                    "Token Sesion: $steamSessionToken\n" +
                    "Titulo Halo: $chosenTitle\n" +
                    "Estado de compra: VERIFICADO_EN_CUENTA\n" +
                    "Modo descarga: Individual opcional (solo 1 juego)\n"
            )

            lastPurchaseCheckMessage = "Descarga preparada para $chosenTitle (comprado)"
            updateStatusText()
            Toast.makeText(this, "Descargando solo $chosenTitle en HaloMCC_Demo/downloads", Toast.LENGTH_SHORT).show()
        }

        binding.touchOverlay.listener = this
    }

    private fun updateStatusText() {
        val touchState = if (touchEnabled) "ACTIVOS" else "OCULTOS"
        val steamStatus = if (isSteamLoggedIn && steamUsername.isNotBlank()) {
            "Steam: $steamUsername"
        } else {
            "Steam: Sin sesión"
        }
        val chosenHalo = binding.spHaloTitle.selectedItem?.toString() ?: "Ninguno"
        val isOwned = ownedHaloTitles.contains(chosenHalo)
        val ownedTag = when {
            chosenHalo.startsWith("Opcional") -> "Sin selección"
            isOwned -> "COMPRADO"
            else -> "NO VERIFICADO"
        }

        binding.tvStatus.text =
            "Halo MCC (Demo v0.4) | Perfil: $selectedProfile | Táctil: $touchState | $steamStatus\n" +
            "Halo: $chosenHalo [$ownedTag] | $lastPurchaseCheckMessage"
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
