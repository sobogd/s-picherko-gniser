package dev.sobogd.picherogniser

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class LlmClient(
    private val baseUrl: String,
    private val token: String,
    private val model: String = "",
    private val temperature: Double? = null,
    private val topP: Double? = null,
    private val maxTokens: Int? = null
) {

    fun improve(
        text: String,
        prompt: String,
        onError: (String) -> Unit,
        onDone: (String) -> Unit
    ) {
        Thread {
            try {
                val body = JSONObject().apply {
                    put("enable_thinking", false)
                    put(
                        "messages",
                        JSONArray().apply {
                            put(JSONObject().put("role", "system").put("content", prompt))
                            put(JSONObject().put("role", "user").put("content", "<transcription>" + text + "</transcription>"))
                        }
                    )
                    if (model.isNotBlank()) put("model", model)
                    if (temperature != null) put("temperature", temperature)
                    if (topP != null) put("top_p", topP)
                    if (maxTokens != null) put("max_tokens", maxTokens)
                }.toString()

                val url = URL("$baseUrl/v1/chat/completions")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 30000
                    readTimeout = 300000
                    doOutput = true
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Content-Type", "application/json")
                }
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val respText = try {
                    if (code == 200) conn.inputStream.bufferedReader().readText()
                    else (conn.errorStream?.bufferedReader()?.readText() ?: "")
                } catch (e: Exception) { "" }
                try { conn.disconnect() } catch (_: Exception) {}

                if (code == 200) {
                    try {
                        val json = JSONObject(respText)
                        val content = json.getJSONArray("choices")
                            .optJSONObject(0)
                            ?.optJSONObject("message")
                            ?.optString("content", "")
                            ?.trim()
                            ?: ""
                        if (content.isBlank()) onError("Пустой ответ")
                        else onDone(content)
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
            if (detail is JSONArray) {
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
}
