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
import android.widget.SeekBar
import android.widget.TextView
import android.content.Intent
import android.net.Uri

class SettingsActivity : Activity() {

    private lateinit var addressField: EditText
    private lateinit var portField: EditText
    private lateinit var tokenField: EditText
    private lateinit var modelField: EditText
    private lateinit var languageField: EditText
    private lateinit var sttHotwordsField: EditText
    private lateinit var sttMaxTokensField: EditText
    private lateinit var llmAddressField: EditText
    private lateinit var llmPortField: EditText
    private lateinit var llmTokenField: EditText
    private lateinit var llmModelField: EditText
    private lateinit var llmTemperatureField: EditText
    private lateinit var llmTopPField: EditText
    private lateinit var llmMaxTokensField: EditText
    private lateinit var llmPromptField: EditText
    private lateinit var handleHeightSeek: SeekBar
    private lateinit var handleHeightValue: TextView
    private lateinit var handleWidthSeek: SeekBar
    private lateinit var handleWidthValue: TextView
    private lateinit var handlePosSeek: SeekBar
    private lateinit var handlePosValue: TextView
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
        sttHotwordsField = findViewById(R.id.sttHotwordsField)
        sttMaxTokensField = findViewById(R.id.sttMaxTokensField)
        llmAddressField = findViewById(R.id.llmAddressField)
        llmPortField = findViewById(R.id.llmPortField)
        llmTokenField = findViewById(R.id.llmTokenField)
        llmModelField = findViewById(R.id.llmModelField)
        llmTemperatureField = findViewById(R.id.llmTemperatureField)
        llmTopPField = findViewById(R.id.llmTopPField)
        llmMaxTokensField = findViewById(R.id.llmMaxTokensField)
        llmPromptField = findViewById(R.id.llmPromptField)
        savedLabel = findViewById(R.id.savedLabel)

        addressField.setText(AppPrefs.host(this))
        portField.setText(AppPrefs.port(this).toString())
        tokenField.setText(AppPrefs.token(this))
        modelField.setText(AppPrefs.model(this))
        languageField.setText(AppPrefs.language(this))
        sttHotwordsField.setText(AppPrefs.sttHotwords(this))
        val savedSttMaxTokens = AppPrefs.sttMaxTokens(this)
        sttMaxTokensField.setText(if (savedSttMaxTokens != null) savedSttMaxTokens.toString() else "")
        llmAddressField.setText(AppPrefs.llmHost(this))
        llmPortField.setText(if (AppPrefs.llmPort(this) > 0) AppPrefs.llmPort(this).toString() else "")
        llmTokenField.setText(AppPrefs.llmToken(this))
        llmModelField.setText(AppPrefs.llmModel(this))
        llmTemperatureField.setText(AppPrefs.llmTemperature(this).toString())
        val savedTopP = AppPrefs.llmTopP(this)
        llmTopPField.setText(if (savedTopP != null) savedTopP.toString() else "")
        val savedMaxTokens = AppPrefs.llmMaxTokens(this)
        llmMaxTokensField.setText(if (savedMaxTokens != null) savedMaxTokens.toString() else "")
        llmPromptField.setText(AppPrefs.llmPrompt(this))
        handleHeightSeek = findViewById(R.id.handleHeightSeek)
        handleHeightValue = findViewById(R.id.handleHeightValue)
        handleWidthSeek = findViewById(R.id.handleWidthSeek)
        handleWidthValue = findViewById(R.id.handleWidthValue)
        handlePosSeek = findViewById(R.id.handlePosSeek)
        handlePosValue = findViewById(R.id.handlePosValue)

        handleHeightSeek.max = AppPrefs.MAX_HANDLE_HEIGHT - AppPrefs.MIN_HANDLE_HEIGHT
        handleHeightSeek.progress = AppPrefs.handleHeight(this) - AppPrefs.MIN_HANDLE_HEIGHT
        handleWidthSeek.max = AppPrefs.MAX_HANDLE_WIDTH - AppPrefs.MIN_HANDLE_WIDTH
        handleWidthSeek.progress = AppPrefs.handleWidth(this) - AppPrefs.MIN_HANDLE_WIDTH
        handlePosSeek.max = 100
        handlePosSeek.progress = AppPrefs.handlePos(this)

        handleHeightValue.text = "${AppPrefs.handleHeight(this)} dp"
        handleHeightSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                handleHeightValue.text = "${p + AppPrefs.MIN_HANDLE_HEIGHT} dp"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        handleWidthValue.text = "${AppPrefs.handleWidth(this)} dp"
        handleWidthSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                handleWidthValue.text = "${p + AppPrefs.MIN_HANDLE_WIDTH} dp"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        handlePosValue.text = "${AppPrefs.handlePos(this)}%"
        handlePosSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                handlePosValue.text = "$p%"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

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
        AppPrefs.setSttHotwords(this, sttHotwordsField.text.toString())

        val sttMaxText = sttMaxTokensField.text.toString().trim()
        if (sttMaxText.isNotEmpty()) {
            val n = sttMaxText.toIntOrNull()
            if (n == null || n <= 0) {
                showError("Неверное число токенов распознавания (целое > 0)")
                return
            }
        }
        AppPrefs.setSttMaxTokens(this, sttMaxText)

        var llmHost = llmAddressField.text.toString().trim()
        if (llmHost.contains("://")) llmHost = llmHost.substringAfter("://")
        llmHost = llmHost.substringBefore("/").trim()

        var llmEmbeddedPort: Int? = null
        if (llmHost.contains(":") && llmHost.count { it == ':' } == 1) {
            val i = llmHost.lastIndexOf(':')
            val p = llmHost.substring(i + 1).toIntOrNull()
            if (p != null && p in 1..65535) {
                llmEmbeddedPort = p
                llmHost = llmHost.substring(0, i).trim()
            } else if (llmHost.substring(i + 1).isNotBlank()) {
                showError("Неверный порт LLM (1–65535)")
                return
            }
        }

        val llmPortText = llmPortField.text.toString().trim()
        val llmPort = llmEmbeddedPort ?: (if (llmPortText.isEmpty()) 0 else llmPortText.toIntOrNull())
        if (llmPort == null || llmPort !in 0..65535) {
            showError("Неверный порт LLM (1–65535)")
            return
        }
        llmPortField.setText(llmPort.toString())

        AppPrefs.setLlmHost(this, llmHost)
        AppPrefs.setLlmPort(this, llmPort)
        AppPrefs.setLlmToken(this, llmTokenField.text.toString())
        AppPrefs.setLlmModel(this, llmModelField.text.toString())

        val temperatureText = llmTemperatureField.text.toString().trim()
        if (temperatureText.isNotEmpty()) {
            val t = temperatureText.toDoubleOrNull()
            if (t == null || t !in 0.0..2.0) {
                showError("Неверная температура (0–2)")
                return
            }
        }

        val topPText = llmTopPField.text.toString().trim()
        if (topPText.isNotEmpty()) {
            val p = topPText.toDoubleOrNull()
            if (p == null || p !in 0.0..1.0) {
                showError("Неверный top_p (0–1)")
                return
            }
        }

        val maxTokensText = llmMaxTokensField.text.toString().trim()
        if (maxTokensText.isNotEmpty()) {
            val n = maxTokensText.toIntOrNull()
            if (n == null || n <= 0) {
                showError("Неверное число токенов (целое > 0)")
                return
            }
        }

        AppPrefs.setLlmTemperature(this, temperatureText)
        AppPrefs.setLlmTopP(this, topPText)
        AppPrefs.setLlmMaxTokens(this, maxTokensText)

        AppPrefs.setLlmPrompt(this, llmPromptField.text.toString())

        AppPrefs.setHandleHeight(this, handleHeightSeek.progress + AppPrefs.MIN_HANDLE_HEIGHT)
        AppPrefs.setHandleWidth(this, handleWidthSeek.progress + AppPrefs.MIN_HANDLE_WIDTH)
        AppPrefs.setHandlePos(this, handlePosSeek.progress)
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
