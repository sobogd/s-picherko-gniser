package dev.sobogd.picherogniser

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.content.Intent
import android.net.Uri

class SettingsActivity : Activity() {

    private lateinit var addressField: EditText
    private lateinit var portField: EditText
    private lateinit var tokenField: EditText
    private lateinit var modelField: EditText
    private lateinit var languageField: EditText
    private lateinit var savedLabel: TextView
    private lateinit var overlayButton: Button
    private lateinit var overlayLabel: TextView
    private val uiHandler = Handler(Looper.getMainLooper())
    private var overlayActive = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.settings)
        addressField = findViewById(R.id.addressField)
        portField = findViewById(R.id.portField)
        tokenField = findViewById(R.id.tokenField)
        modelField = findViewById(R.id.modelField)
        languageField = findViewById(R.id.languageField)
        savedLabel = findViewById(R.id.savedLabel)

        addressField.setText(AppPrefs.host(this))
        portField.setText(AppPrefs.port(this).toString())
        tokenField.setText(AppPrefs.token(this))
        modelField.setText(AppPrefs.model(this))
        languageField.setText(AppPrefs.language(this))

        findViewById<Button>(R.id.saveButton).setOnClickListener { save() }

        overlayButton = findViewById(R.id.overlayButton)
        overlayLabel = findViewById(R.id.overlayLabel)
        overlayButton.setOnClickListener { toggleOverlay() }

        ensureMicPermission()
    }

    private fun save() {
        var host = addressField.text.toString().trim()
        if (host.contains("://")) host = host.substringAfter("://")
        host = host.substringBefore("/").trim()

        var embeddedPort: Int? = null
        if (host.contains(":") && host.count { it == ':' } == 1) {
            val i = host.lastIndexOf(':')
            val p = host.substring(i + 1).toIntOrNull()
            if (p != null && p in 1..65535) {
                embeddedPort = p
                host = host.substring(0, i).trim()
            } else {
                showError("Неверный порт в адресе (1–65535)")
                return
            }
        }

        val portText = portField.text.toString().trim()
        val port = embeddedPort ?: (if (portText.isEmpty()) null else portText.toIntOrNull())

        if (host.isBlank()) {
            showError("Укажите адрес сервера")
            return
        }
        if (port == null || port !in 1..65535) {
            showError("Неверный порт (1–65535)")
            return
        }
        portField.setText(port.toString())

        AppPrefs.setHost(this, host)
        AppPrefs.setPort(this, port)
        AppPrefs.setToken(this, tokenField.text.toString())
        AppPrefs.setModel(this, modelField.text.toString())
        AppPrefs.setLanguage(this, languageField.text.toString())
        showSaved()
    }

    private fun showError(text: String) {
        savedLabel.setTextColor(0xFFC53030.toInt())
        savedLabel.text = text
        uiHandler.postDelayed({ savedLabel.text = "" }, 3000)
    }

    private fun showSaved() {
        savedLabel.setTextColor(0xFF2F855A.toInt())
        savedLabel.text = "Сохранено"
        uiHandler.postDelayed({ savedLabel.text = "" }, 2000)
    }

    private fun toggleOverlay() {
        if (overlayActive) {
            stopService(Intent(this, OverlayService::class.java))
            OverlayAccessibilityService.setOverlayEnabledFlag(false)
            overlayActive = false
            overlayButton.text = getString(R.string.overlay_enable)
            overlayButton.setBackgroundColor(0xFF2F855A.toInt())
            overlayLabel.text = "Кнопка скрыта"
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent("android.settings.ACTION_MANAGE_OVERLAY_PERMISSION", Uri.parse("package:${packageName}")))
            return
        }
        if (AppPrefs.token(this).isBlank()) {
            overlayLabel.text = "Введите токен в настройках"
            return
        }
        if (!OverlayAccessibilityService.isEnabled()) {
            overlayLabel.text = "Включите доступность для «С Пичерико Гнизер»"
            return
        }
        startService(Intent(this, OverlayService::class.java))
        overlayActive = true
        overlayButton.text = getString(R.string.overlay_disable)
        overlayButton.setBackgroundColor(0xFFC53030.toInt())
        overlayLabel.text = "Кнопка активна"
    }

    private fun ensureMicPermission() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        }
    }
}
