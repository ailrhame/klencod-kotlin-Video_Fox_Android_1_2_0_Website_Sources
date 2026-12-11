package com.videofox.app

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Client for the Video Fox gateway. The upstream API credential never enters the APK. */
class VideoFoxApi(
    private val baseUrl: String = BuildConfig.API_BASE_URL.trim().trimEnd('/')
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private fun get(path: String, query: Map<String, String?> = emptyMap()): JSONObject {
        if (baseUrl.isBlank() || baseUrl.contains("replace-me", ignoreCase = true)) {
            throw ApiException("بوابة الخدمة غير مهيأة بعد. يلزم نشر Video Fox Gateway وإضافة عنوانه إلى إعدادات البناء.")
        }
        val normalized = baseUrl.toHttpUrl()
        val url = normalized.newBuilder().apply {
            addPathSegments(path.trimStart('/'))
            query.forEach { (key, value) -> if (value != null) addQueryParameter(key, value) }
        }.build()
        val request = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "VideoFox-Android/1.1")
            .get().build()
        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                val json = try { JSONObject(body) } catch (_: Exception) {
                    throw ApiException("استجابة غير صالحة من الخادم (HTTP ${response.code})")
                }
                if (!response.isSuccessful || !json.optBoolean("ok", false)) {
                    val message = json.optString("message").takeIf { it.isNotBlank() }
                        ?: "تعذر إكمال الطلب (HTTP ${response.code})"
                    throw ApiException(message)
                }
                return json
            }
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            throw ApiException("تعذر الاتصال بالخدمة. تحقق من الإنترنت وحاول مجدداً: ${e.message ?: "Network error"}")
        }
    }

    fun search(query: String, type: String?, page: Int = 1): SearchPage {
        require(query.isNotBlank()) { "Search query cannot be empty" }
        require(page in 1..100) { "Page is out of range" }
        require(type == null || type == "movie" || type == "series") { "Invalid search type" }
        val json = get("search", mapOf("q" to query.trim(), "type" to type, "page" to page.toString()))
        val data = json.optJSONArray("data") ?: JSONArray()
        val results = buildList {
            for (i in 0 until data.length()) data.optJSONObject(i)?.let { add(it.toWork()) }
        }
        val meta = json.optJSONObject("meta") ?: JSONObject()
        return SearchPage(results, meta.optInt("total", results.size).coerceAtLeast(0), page)
    }

    fun work(id: Long, type: String): Work {
        require(id > 0) { "Invalid work ID" }
        require(type == "movie" || type == "series") { "Invalid work type" }
        val endpoint = if (type == "series") "series/$id" else "movies/$id"
        return get(endpoint).optJSONObject("data")?.toWork()
            ?: throw ApiException("بيانات العمل غير موجودة")
    }

    fun workById(id: Long): List<Work> {
        require(id > 0) { "Invalid work ID" }
        val found = mutableListOf<Work>()
        val errors = mutableListOf<String>()
        listOf("movie", "series").forEach { type ->
            try { found += work(id, type) } catch (e: Exception) { errors += e.message.orEmpty() }
        }
        if (found.isEmpty()) {
            throw ApiException(errors.filter { it.isNotBlank() }.joinToString(" | ").ifBlank { "العمل غير موجود" })
        }
        return found
    }

    fun episode(id: Long): Episode {
        require(id > 0) { "Invalid episode ID" }
        val obj = get("episodes/$id").optJSONObject("data")
            ?: throw ApiException("بيانات الحلقة غير موجودة")
        return obj.toEpisode()
    }

    private fun JSONObject.toWork(): Work {
        val rating = optJSONObject("rating")?.opt("tmdb")?.toString()?.takeIf { it != "null" }
        val seasonsJson = optJSONArray("seasons") ?: JSONArray()
        val seasons = buildList {
            for (i in 0 until seasonsJson.length()) seasonsJson.optJSONObject(i)?.let { season ->
                val episodes = season.optJSONArray("episodes") ?: JSONArray()
                add(Season(
                    season.optLong("id"),
                    season.optString("name"),
                    season.optInt("episodes_count", episodes.length()).coerceAtLeast(0),
                    buildList {
                        for (j in 0 until episodes.length()) episodes.optJSONObject(j)?.let { add(it.toEpisode()) }
                    }
                ))
            }
        }
        return Work(
            optLong("id"), optString("type"), optString("title"), optString("year"), rating,
            stringArray(optJSONArray("genres")), optString("description"), optString("trailer"),
            optInt("runtime").takeIf { it > 0 }, parseServers(optJSONArray("servers")), seasons
        )
    }

    private fun JSONObject.toEpisode(): Episode = Episode(
        optLong("id"), optString("label"), optString("season").takeIf { it.isNotBlank() },
        parseServers(optJSONArray("servers"))
    )

    private fun parseServers(array: JSONArray?): List<VideoServer> = buildList {
        if (array == null) return@buildList
        for (i in 0 until array.length()) array.optJSONObject(i)?.let { server ->
            val raw = server.optString("url")
            val valid = runCatching { raw.toHttpUrl(); true }.getOrDefault(false)
            if (valid && (raw.startsWith("https://", true) || raw.startsWith("http://", true))) {
                add(VideoServer(server.optString("name", "Server"), server.optString("quality"), raw))
            }
        }
    }

    private fun stringArray(array: JSONArray?): List<String> = buildList {
        if (array == null) return@buildList
        for (i in 0 until array.length()) array.optString(i).takeIf { it.isNotBlank() }?.let(::add)
    }
}

data class SearchPage(val results: List<Work>, val total: Int, val page: Int)
data class Work(
    val id: Long, val type: String, val title: String, val year: String, val rating: String?,
    val genres: List<String>, val description: String, val trailer: String, val runtime: Int?,
    val servers: List<VideoServer>, val seasons: List<Season>
)
data class Season(val id: Long, val name: String, val episodesCount: Int, val episodes: List<Episode>)
data class Episode(val id: Long, val label: String, val season: String?, val servers: List<VideoServer>)
data class VideoServer(val name: String, val quality: String, val url: String)
class ApiException(message: String) : IOException(message)
