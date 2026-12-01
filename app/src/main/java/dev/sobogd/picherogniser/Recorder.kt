package dev.sobogd.picherogniser

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream

class Recorder {
    private var record: AudioRecord? = null
    private var thread: Thread? = null
    private val samples = ByteArrayOutputStream()
    var isRecording = false
        private set

    fun start(): Boolean {
        if (isRecording) return true
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) return false
        val rec = AudioRecord(
            MediaRecorder.AudioSource.MIC, sampleRate,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuf, 4096)
        )
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return false
        }
        record = rec
        samples.reset()
        rec.startRecording()
        isRecording = true
        thread = Thread {
            val buffer = ByteArray(4096)
            var total = 0
            val maxBytes = sampleRate * 2 * 120
            while (isRecording && total < maxBytes) {
                val n = rec.read(buffer, 0, buffer.size)
                if (n > 0) {
                    samples.write(buffer, 0, n)
                    total += n
                } else {
                    try {
                        Thread.sleep(2)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
            }
        }
        thread!!.start()
        return true
    }

    fun stop(): ByteArray? {
        if (!isRecording) return null
        isRecording = false
        try {
            record?.stop()
        } catch (_: Exception) {}
        thread?.join(4000)
        thread = null
        try {
            record?.release()
        } catch (_: Exception) {}
        record = null
        val pcm = samples.toByteArray()
        samples.reset()
        if (pcm.size < 3200) return null
        return encodeWav(pcm, 16000)
    }

    fun cancel() {
        if (!isRecording) return
        isRecording = false
        try {
            record?.stop()
        } catch (_: Exception) {}
        thread?.join(4000)
        thread = null
        try {
            record?.release()
        } catch (_: Exception) {}
        record = null
        samples.reset()
    }
}
