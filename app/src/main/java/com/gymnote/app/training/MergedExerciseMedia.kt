package com.gymnote.app.training

import android.content.Context
import com.gymnote.app.data.ExerciseMediaStore
import com.gymnote.app.data.ExerciseVisualAsset
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private const val MEDIA_PREFIX = "exercise-merge:media:"
private val mediaFileName = Regex("merge-media-[0-9a-f-]{36}\\.(jpg|gif)")

internal fun mergedExerciseMediaKeys(id: String) = listOf("${MEDIA_PREFIX}$id:image", "${MEDIA_PREFIX}$id:gif")

internal suspend fun stageMergedExerciseMedia(context: Context, id: String): List<Setting> = withContext(Dispatchers.IO) {
    val store = ExerciseMediaStore.get(context)
    store.load()
    val asset = store.assets.value[id] ?: return@withContext emptyList()
    val root = attachmentRoot(context)
    val keys = mergedExerciseMediaKeys(id)
    listOf(asset.image to "jpg", asset.gif to "gif").mapIndexedNotNull { index, (file, extension) ->
        file?.let {
            check(root.isDirectory || root.mkdirs()) { "운동 이미지 백업 폴더를 만들 수 없습니다." }
            val name = "merge-media-${UUID.randomUUID()}.$extension"
            val destination = File(root, name)
            destination.outputStream().use { output ->
                it.inputStream().use { input -> input.copyTo(output) }
                output.fd.sync()
            }
            Setting(keys[index], name)
        }
    }
}

internal fun mergedExerciseVisual(context: Context, id: String, files: Map<String, String>): ExerciseVisualAsset? {
    val (imageKey, gifKey) = mergedExerciseMediaKeys(id)
    val image = files[imageKey]?.let { attachment(context, it) }
    val gif = files[gifKey]?.let { attachment(context, it) }
    return if (image == null && gif == null) null else ExerciseVisualAsset(image, gif)
}

internal suspend fun recoverMergedExerciseMedia(context: Context, db: GymDatabase, id: String) {
    val store = ExerciseMediaStore.get(context)
    store.load()
    val local = store.assets.value[id]
    mergedExerciseMediaKeys(id).forEachIndexed { index, key ->
        val name = db.dao().setting(key) ?: return@forEachIndexed
        val gif = index == 1
        if ((if (gif) local?.gif else local?.image)?.isFile == true) return@forEachIndexed
        val file = checkNotNull(attachment(context, name)) { "보관된 운동 이미지를 찾을 수 없습니다." }
        store.changeCustomMedia(id, gif) { file.inputStream() }
    }
}

private fun attachmentRoot(context: Context) = File(context.filesDir, "attachments")

private fun attachment(context: Context, name: String): File? =
    name.takeIf(mediaFileName::matches)?.let { File(attachmentRoot(context), it).takeIf(File::isFile) }
