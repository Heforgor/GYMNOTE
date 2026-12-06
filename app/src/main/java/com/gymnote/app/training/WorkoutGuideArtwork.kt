package com.gymnote.app.training

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.util.LruCache
import android.util.Xml
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import com.gymnote.app.data.WorkoutGuidePose
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException

internal object WorkoutGuideArtwork {
    private val lock = Mutex()
    private var index: Map<String, WorkoutGuidePose>? = null
    private val decoder = Dispatchers.IO.limitedParallelism(2)
    private val images = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    suspend fun load(context: Context): Map<String, WorkoutGuidePose> = withContext(Dispatchers.IO) {
        lock.withLock {
            index?.let { return@withLock it }
            try {
                val apk = File(context.applicationInfo.sourceDir)
                val file = File(context.cacheDir, "workout-guide-${apk.lastModified()}-${apk.length()}.pack")
                if (!file.isFile) {
                    val temp = File.createTempFile("workout-guide-", ".tmp", context.cacheDir)
                    try {
                        context.assets.open("catalog/workout-guide.pack").use { input ->
                            temp.outputStream().use { output -> input.copyTo(output) }
                        }
                        if (!temp.renameTo(file)) throw IOException("Could not cache workout artwork")
                    } finally {
                        temp.delete()
                    }
                }
                ZipFile(file).use { zip ->
                    val mapping = zip.getEntry("mapping.json") ?: throw IOException("Missing artwork mapping")
                    val rows = JSONArray(zip.getInputStream(mapping).bufferedReader().use { it.readText() })
                    buildMap {
                        for (i in 0 until rows.length()) {
                            val row = rows.getJSONObject(i)
                            put(row.getString("exerciseId"),
                                WorkoutGuidePose(row.getString("slug"), file, row.optString("kind") == "fallback"))
                        }
                    }
                }.also { index = it }
            } catch (_: IOException) {
                emptyMap()
            } catch (_: JSONException) {
                emptyMap()
            }
        }
    }

    suspend fun render(pose: WorkoutGuidePose, frame: Int, size: Int, light: Boolean): Bitmap? = withContext(decoder) {
        val key = "${pose.slug}:$frame:$size:$light"
        val monochromePlate = pose.slug in setOf("everkinetic-barbell-curl", "everkinetic-barbell-preacher")
        images.get(key)?.let { return@withContext it }
        try {
            ZipFile(pose.archive).use artwork@ { zip ->
                val entry = zip.getEntry("assets/${pose.slug}/frame-$frame.svg") ?: return@artwork null
                val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                val xml = Xml.newPullParser()
                zip.getInputStream(entry).use { input ->
                    xml.setInput(input, "UTF-8")
                    var event = xml.eventType
                    while (event != XmlPullParser.END_DOCUMENT) {
                        if (event == XmlPullParser.START_TAG && xml.name == "svg") {
                            val view = xml.getAttributeValue(null, "viewBox")
                                ?.trim()?.split(Regex("\\s+"))?.mapNotNull(String::toFloatOrNull)
                            val width = view?.getOrNull(2)?.takeIf { it > 0 } ?: return@artwork null
                            val height = view.getOrNull(3)?.takeIf { it > 0 } ?: return@artwork null
                            val scale = minOf(size / width, size / height)
                            canvas.translate((size - width * scale) / 2f, (size - height * scale) / 2f)
                            canvas.scale(scale, scale)
                        }
                        if (event == XmlPullParser.START_TAG && xml.name == "path") {
                            val data = xml.getAttributeValue(null, "d") ?: throw IOException("Missing SVG path")
                            val color = svgColor(xml.getAttributeValue(null, "fill") ?: "#fff")
                            val path = PathParser().parsePathString(data).toPath().asAndroidPath()
                            if (xml.getAttributeValue(null, "fill-rule") == "evenodd") path.fillType = Path.FillType.EVEN_ODD
                            paint.xfermode = null
                            if (monochromePlate) {
                                // These two source SVGs draw white paper as paths, including cutouts.
                                if (color == Color.WHITE) {
                                    paint.color = Color.WHITE
                                    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
                                } else {
                                    paint.color = if (light) Color.BLACK else Color.WHITE
                                }
                            } else if (light && color == Color.WHITE) {
                                // Some workout cards keep their dark surface in light mode.
                                paint.style = Paint.Style.STROKE
                                paint.strokeWidth = 3f
                                paint.color = Color.WHITE
                                canvas.drawPath(path, paint)
                                paint.style = Paint.Style.FILL
                                paint.color = 0xFF222222.toInt()
                            } else {
                                paint.color = color
                            }
                            canvas.drawPath(path, paint)
                        }
                        event = xml.next()
                    }
                }
                bitmap.also { images.put(key, it) }
            }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: XmlPullParserException) {
            null
        }
    }

    private fun svgColor(value: String): Int = when {
        value == "none" -> Color.TRANSPARENT
        value.startsWith("#") && value.length == 4 -> Color.parseColor("#" + value.drop(1).map { "$it$it" }.joinToString(""))
        else -> Color.parseColor(value)
    }
}
