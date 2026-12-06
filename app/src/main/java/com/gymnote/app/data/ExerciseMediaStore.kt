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

internal data class WorkoutGuidePose(val slug: String, val archive: File, val fallbackOnly: Boolean)

internal data class ExerciseVisualAsset(
    val image: File? = null,
    val gif: File? = null,
    val guide: WorkoutGuidePose? = null,
    val substituteGuide: WorkoutGuidePose? = null,
) {
    val thumbnail: File? get() = gif ?: image
}

internal data class ExerciseMediaImport(val images: Int, val gifs: Int, val exercises: Int)

internal enum class ExerciseMediaError { EMPTY, INVALID, TOO_LARGE }

internal class InvalidExerciseMedia(val reason: ExerciseMediaError) : IOException()

/** The local index changes only after all files are validated. Merged originals can have a separate backup copy. */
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

    suspend fun changeCustomMedia(id: String, gif: Boolean, open: (() -> InputStream)? = null) = withContext(Dispatchers.IO) {
        require(id.matches(CUSTOM_ID)) { "커스텀 운동 ID를 확인해 주세요." }
        update.withLock {
            loadIndex()
            check(loaded) { "로컬 운동 미디어 목록을 읽을 수 없습니다." }
            val previous = installed.value
            val asset = previous[id] ?: ExerciseVisualAsset()
            val replacement = if (open == null) null else {
                if (!root.isDirectory && !root.mkdirs()) throw IOException("미디어 저장 폴더를 만들 수 없습니다.")
                val batch = File(root, "media-${UUID.randomUUID()}")
                val staging = Files.createTempDirectory(root.toPath(), "staging-").toFile()
                try {
                    val name = if (gif) "custom.gif" else "custom.jpg"
                    val file = File(staging, name)
                    open().use { copy(it, file, MAX_FILE_BYTES) }
                    val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.path, info)
                    val pixels = info.outWidth.toLong() * info.outHeight
                    val valid = if (gif) info.outMimeType == "image/gif" && pixels <= 512L * 512 &&
                        info.outWidth in 1..1024 && info.outHeight in 1..1024
                    else info.outMimeType in listOf("image/jpeg", "image/png", "image/webp") &&
                        info.outWidth in 1..4096 && info.outHeight in 1..4096
                    require(valid) { if (gif) "가로·세로 1024px 이하, 총 262,144픽셀 이하의 GIF를 선택하세요."
                        else "가로·세로 4096px 이하의 JPG, PNG 또는 WebP를 선택하세요." }
                    ensureActive()
                    Files.move(staging.toPath(), batch.toPath(), ATOMIC_MOVE)
                    File(batch, name)
                } finally {
                    staging.deleteRecursively()
                }
            }
            val nextAsset = if (gif) asset.copy(gif = replacement) else asset.copy(image = replacement)
            val next = if (nextAsset.image == null && nextAsset.gif == null) previous - id else previous + (id to nextAsset)
            publish(next)
            installed.value = next
            prune(paths(previous) + paths(next))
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
        if (parts.size != 2 || !parts[0].matches(BATCH_NAME)) return null
        val datasetFile = validId && parts[1] == "$sourceId.$extension"
        val customFile = id.matches(CUSTOM_ID) && parts[1] == "custom.$extension"
        if (!datasetFile && !customFile) return null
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
        private val CUSTOM_ID = Regex("[a-zA-Z0-9_-]{1,128}")
        private var instance: ExerciseMediaStore? = null

        @Synchronized
        fun get(context: Context): ExerciseMediaStore =
            instance ?: ExerciseMediaStore(context.applicationContext).also { instance = it }
    }
}
