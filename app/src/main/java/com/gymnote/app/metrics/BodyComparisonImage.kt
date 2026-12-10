package com.gymnote.app.metrics

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import android.provider.DocumentsContract
import com.gymnote.app.training.attachmentFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

private const val DECODE_EDGE = 1400

internal suspend fun loadBodyPhoto(context: Context, name: String): Bitmap? = withContext(Dispatchers.IO) {
    val file = attachmentFile(context, name)?.takeIf(File::isFile) ?: return@withContext null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > DECODE_EDGE) sample *= 2
    val photo = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: return@withContext null
    val orientation = try {
        ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (_: IOException) {
        ExifInterface.ORIENTATION_NORMAL
    }
    val matrix = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(-90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
        }
    }
    if (matrix.isIdentity) photo else Bitmap.createBitmap(photo, 0, 0, photo.width, photo.height, matrix, true)
        .also { if (it !== photo) photo.recycle() }
}

internal fun Canvas.drawBodyPhoto(
    image: Bitmap, area: RectF, pose: BodyPhotoPose, paint: Paint, clip: RectF = area,
) {
    val frame = bodyPhotoFrame(area.width(), area.height(), image.width.toFloat() / image.height, pose)
    val checkpoint = save()
    clipRect(clip)
    drawBitmap(image, null, RectF(area.left + frame.left, area.top + frame.top,
        area.left + frame.left + frame.width, area.top + frame.top + frame.height), paint)
    restoreToCount(checkpoint)
}

internal suspend fun makeBodyComparisonImage(
    context: Context, before: Bitmap, after: Bitmap, beforePose: BodyPhotoPose, afterPose: BodyPhotoPose,
    headings: Pair<String, String>, measures: List<List<String>>,
): File = withContext(Dispatchers.IO) {
    val photoWidth = 520f
    val photoHeight = photoWidth / BODY_PHOTO_ASPECT
    val image = Bitmap.createBitmap(1112, (photoHeight + 320).toInt(), Bitmap.Config.ARGB_8888)
    var staged: File? = null
    try {
        val canvas = Canvas(image)
        canvas.drawColor(Color.rgb(25, 27, 26))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val left = RectF(24f, 78f, 24f + photoWidth, 78f + photoHeight)
        val right = RectF(image.width - 24f - photoWidth, left.top, image.width - 24f, left.bottom)
        canvas.drawBodyPhoto(before, left, beforePose, paint)
        canvas.drawBodyPhoto(after, right, afterPose, paint)
        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 30f
        canvas.drawText(headings.first, left.centerX(), 54f, paint)
        canvas.drawText(headings.second, right.centerX(), 54f, paint)
        measures.forEachIndexed { row, cells ->
            cells.forEachIndexed { column, cell ->
                paint.textSize = if (row == 0) 25f else 28f
                paint.color = if (row == 0 || column == 0) Color.LTGRAY else Color.WHITE
                val center = image.width * (column + .5f) / cells.size
                canvas.drawText(cell, center, left.bottom + 50 + row * 54, paint)
            }
        }
        val output = File.createTempFile("body-compare-", ".jpg", context.cacheDir)
        staged = output
        output.outputStream().buffered().use { check(image.compress(Bitmap.CompressFormat.JPEG, 93, it)) }
        output
    } catch (failure: Exception) {
        staged?.delete()
        throw failure
    } finally {
        image.recycle()
    }
}

internal suspend fun writeBodyComparisonImage(context: Context, file: File?, uri: Uri) = withContext(Dispatchers.IO) {
    try {
        requireNotNull(file).inputStream().buffered().use { input ->
            requireNotNull(context.contentResolver.openOutputStream(uri, "w")).buffered().use { input.copyTo(it) }
        }
    } catch (failure: Exception) {
        if (failure is CancellationException) throw failure
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
        throw failure
    } finally {
        file?.delete()
    }
}
