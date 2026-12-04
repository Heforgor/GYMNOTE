package com.gymnote.app.data

import android.content.Context
import android.graphics.BitmapFactory
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipException
import java.util.zip.ZipFile

internal const val EXERCISE_MEDIA_CREDIT = "© Gym visual — https://gymvisual.com/"

internal data class ExerciseVisualAsset(val image: File? = null, val gif: File? = null) {
    val thumbnail: File? get() = gif ?: image
}

internal data class ExerciseMediaImport(val images: Int, val gifs: Int, val exercises: Int)

internal enum class ExerciseMediaError { EMPTY, INVALID, TOO_LARGE }

internal class InvalidExerciseMedia(val reason: ExerciseMediaError) : IOException()

/** Local media lives outside Room and workout backups. The index changes only after all files are validated. */
internal class ExerciseMediaStore(
    private val context: Context,
    private val root: File = File(context.noBackupFilesDir, "exercise-media")
) {
    private val update = Mutex()
    private val active = AtomicFile(File(root, "active.json"))
    private val installed = MutableStateFlow<Map<String, ExerciseVisualAsset>>(emptyMap())
    val assets = installed.asStateFlow()
    private var loaded = false

    private data class Slot(val exerciseId: String, val extension: String) {
        val isGif: Boolean get() = extension == "gif"
    }

    suspend fun load() = withContext(Dispatchers.IO) { update.withLock { loadIndex() } }

    suspend fun importZip(open: () -> InputStream): ExerciseMediaImport = withContext(Dispatchers.IO) {
        update.withLock {
            loadIndex()
            if (!root.isDirectory && !root.mkdirs()) throw IOException("Cannot create local media directory")
            val name = UUID.randomUUID().toString()
            val staging = Files.createTempDirectory(root.toPath(), "staging-").toFile()
            val destination = File(root, "media-$name")
            var published = false
            try {
                val zip = File(staging, "import.zip")
                open().use { copy(it, zip, MAX_ARCHIVE_BYTES) }
                val existing = installed.value
                val additions = mutableMapOf<String, ExerciseVisualAsset>()
                val knownPaths = sourcePaths()
                val seen = HashSet<Slot>()
                var total = 0L
                var images = 0
                var gifs = 0

                val verifiedZip = try {
                    ZipFile(zip)
                } catch (_: ZipException) {
                    throw InvalidExerciseMedia(ExerciseMediaError.INVALID)
                }
                verifiedZip.use { archive ->
                    if (archive.size() > MAX_ENTRIES) throw InvalidExerciseMedia(ExerciseMediaError.TOO_LARGE)
                    for (entry in archive.entries()) {
                        ensureActive()
                        val path = matchingPath(entry.name) ?: continue
                        val slot = knownPaths[path] ?: continue
                        if (entry.isDirectory || !seen.add(slot) || entry.size <= 0) {
                            throw InvalidExerciseMedia(ExerciseMediaError.INVALID)
                        }
                        val remaining = minOf(MAX_FILE_BYTES, MAX_MEDIA_BYTES - total)
                        if (entry.size > remaining) throw InvalidExerciseMedia(ExerciseMediaError.TOO_LARGE)
                        val file = File(staging, "${slot.exerciseId}.${slot.extension}")
                        val crc = CRC32()
                        val count = archive.getInputStream(entry).use { copy(it, file, remaining, crc) }
                        if (count != entry.size || crc.value != entry.crc || !validImage(file, slot.isGif)) {
                            throw InvalidExerciseMedia(ExerciseMediaError.INVALID)
                        }
                        total += count
                        val id = "exercises-dataset:${slot.exerciseId}"
                        val current = additions[id] ?: existing[id] ?: ExerciseVisualAsset()
                        val storedFile = File(destination, file.name)
                        additions[id] = if (slot.isGif) {
                            gifs++
                            current.copy(gif = storedFile)
                        } else {
                            images++
                            current.copy(image = storedFile)
                        }
                    }
                }
                if (additions.isEmpty()) throw InvalidExerciseMedia(ExerciseMediaError.EMPTY)
                if (!zip.delete()) throw IOException("Cannot remove temporary media ZIP")
                ensureActive()
                Files.move(staging.toPath(), destination.toPath(), ATOMIC_MOVE)
                val next = existing + additions
                publish(next)
                published = true
                installed.value = next
                prune(paths(existing) + paths(next))
                ExerciseMediaImport(images, gifs, additions.size)
            } finally {
                staging.deleteRecursively()
                if (!published) destination.deleteRecursively()
            }
        }
    }

    private fun loadIndex() {
        if (loaded) return
        val json = try {
            active.openRead().bufferedReader().use { JSONObject(it.readText()) }
        } catch (_: FileNotFoundException) {
            JSONObject()
        } catch (_: IOException) {
            return
        } catch (_: JSONException) {
            return
        }
        val entries = buildMap {
            json.keys().forEach { id ->
                val row = json.optJSONObject(id) ?: return@forEach
                val image = indexFile(id, row.optString("image"), "jpg")
                val gif = indexFile(id, row.optString("gif"), "gif")
                if (image != null || gif != null) put(id, ExerciseVisualAsset(image, gif))
            }
        }
        installed.value = entries
        loaded = true
        prune(paths(entries))
    }

    private fun publish(assets: Map<String, ExerciseVisualAsset>) {
        val json = JSONObject()
        for ((id, asset) in assets) {
            json.put(id, JSONObject().apply {
                asset.image?.let { put("image", it.relativeTo(root).invariantSeparatorsPath) }
                asset.gif?.let { put("gif", it.relativeTo(root).invariantSeparatorsPath) }
            })
        }
        val content = json.toString()
        val output = active.startWrite()
        try {
            output.write(content.toByteArray(Charsets.UTF_8))
        } catch (e: Exception) {
            active.failWrite(output)
            throw e
        }
        active.finishWrite(output)
        if (active.openRead().bufferedReader().use { it.readText() } != content) {
            throw IOException("Local media index could not be committed")
        }
    }

    private fun indexFile(id: String, path: String, extension: String): File? {
        val sourceId = id.removePrefix("exercises-dataset:")
        val validId = id == "exercises-dataset:$sourceId" && sourceId.matches(SOURCE_ID)
        val parts = path.split('/')
        if (!validId || parts.size != 2 || !parts[0].matches(BATCH_NAME) || parts[1] != "$sourceId.$extension") return null
        return File(root, path).takeIf(File::isFile)
    }

    private fun sourcePaths(): Map<String, Slot> {
        val identities = context.assets.open("catalog/exercise-media-ids.json").bufferedReader().use { JSONObject(it.readText()) }
        return buildMap {
            identities.keys().forEach { id ->
                val stem = "$id-${identities.getString(id)}"
                put("images/$stem.jpg", Slot(id, "jpg"))
                put("videos/$stem.gif", Slot(id, "gif"))
            }
        }
    }

    private fun matchingPath(name: String): String? {
        val parts = name.split('/')
        if (name.startsWith('/') || '\\' in name || ".." in parts) {
            throw InvalidExerciseMedia(ExerciseMediaError.INVALID)
        }
        if (parts.size !in 2..3 || parts.any { it.isEmpty() || it == "." }) return null
        return parts.takeLast(2).joinToString("/")
    }

    private fun validImage(file: File, gif: Boolean): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val format = if (gif) "image/gif" else "image/jpeg"
        return bounds.outMimeType == format && bounds.outWidth == 180 && bounds.outHeight == 180
    }

    private suspend fun copy(input: InputStream, output: File, limit: Long, crc: CRC32? = null): Long {
        var total = 0L
        val buffer = ByteArray(64 * 1024)
        output.outputStream().buffered().use { stream ->
            while (true) {
                kotlin.coroutines.coroutineContext.ensureActive()
                val bytes = input.read(buffer)
                if (bytes == -1) break
                total += bytes
                if (total > limit) throw InvalidExerciseMedia(ExerciseMediaError.TOO_LARGE)
                crc?.update(buffer, 0, bytes)
                stream.write(buffer, 0, bytes)
            }
        }
        return total
    }

    private fun paths(assets: Map<String, ExerciseVisualAsset>): Set<File> =
        assets.values.flatMap { listOfNotNull(it.image, it.gif) }.toSet()

    private fun prune(retain: Set<File>) {
        root.listFiles()?.forEach { folder ->
            if (folder.name.startsWith("staging-")) folder.deleteRecursively()
            if (folder.name.matches(BATCH_NAME)) {
                folder.listFiles()?.filterNot(retain::contains)?.forEach(File::delete)
                folder.delete() // Only removes empty directories.
            }
        }
    }

    companion object {
        private const val MAX_ARCHIVE_BYTES = 512L * 1024 * 1024
        private const val MAX_MEDIA_BYTES = 300L * 1024 * 1024
        private const val MAX_FILE_BYTES = 4L * 1024 * 1024
        private const val MAX_ENTRIES = 20_000
        private val BATCH_NAME = Regex("media-[0-9a-f-]{36}")
        private val SOURCE_ID = Regex("[0-9]{4}")
        private var instance: ExerciseMediaStore? = null

        @Synchronized
        fun get(context: Context): ExerciseMediaStore =
            instance ?: ExerciseMediaStore(context.applicationContext).also { instance = it }
    }
}
