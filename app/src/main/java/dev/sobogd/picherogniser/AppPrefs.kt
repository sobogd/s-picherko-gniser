package dev.sobogd.picherogniser

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

object AppPrefs {
    private const val PREFS = "app_prefs"
    private const val KEY_TOKEN = "token"
    private const val KEY_LANGUAGE = "language"
    private const val KEY_HOST = "host"
    private const val KEY_PORT = "port"
    private const val KEY_MODEL = "model"
    private const val KEY_STT_DIRECT = "stt_direct"
    private const val KEY_LLM_HOST = "llm_host"
    private const val KEY_LLM_PORT = "llm_port"
    private const val KEY_LLM_TOKEN = "llm_token"
    private const val KEY_LLM_MODEL = "llm_model"
    private const val KEY_LLM_PROMPT = "llm_prompt"

    const val DEFAULT_HOST = "46.225.143.221"
    const val DEFAULT_PORT = 6002

    const val DEFAULT_LLM_PROMPT = "Улучши текст, распознанный голосом: исправь опечатки, расставь знаки препинания, убери повторы и слова-паразиты. Верни только улучшенный текст без комментариев."

    private fun masterKey(context: Context): MasterKey {
        return MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
    }

    private fun prefs(context: Context): SharedPreferences {
        return EncryptedSharedPreferences.create(
            context,
            PREFS,
            masterKey(context),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun token(context: Context): String {
        return prefs(context).getString(KEY_TOKEN, "") ?: ""
    }

    fun setToken(context: Context, value: String) {
        prefs(context).edit().putString(KEY_TOKEN, value.trim()).apply()
    }

    fun language(context: Context): String {
        return prefs(context).getString(KEY_LANGUAGE, "ru") ?: "ru"
    }

    fun setLanguage(context: Context, value: String) {
        val v = value.trim().ifEmpty { "ru" }
        prefs(context).edit().putString(KEY_LANGUAGE, v).apply()
    }

    fun host(context: Context): String {
        return prefs(context).getString(KEY_HOST, DEFAULT_HOST) ?: DEFAULT_HOST
    }

    fun setHost(context: Context, value: String) {
        prefs(context).edit().putString(KEY_HOST, value.trim()).apply()
    }

    fun port(context: Context): Int {
        return prefs(context).getString(KEY_PORT, DEFAULT_PORT.toString())?.toIntOrNull() ?: DEFAULT_PORT
    }

    fun setPort(context: Context, value: Int) {
        prefs(context).edit().putString(KEY_PORT, value.toString()).apply()
    }

    fun model(context: Context): String {
        return prefs(context).getString(KEY_MODEL, "") ?: ""
    }

    fun setModel(context: Context, value: String) {
        prefs(context).edit().putString(KEY_MODEL, value.trim()).apply()
    }

    fun sttDirect(context: Context): Boolean {
        return (prefs(context).getString(KEY_STT_DIRECT, "true") ?: "true") == "true"
    }

    fun setSttDirect(context: Context, value: Boolean) {
        prefs(context).edit().putString(KEY_STT_DIRECT, value.toString()).apply()
    }

    fun serverBaseUrl(context: Context): String = "http://${host(context)}:${port(context)}"

    fun llmHost(context: Context): String {
        return prefs(context).getString(KEY_LLM_HOST, "") ?: ""
    }

    fun setLlmHost(context: Context, value: String) {
        prefs(context).edit().putString(KEY_LLM_HOST, value.trim()).apply()
    }

    fun llmPort(context: Context): Int {
        return prefs(context).getString(KEY_LLM_PORT, "0")?.toIntOrNull() ?: 0
    }

    fun setLlmPort(context: Context, value: Int) {
        prefs(context).edit().putString(KEY_LLM_PORT, value.toString()).apply()
    }

    fun llmToken(context: Context): String {
        return prefs(context).getString(KEY_LLM_TOKEN, "") ?: ""
    }

    fun setLlmToken(context: Context, value: String) {
        prefs(context).edit().putString(KEY_LLM_TOKEN, value.trim()).apply()
    }

    fun llmModel(context: Context): String {
        return prefs(context).getString(KEY_LLM_MODEL, "") ?: ""
    }

    fun setLlmModel(context: Context, value: String) {
        prefs(context).edit().putString(KEY_LLM_MODEL, value.trim()).apply()
    }

    fun llmPrompt(context: Context): String {
        return prefs(context).getString(KEY_LLM_PROMPT, DEFAULT_LLM_PROMPT) ?: DEFAULT_LLM_PROMPT
    }

    fun setLlmPrompt(context: Context, value: String) {
        val v = value.trim()
        prefs(context).edit().putString(KEY_LLM_PROMPT, if (v.isEmpty()) DEFAULT_LLM_PROMPT else v).apply()
    }

    fun llmBaseUrl(context: Context): String {
        val h = llmHost(context).ifBlank { host(context) }
        val p = if (llmPort(context) in 1..65535) llmPort(context) else port(context)
        return "http://$h:$p"
    }

    fun isLlmConfigured(context: Context): Boolean {
        return llmToken(context).isNotBlank()
    }
}
