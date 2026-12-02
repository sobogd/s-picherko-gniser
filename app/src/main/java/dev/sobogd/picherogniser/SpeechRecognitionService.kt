package dev.sobogd.picherogniser

import android.content.Context
import android.content.ContextParams
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.content.AttributionSource
import android.speech.RecognizerIntent
import android.speech.RecognitionService
import android.speech.RecognitionSupport
import android.speech.SpeechRecognizer
import java.io.ByteArrayOutputStream

class SpeechRecognitionService : RecognitionService() {

    private var recorder: AudioRecord? = null
    private var thread: Thread? = null
    private val samples = ByteArrayOutputStream()
    private var isRecording = false
    private var canceled = false
    private var callback: Callback? = null
    private var language = "ru"

    override fun onStartListening(recognizerIntent: Intent, listener: Callback) {
        callback = listener
        canceled = false
        language = recognizerIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)
            ?.trim()?.ifEmpty { null }
            ?: AppPrefs.language(this)

        val attributionContext = createContext(
            ContextParams.Builder()
                .setNextAttributionSource(listener.callingAttributionSource)
                .build()
        )

        val minBuf = AudioRecord.getMinBufferSize(
            16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val rec = try {
            AudioRecord.Builder()
                .setContext(attributionContext)
                .setAudioSource(MediaRecorder.AudioSource.MIC)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(16000)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuf, 4096))
                .build()
        } catch (e: Exception) {
            try { listener.error(SpeechRecognizer.ERROR_AUDIO) } catch (_: Exception) {}
            return
        }

        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            try { rec.release() } catch (_: Exception) {}
            try { listener.error(SpeechRecognizer.ERROR_AUDIO) } catch (_: Exception) {}
            return
        }

        recorder = rec
        samples.reset()
        rec.startRecording()
        isRecording = true

        try { listener.readyForSpeech(Bundle()) } catch (_: Exception) {}

        thread = Thread {
            val buffer = ByteArray(4096)
            var total = 0
            val maxBytes = 16000 * 2 * 120
            while (isRecording && total < maxBytes) {
                val n = rec.read(buffer, 0, buffer.size)
                if (n > 0) {
                    samples.write(buffer, 0, n)
                    total += n
                }
            }
        }
        thread!!.start()
    }

    override fun onStopListening(listener: Callback) {
        val cb = callback ?: listener
        val wav = stopRecording()
        if (canceled) {
            callback = null
            return
        }
        if (wav == null) {
            try { cb.error(SpeechRecognizer.ERROR_AUDIO) } catch (_: Exception) {}
            callback = null
            return
        }

        val token = AppPrefs.token(this)
        if (token.isBlank()) {
            try { cb.error(SpeechRecognizer.ERROR_CLIENT) } catch (_: Exception) {}
            callback = null
            return
        }

        val client = SttClient(AppPrefs.serverBaseUrl(this), token, AppPrefs.model(this), AppPrefs.sttDirect(this))
        client.recognize(
            wav, language,
            onError = {
                try { cb.error(SpeechRecognizer.ERROR_NETWORK) } catch (_: Exception) {}
                callback = null
            },
            onDone = { result ->
                if (result.text.isNotBlank()) {
                    val results = Bundle()
                    results.putStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION,
                        ArrayList(listOf(result.text))
                    )
                    try { cb.results(results) } catch (_: Exception) {}
                } else {
                    try { cb.error(SpeechRecognizer.ERROR_NO_MATCH) } catch (_: Exception) {}
                }
                callback = null
            }
        )
    }

    override fun onCancel(listener: Callback) {
        canceled = true
        stopRecording()
        callback = null
    }

    override fun onCheckRecognitionSupport(recognizerIntent: Intent, supportCallback: SupportCallback) {
        notifySupport(recognizerIntent, supportCallback)
    }

    override fun onCheckRecognitionSupport(recognizerIntent: Intent, attributionSource: AttributionSource, supportCallback: SupportCallback) {
        notifySupport(recognizerIntent, supportCallback)
    }

    private fun notifySupport(recognizerIntent: Intent, supportCallback: SupportCallback) {
        try {
            val language = recognizerIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)
                ?.trim()?.ifEmpty { null }
                ?: AppPrefs.language(this)
            val support = RecognitionSupport.Builder()
                .setOnlineLanguages(listOf(language))
                .build()
            supportCallback.onSupportResult(support)
        } catch (_: Exception) {
            try { supportCallback.onError(SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT) } catch (_: Exception) {}
        }
    }

    private fun stopRecording(): ByteArray? {
        if (!isRecording) return null
        isRecording = false
        try { recorder?.stop() } catch (_: Exception) {}
        thread?.join(4000)
        thread = null
        try { recorder?.release() } catch (_: Exception) {}
        recorder = null
        val pcm = samples.toByteArray()
        samples.reset()
        if (pcm.size < 3200) return null
        return encodeWav(pcm, 16000)
    }
}
