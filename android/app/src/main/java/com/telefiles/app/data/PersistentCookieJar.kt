package com.telefiles.app.data

import android.content.Context
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

class PersistentCookieJar(context: Context) : CookieJar {
    private val prefs = context.getSharedPreferences("telefiles_prefs", Context.MODE_PRIVATE)
    private val lock = Any()

    companion object {
        private const val KEY_SESSION_COOKIE = "session_cookie_value"
        private const val KEY_SERVER_URL = "server_base_url"
        const val DEFAULT_SERVER_URL = "http://10.0.2.2:3001"
    }

    fun getServerUrl(): String {
        val raw = prefs.getString(KEY_SERVER_URL, DEFAULT_SERVER_URL) ?: DEFAULT_SERVER_URL
        return normalizeUrl(raw)
    }

    fun setServerUrl(url: String) {
        val normalized = normalizeUrl(url)
        if (normalized.isNotEmpty()) {
            prefs.edit().putString(KEY_SERVER_URL, normalized).apply()
        }
    }

    fun hasSession(): Boolean {
        synchronized(lock) {
            return !prefs.getString(KEY_SESSION_COOKIE, null).isNullOrBlank()
        }
    }

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isBlank()) return DEFAULT_SERVER_URL
        return if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    fun clearSession() {
        synchronized(lock) {
            prefs.edit().remove(KEY_SESSION_COOKIE).apply()
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        synchronized(lock) {
            val sessionCookie = cookies.firstOrNull { it.name == "telefiles_session" } ?: return
            if (sessionCookie.value.isEmpty() || sessionCookie.expiresAt <= System.currentTimeMillis()) {
                prefs.edit().remove(KEY_SESSION_COOKIE).apply()
            } else {
                prefs.edit().putString(KEY_SESSION_COOKIE, sessionCookie.value).apply()
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        synchronized(lock) {
            val token = prefs.getString(KEY_SESSION_COOKIE, null) ?: return emptyList()
            val cookie = Cookie.Builder()
                .name("telefiles_session")
                .value(token)
                .domain(url.host)
                .path("/")
                .httpOnly()
                .build()
            return listOf(cookie)
        }
    }
}
