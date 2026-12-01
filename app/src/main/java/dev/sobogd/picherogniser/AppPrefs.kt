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

    const val DEFAULT_HOST = "46.225.143.221"
    const val DEFAULT_PORT = 6001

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

    fun serverBaseUrl(context: Context): String = "http://${host(context)}:${port(context)}"
}
