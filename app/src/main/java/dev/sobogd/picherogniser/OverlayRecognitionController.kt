package dev.sobogd.picherogniser

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import kotlin.math.min

class OverlayRecognitionController(
    private val context: Context,
    private val onStatus: (String) -> Unit = {}
) {
    private val recorder = Recorder()
    private val uiHandler = Handler(Looper.getMainLooper())
    private var lastText = ""
    private var recording = false
    private var recognizing = false
    private var improving = false
    private var active = false
    private var pendingWav: ByteArray? = null
    private var sttAttempt = 0
    private var llmAttempt = 0
    private var sttStageStart = 0L
    private var llmStageStart = 0L
    private var sttRetries = 0
    private var llmRetries = 0
    private var retryTask: Runnable? = null

    private val button = FloatingOverlayButton(
        context,
        onTap = { onButtonTap() },
        onInsert = { onInsert() },
        onReRecord = { onReRecord() },
        onRetry = { onRetryStt() },
        onClose = { onClose() },
        onWordReplace = { start, end, replacement -> replaceWord(start, end, replacement) }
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
        recognizing = false
        sttAttempt++
        llmAttempt++
        pendingWav = null
        improving = false
        cancelRetry()
        button.hide()
        active = false
        onStatus("Кнопка скрыта")
    }

    fun isActive(): Boolean = active

    fun onThemeChanged() {
        if (recording) {
            recording = false
            Thread {
                try {
                    recorder.cancel()
                } catch (_: Exception) {}
            }.start()
        }
        recognizing = false
        sttAttempt++
        llmAttempt++
        pendingWav = null
        cancelRetry()
        if (active) {
            button.hide()
            button.show()
        }
    }

    private fun onButtonTap() {
        when {
            recognizing || improving -> return
            recording -> stopAndRecognize()
            button.currentState() == FloatingOverlayButton.State.RECOGNIZING -> abortRetry()
            button.currentState() == FloatingOverlayButton.State.DONE -> resetToIdle()
            button.currentState() == FloatingOverlayButton.State.ERROR ->
                if (lastText.isBlank()) resetToIdle()
                else button.setDone(lastText)
            else -> startRecording()
        }
    }

    private fun onRetryStt() {
        if (recognizing || improving) return
        if (pendingWav != null) {
            cancelRetry()
            sttStageStart = System.currentTimeMillis()
            sttRetries = 0
            sendRecognition()
        } else if (lastText.isNotBlank()) {
            button.setDone(lastText)
        } else {
            resetToIdle()
        }
    }

    private fun onClose() {
        if (recording) {
            recording = false
            Thread {
                try {
                    recorder.cancel()
                } catch (_: Exception) {}
            }.start()
        }
        recognizing = false
        sttAttempt++
        llmAttempt++
        improving = false
        cancelRetry()
        lastText = ""
        pendingWav = null
        button.setIdle()
        onStatus("Отменено")
    }

    private fun onReRecord() {
        lastText = ""
        pendingWav = null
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

    private fun resetToIdle() {
        cancelRetry()
        lastText = ""
        pendingWav = null
        button.setIdle()
        onStatus("Кнопка активна")
    }

    private fun abortRetry() {
        cancelRetry()
        sttAttempt++
        llmAttempt++
        recognizing = false
        improving = false
        button.setIdle()
        onStatus("Отменено")
    }

    private fun cancelRetry() {
        retryTask?.let { uiHandler.removeCallbacks(it) }
        retryTask = null
    }

    private fun scheduleRetry(delayMs: Long, block: () -> Unit) {
        cancelRetry()
        val task = Runnable { retryTask = null; block() }
        retryTask = task
        uiHandler.postDelayed(task, delayMs)
    }

    private fun onInsert() {
        if (lastText.isBlank()) return
        val inserted = OverlayAccessibilityService.setText(lastText)
        lastText = ""
        pendingWav = null
        onStatus(if (inserted) "Вставлено" else "Не удалось вставить — проверьте доступность")
        button.setIdle()
    }

    private fun replaceWord(start: Int, end: Int, replacement: String) {
        if (start < 0 || start > end || end > lastText.length) return
        val text = lastText.substring(0, start) + replacement + lastText.substring(end)
        if (text.isBlank()) {
            resetToIdle()
            onStatus("Слово удалено")
            return
        }
        lastText = text
        button.setDone(text)
        onStatus("Готово")
    }

    private fun scheduleSttRetry(error: String) {
        if (System.currentTimeMillis() - sttStageStart >= RETRY_WINDOW_MS) {
            resetToIdle()
            onStatus("Распознавание не удалось: $error")
            return
        }
        sttRetries++
        val note = "попытка $sttRetries — $error"
        scheduleRetry(retryDelay(sttRetries)) { sendRecognition(note) }
    }

    private fun scheduleLlmRetry(error: String) {
        if (System.currentTimeMillis() - llmStageStart >= RETRY_WINDOW_MS) {
            button.setDone(lastText)
            onStatus("Улучшение не удалось: $error")
            return
        }
        llmRetries++
        val note = "попытка $llmRetries — $error"
        scheduleRetry(retryDelay(llmRetries)) { improve(note) }
    }

    private fun retryDelay(attempt: Int): Long = min(1500L * attempt, RETRY_MAX_DELAY_MS)

    private fun stageStatus(base: String, note: String): String =
        if (note.isEmpty()) base else "$base\n$note"

    private fun statusLine(base: String, note: String): String =
        if (note.isEmpty()) base else "$base · $note"

    private fun improve(note: String = "") {
        if (improving || lastText.isBlank()) return
        improving = true
        llmAttempt++
        val attempt = llmAttempt
        button.setRecognizing(stageStatus("Улучшаю…", note))
        onStatus(statusLine("Улучшаю…", note))
        LlmClient(
            AppPrefs.llmBaseUrl(context),
            AppPrefs.llmToken(context),
            AppPrefs.llmModel(context),
            AppPrefs.llmTemperature(context),
            AppPrefs.llmTopP(context),
            AppPrefs.llmMaxTokens(context)
        ).improve(
            lastText,
            AppPrefs.llmPrompt(context),
            onError = { error ->
                runUi {
                    if (attempt != llmAttempt) return@runUi
                    improving = false
                    scheduleLlmRetry(error)
                }
            },
            onDone = { improved ->
                runUi {
                    if (attempt != llmAttempt) return@runUi
                    improving = false
                    val text = improved.trim()
                    if (text.isBlank()) {
                        button.setError("Пустой ответ")
                    } else {
                        lastText = text
                        button.setDone(text)
                        onStatus("Готово")
                    }
                }
            }
        )
    }

    private fun startRecording() {
        pendingWav = null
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
        val wav = recorder.stop()
        if (wav == null) {
            button.setError("Нет аудио")
            onStatus("Нет аудио")
            return
        }
        pendingWav = wav
        sttStageStart = System.currentTimeMillis()
        sttRetries = 0
        sendRecognition()
    }

    private fun sendRecognition(note: String = "") {
        val wav = pendingWav ?: return
        recognizing = true
        sttAttempt++
        val attempt = sttAttempt
        button.setRecognizing(stageStatus("Распознаю…", note))
        onStatus(statusLine("Распознаю…", note))
        val token = AppPrefs.token(context)
        val language = AppPrefs.language(context)
        val client = SttClient(
            baseUrl = AppPrefs.serverBaseUrl(context),
            token = token,
            model = AppPrefs.model(context),
            hotwords = AppPrefs.sttHotwords(context),
            maxTokens = AppPrefs.sttMaxTokens(context)
        )
        client.recognize(
            wav, language,
            onError = { error ->
                runUi {
                    if (attempt != sttAttempt) return@runUi
                    recognizing = false
                    scheduleSttRetry(error)
                }
            },
            onDone = { result ->
                runUi {
                    if (attempt != sttAttempt) return@runUi
                    recognizing = false
                    val text = result.text.trim()
                    if (text.isBlank()) {
                        button.setError("Пустой ответ")
                        onStatus("Пустой ответ")
                    } else {
                        lastText = text
                        pendingWav = null
                        if (AppPrefs.isLlmConfigured(context)) {
                            llmStageStart = System.currentTimeMillis()
                            llmRetries = 0
                            improve()
                        } else {
                            button.setDone(text)
                            onStatus("Готово")
                        }
                    }
                }
            }
        )
    }

    private fun runUi(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block()
        else uiHandler.post(block)
    }

    private fun hasMicPermission(): Boolean {
        return context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        private const val RETRY_WINDOW_MS = 5 * 60_000L
        private const val RETRY_MAX_DELAY_MS = 10_000L
    }
}
