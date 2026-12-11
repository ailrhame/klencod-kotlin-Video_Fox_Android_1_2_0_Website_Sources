package com.videofox.app

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Safe, standards-based source discovery. It reads publicly exposed Schema.org JSON-LD
 * metadata only; it does not bypass logins, paywalls, DRM, or anti-bot controls.
 */
class SourceEngine(context: Context) {
    private val prefs = context.getSharedPreferences("videofox_sources", Context.MODE_PRIVATE)
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun savedSources(): List<VideoSource> = prefs.getStringSet("urls", emptySet()).orEmpty()
        .mapNotNull { raw -> runCatching { VideoSource(normalizeUrl(raw)) }.getOrNull() }
        .sortedBy { it.url }

    fun addSource(rawUrl: String): VideoSource {
        val normalized = normalizeUrl(rawUrl)
        val current = prefs.getStringSet("urls", emptySet()).orEmpty().toMutableSet()
        require(current.size < 30 || normalized in current) { "يمكنك إضافة 30 مصدراً كحد أقصى" }
        current.add(normalized)
        prefs.edit().putStringSet("urls", current).apply()
        return VideoSource(normalized)
    }

    fun removeSource(url: String) {
        val current = prefs.getStringSet("urls", emptySet()).orEmpty().toMutableSet()
        current.remove(url)
        prefs.edit().putStringSet("urls", current).apply()
    }

    fun inspect(source: VideoSource): SourceInspection {
        val request = Request.Builder().url(source.url).header("Accept", "text/html,application/xhtml+xml")
            .header("User-Agent", "VideoFox-Android/1.2 (source metadata reader)").get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("تعذر فتح الموقع: HTTP ${response.code}")
            val type = response.header("Content-Type").orEmpty().lowercase()
            if (!type.contains("text/html") && !type.contains("application/xhtml")) {
                throw IllegalStateException("الموقع لا يعرض صفحة HTML قابلة للتحليل")
            }
            val body = response.body?.string().orEmpty()
            if (body.length > 2_000_000) throw IllegalStateException("صفحة الموقع أكبر من الحد المسموح")
            val document = Jsoup.parse(body, source.url)
            val items = linkedMapOf<String, SourceMedia>()
            document.select("script[type=application/ld+json]").forEach { script ->
                val jsonText = script.data().ifBlank { script.html() }
                runCatching { collectJsonLd(org.json.JSONTokener(jsonText).nextValue(), items, source.url) }
            }
            val title = document.title().take(120).ifBlank { URI(source.url).host }
            return SourceInspection(source.url, title, items.values.toList(),
                if (items.isEmpty()) "لم نجد بيانات أفلام/مسلسلات منظمة (Schema.org JSON-LD). يحتاج الموقع إلى محلل مخصص." else "تم التعرف على بيانات منظمة متاحة.")
        }
    }

    private fun collectJsonLd(value: Any?, output: MutableMap<String, SourceMedia>, base: String) {
        when (value) {
            is JSONArray -> for (i in 0 until value.length()) collectJsonLd(value.opt(i), output, base)
            is JSONObject -> {
                if (value.has("@graph")) collectJsonLd(value.opt("@graph"), output, base)
                val rawType = value.opt("@type")
                val types = when (rawType) {
                    is JSONArray -> (0 until rawType.length()).map { rawType.optString(it) }
                    else -> listOf(rawType?.toString().orEmpty())
                }
                val isMovie = types.any { it.endsWith("Movie") || it.endsWith("TVSeries") || it.endsWith("TVEpisode") }
                if (isMovie) {
                    val name = value.optString("name").trim()
                    val url = absoluteHttpUrl(value.optString("url").ifBlank { value.optString("@id") }, base)
                    if (name.isNotBlank()) {
                        val kind = when {
                            types.any { it.endsWith("TVSeries") } -> "مسلسل"
                            types.any { it.endsWith("TVEpisode") } -> "حلقة"
                            else -> "فيلم"
                        }
                        val key = url ?: "$kind:$name"
                        if (!output.containsKey(key)) output[key] = SourceMedia(name, kind, url, value.optString("description").take(500))
                    }
                }
                val items = value.opt("itemListElement")
                if (items != null) collectJsonLd(items, output, base)
                val item = value.opt("item")
                if (item != null) collectJsonLd(item, output, base)
            }
        }
    }

    private fun normalizeUrl(raw: String): String {
        val input = raw.trim()
        require(input.length <= 2048) { "الرابط طويل جداً" }
        val withScheme = if (input.startsWith("http://", true) || input.startsWith("https://", true)) input else "https://$input"
        val uri = URI(withScheme).normalize()
        require(uri.scheme.equals("https", true) || uri.scheme.equals("http", true)) { "يسمح بروابط HTTP وHTTPS فقط" }
        require(!uri.host.isNullOrBlank() && uri.userInfo == null) { "الرابط غير صالح" }
        require(uri.host.lowercase() !in setOf("localhost", "127.0.0.1", "0.0.0.0")) { "هذا العنوان غير مسموح" }
        return uri.toASCIIString().trimEnd('/')
    }

    private fun absoluteHttpUrl(raw: String, base: String): String? = runCatching {
        if (raw.isBlank()) return null
        val resolved = URI(base).resolve(raw)
        if (resolved.scheme !in listOf("http", "https") || resolved.host.isNullOrBlank()) null else resolved.toString()
    }.getOrNull()
}

data class VideoSource(val url: String)
data class SourceMedia(val title: String, val kind: String, val url: String?, val description: String)
data class SourceInspection(val url: String, val siteTitle: String, val media: List<SourceMedia>, val message: String)
