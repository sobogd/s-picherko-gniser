package dev.sobogd.picherogniser

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings

class OverlayRecognitionController(
    private val context: Context,
    private val onStatus: (String) -> Unit = {}
) {
    private val recorder = Recorder()
    private val uiHandler = Handler(Looper.getMainLooper())
    private var lastText = ""
    private var recording = false
    private var recognizing = false
    private var active = false

    private val button = FloatingOverlayButton(
        context,
        onTap = { onButtonTap() },
        onInsert = { onInsert() }
    )

    fun show() {
        if (!Settings.canDrawOverlays(context)) return
        if (active) return
        button.show()
        active = true
    }

    fun hide() {
        if (recording) {
            recording = false
            Thread {
                try {
                    recorder.cancel()
                } catch (_: Exception) {}
            }.start()
        }
        button.hide()
        active = false
        onStatus("Кнопка скрыта")
    }

    fun isActive(): Boolean = active

    private fun onButtonTap() {
        when {
            recognizing -> return
            recording -> stopAndRecognize()
            button.currentState() == FloatingOverlayButton.State.DONE ||
                button.currentState() == FloatingOverlayButton.State.ERROR -> resetToIdle()
            else -> startRecording()
        }
    }

    private fun resetToIdle() {
        lastText = ""
        button.setIdle()
        onStatus("Кнопка активна")
    }

    private fun onInsert() {
        if (lastText.isBlank()) return
        val inserted = OverlayAccessibilityService.setText(lastText)
        lastText = ""
        onStatus(if (inserted) "Вставлено" else "Не удалось вставить — проверьте доступность")
        button.setIdle()
    }

    private fun startRecording() {
        if (!hasMicPermission()) {
            button.setError("Нужно разрешение на микрофон")
            onStatus("Нужно разрешение на микрофон")
            return
        }
        if (recorder.start()) {
            recording = true
            button.setRecording()
            onStatus("Записываю…")
        } else {
            button.setError("Не удалось начать запись")
            onStatus("Не удалось начать запись")
        }
    }

    private fun stopAndRecognize() {
        if (!recording) return
        recording = false
        recognizing = true
        button.setRecognizing("Распознаю…")
        onStatus("Распознаю…")
        Thread {
            val wav = recorder.stop()
            if (wav == null) {
                runUi {
                    recognizing = false
                    button.setError("Нет аудио")
                    onStatus("Нет аудио")
                }
                return@Thread
            }
            val token = AppPrefs.token(context)
            val language = AppPrefs.language(context)
            SttClient(AppPrefs.serverBaseUrl(context), token, AppPrefs.model(context)).recognize(
                wav, language,
                onError = { error ->
                    runUi {
                        recognizing = false
                        button.setError(error)
                        onStatus(error)
                    }
                },
                onDone = { result ->
                    runUi {
                        recognizing = false
                        val text = result.text.trim()
                        if (text.isBlank()) {
                            button.setError("Пустой ответ")
                            onStatus("Пустой ответ")
                        } else {
                            lastText = text
                            button.setDone(text)
                            onStatus("Готово — нажмите «Вставить»")
                        }
                    }
                }
            )
        }.start()
    }

    private fun runUi(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block()
        else uiHandler.post(block)
    }

    private fun hasMicPermission(): Boolean {
        return context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
}
