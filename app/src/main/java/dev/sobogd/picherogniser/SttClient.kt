package dev.sobogd.picherogniser

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

class SttClient(
    private val baseUrl: String,
    private val token: String,
    private val model: String = "",
    private val hotwords: String = "",
    private val maxTokens: Int? = null
) {

    data class Result(val text: String, val language: String, val duration: Double)

    fun recognize(
        wav: ByteArray,
        language: String,
        onError: (String) -> Unit,
        onDone: (Result) -> Unit
    ) {
        Thread {
            try {
                val url = URL("$baseUrl/v1/audio/transcriptions")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 30000
                    readTimeout = 300000
                    doOutput = true
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Content-Type", "multipart/form-data; boundary=$BOUNDARY")
                }
                val body = buildMultipart(wav, language, model.ifBlank { DEFAULT_MODEL }, hotwords.trim(), maxTokens)
                conn.outputStream.use { it.write(body) }
                val code = conn.responseCode
                val respText = try {
                    if (code == 200) conn.inputStream.bufferedReader().readText()
                    else (conn.errorStream?.bufferedReader()?.readText() ?: "")
                } catch (e: Exception) { "" }
                try { conn.disconnect() } catch (_: Exception) {}

                if (code == 200) {
                    try {
                        val json = JSONObject(respText)
                        onDone(Result(
                            text = json.optString("text", "").trim(),
                            language = json.optString("language", ""),
                            duration = json.optDouble("duration", 0.0)
                        ))
                    } catch (e: Exception) {
                        onError("Не удалось разобрать ответ сервера")
                    }
                } else if (code == 401) {
                    onError("Неверный токен")
                } else {
                    val detail = extractDetail(respText)
                    onError(if (detail.isNotBlank()) "Сервис ответил $code: $detail" else "Сервис ответил $code")
                }
            } catch (e: Exception) {
                onError("Сервис недоступен: ${e.message ?: "нет связи"}")
            }
        }.start()
    }

    private fun extractDetail(respText: String): String {
        if (respText.isBlank()) return ""
        try {
            val json = JSONObject(respText)
            val detail = json.opt("detail")
            if (detail is String) return detail.trim().take(300)
            if (detail is org.json.JSONArray) {
                val first = detail.optJSONObject(0)
                if (first != null) {
                    val msg = first.optString("msg", "").trim()
                    if (msg.isNotBlank()) return msg.take(300)
                }
                return ""
            }
            return ""
        } catch (_: Exception) {
            return respText.trim().take(300)
        }
    }

    private fun buildMultipart(wav: ByteArray, language: String, model: String, prompt: String, maxTokens: Int?): ByteArray {
        val crlf = "\r\n".toByteArray()
        val out = ByteArrayOutputStream()
        out.write("--$BOUNDARY\r\n".toByteArray())
        out.write("Content-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\n".toByteArray())
        out.write("Content-Type: audio/wav\r\n".toByteArray())
        out.write(crlf)
        out.write(wav)
        out.write(crlf)
        out.write("--$BOUNDARY\r\n".toByteArray())
        out.write("Content-Disposition: form-data; name=\"language\"\r\n".toByteArray())
        out.write(crlf)
        out.write(language.trim().toByteArray())
        out.write(crlf)
        if (prompt.isNotBlank()) {
            out.write("--$BOUNDARY\r\n".toByteArray())
            out.write("Content-Disposition: form-data; name=\"prompt\"\r\n".toByteArray())
            out.write(crlf)
            out.write(prompt.toByteArray())
            out.write(crlf)
        }
        if (model.isNotBlank()) {
            out.write("--$BOUNDARY\r\n".toByteArray())
            out.write("Content-Disposition: form-data; name=\"model\"\r\n".toByteArray())
            out.write(crlf)
            out.write(model.trim().toByteArray())
            out.write(crlf)
        }
        if (maxTokens != null) {
            out.write("--$BOUNDARY\r\n".toByteArray())
            out.write("Content-Disposition: form-data; name=\"max_tokens\"\r\n".toByteArray())
            out.write(crlf)
            out.write(maxTokens.toString().toByteArray())
            out.write(crlf)
        }
        out.write("--$BOUNDARY--\r\n".toByteArray())
        return out.toByteArray()
    }

    companion object {
        private const val BOUNDARY = "----Voice6001Boundary"
        private const val DEFAULT_MODEL = "Qwen3-ASR-1.7B-bf16"
    }
}
