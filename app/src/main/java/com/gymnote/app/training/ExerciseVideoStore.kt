package com.gymnote.app.training

import android.graphics.BitmapFactory
import androidx.room.withTransaction
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.transfer.ArchiveFiles
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private val videoIdPattern = Regex("[A-Za-z0-9_-]{11}")

internal fun youtubeVideoId(input: String): String? {
    val raw = input.trim()
    val url = runCatching { URI(if ("://" in raw) raw else "https://$raw") }.getOrNull() ?: return null
    if (url.scheme?.lowercase(Locale.ROOT) !in setOf("http", "https") || url.userInfo != null || url.port != -1) return null
    val path = url.path.orEmpty().trim('/').split('/')
    val id = when (url.host?.lowercase(Locale.ROOT)) {
        "youtu.be" -> path.singleOrNull()
        "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com" -> when {
            path == listOf("watch") -> url.rawQuery.orEmpty().split('&')
                .filter { it.startsWith("v=") }.singleOrNull()?.removePrefix("v=")
            path.size == 2 && path.first() in setOf("shorts", "live", "embed") -> path.last()
            else -> null
        }
        else -> null
    }
    return id?.takeIf(videoIdPattern::matches)
}

internal data class ExerciseVideo(val id: String, val title: String = "") {
    val watchUrl get() = "https://www.youtube.com/watch?v=$id"
}

internal class ExerciseVideoStore(private val db: GymDatabase, exerciseId: String) {
    val key = "exerciseVideos:$exerciseId"

    fun read(value: String?): List<ExerciseVideo> {
        val array = runCatching { JSONArray(value ?: "[]") }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("id")
            if (videoIdPattern.matches(id)) ExerciseVideo(id, item.optString("title")) else null
        }.distinctBy { it.id }
    }

    suspend fun add(id: String): Boolean = db.withTransaction {
        val videos = read(db.dao().setting(key))
        if (videos.any { it.id == id }) false else {
            save(videos + ExerciseVideo(id))
            true
        }
    }

    suspend fun remove(id: String) = db.withTransaction {
        save(read(db.dao().setting(key)).filterNot { it.id == id })
    }

    suspend fun rememberTitle(id: String, title: String) = db.withTransaction {
        val videos = read(db.dao().setting(key))
        if (videos.any { it.id == id && it.title != title }) {
            save(videos.map { if (it.id == id) it.copy(title = title) else it })
        }
    }

    private suspend fun save(videos: List<ExerciseVideo>) {
        val json = JSONArray()
        videos.forEach { json.put(JSONObject().put("id", it.id).put("title", it.title)) }
        db.dao().save(Setting(key, json.toString()))
    }
}

internal object ExerciseVideoMetadata {
    suspend fun title(video: ExerciseVideo): String? = withContext(Dispatchers.IO) {
        runCatching {
            JSONObject(fetch("https://www.youtube.com/oembed?url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3D${video.id}&format=json", 64 * 1024)
                .decodeToString()).optString("title").take(512).takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    suspend fun thumbnail(video: ExerciseVideo) = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = fetch("https://i.ytimg.com/vi/${video.id}/mqdefault.jpg", 256 * 1024)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }

    private fun fetch(url: String, limit: Long): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 4_000
            connection.readTimeout = 4_000
            connection.instanceFollowRedirects = false
            check(connection.responseCode == HttpURLConnection.HTTP_OK)
            val output = ByteArrayOutputStream()
            connection.inputStream.use { ArchiveFiles.copy(it, output, limit) }
            return output.toByteArray()
        } finally {
            connection.disconnect()
        }
    }
}
