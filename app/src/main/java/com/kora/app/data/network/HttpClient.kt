package com.kora.app.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object HttpClient {

    const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val cookieStore = ConcurrentHashMap<String, MutableList<Cookie>>()

    // Server-side orientation/preference cookies that make sites stick to Gay/Trans even after returning to Straight
    private val ignoredPreferenceCookies = setOf(
        "x_content_preference_index",
        "pref",
        "orientation",
        "video_orientation",
        "content_preference"
    )

    fun clearCookiesForHost(hostPart: String) {
        val needle = hostPart.lowercase().trim()
        if (needle.isBlank()) return
        cookieStore.keys.filter { it.lowercase().contains(needle) }.forEach { key ->
            cookieStore.remove(key)
        }
    }

    private val cookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val host = url.host
            val existing = cookieStore.getOrPut(host) { mutableListOf() }
            synchronized(existing) {
                cookies.forEach { newCookie ->
                    if (newCookie.name.lowercase() in ignoredPreferenceCookies) return@forEach
                    existing.removeAll { it.name == newCookie.name }
                    existing.add(newCookie)
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val host = url.host
            val list = cookieStore[host]?.let { synchronized(it) { it.toList() } } ?: emptyList()
            val extra = mutableListOf<Cookie>()
            if (host.contains("pornhub")) {
                extra.add(
                    Cookie.Builder()
                        .name("accessAgeDisclaimerPH")
                        .value("1")
                        .domain(host)
                        .build()
                )
            }
            return list + extra
        }
    }

    val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun fetchString(
        url: String,
        headers: Map<String, String> = emptyMap()
    ): String = withContext(Dispatchers.IO) {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", DEFAULT_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9,ru;q=0.8")

        headers.forEach { (k, v) -> builder.header(k, v) }

        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} for $url")
            }
            response.body?.string().orEmpty()
        }
    }

    suspend fun postForm(
        url: String,
        formParams: List<Pair<String, String>>,
        headers: Map<String, String> = emptyMap()
    ): String = withContext(Dispatchers.IO) {
        val formBuilder = FormBody.Builder()
        formParams.forEach { (k, v) -> formBuilder.add(k, v) }
        val builder = Request.Builder()
            .url(url)
            .post(formBuilder.build())
            .header("User-Agent", DEFAULT_USER_AGENT)
            .header("Accept", "application/json, text/javascript, */*; q=0.01")

        headers.forEach { (k, v) -> builder.header(k, v) }

        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} for $url")
            }
            response.body?.string().orEmpty()
        }
    }
}
