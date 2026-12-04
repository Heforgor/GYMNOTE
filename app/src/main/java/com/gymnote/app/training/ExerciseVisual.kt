package com.gymnote.app.training

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ImageDecoder
import android.graphics.Movie
import android.graphics.PixelFormat
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.SystemClock
import android.util.LruCache
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.R
import com.gymnote.app.data.EXERCISE_MEDIA_CREDIT
import com.gymnote.app.data.ExerciseMediaStore
import com.gymnote.app.data.ExerciseVisualAsset
import com.gymnote.app.ui.gymString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

private object VisualAssets {
    private val decoding = Dispatchers.IO.limitedParallelism(2)
    private val thumbnails = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    suspend fun image(file: File, maxPixels: Int, cache: Boolean): Bitmap? = withContext(decoding) {
        val key = "${file.path}@$maxPixels"
        if (cache) thumbnails.get(key)?.let { return@withContext it }
        try {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, options)
            if (options.outWidth < 1 || options.outHeight < 1) return@withContext null
            val longest = maxOf(options.outWidth, options.outHeight)
            var sample = 1
            while (longest / (2 * sample) >= maxPixels) sample *= 2
            options.inJustDecodeBounds = false
            options.inSampleSize = sample
            BitmapFactory.decodeFile(file.path, options)?.also { if (cache) thumbnails.put(key, it) }
        } catch (_: IOException) {
            null
        }
    }

    suspend fun animation(file: File): Drawable? = withContext(decoding) {
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                ImageDecoder.decodeDrawable(ImageDecoder.createSource(file))
            } else {
                file.inputStream().use { Movie.decodeStream(it)?.let(::GifDrawable) }
            }
        } catch (_: IOException) {
            null
        }
    }
}

@Composable
internal fun rememberExerciseVisuals(): Map<String, ExerciseVisualAsset> {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { ExerciseMediaStore.get(context) }
    LaunchedEffect(store) { store.load() }
    return store.assets.collectAsStateWithLifecycle().value
}

@Composable
internal fun ExerciseThumbnail(asset: ExerciseVisualAsset?, size: Dp, modifier: Modifier = Modifier) {
    val pixels = with(LocalDensity.current) { size.roundToPx().coerceAtLeast(1) }
    Box(modifier.size(size).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center) {
        ExerciseStill(asset?.thumbnail, pixels, cache = true, fallback = asset?.image)
    }
}

@Composable
internal fun ExerciseVisualCredit(asset: ExerciseVisualAsset?) {
    if (asset != null) {
        Text(EXERCISE_MEDIA_CREDIT, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ExerciseStill(path: File?, pixels: Int, cache: Boolean, fallback: File? = null) {
    key(path, pixels, fallback) {
        val bitmap by produceState<Bitmap?>(null) {
            value = path?.let { VisualAssets.image(it, pixels, cache) }
                ?: fallback?.takeUnless { it == path }?.let { VisualAssets.image(it, pixels, cache) }
        }
        val image = bitmap
        if (image == null) {
            Icon(painterResource(R.drawable.ic_exercise_placeholder), contentDescription = null,
                modifier = Modifier.fillMaxSize(0.58f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Image(image.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize().testTag("exercise-still"),
                contentScale = ContentScale.Fit)
        }
    }
}

@Composable
internal fun ExerciseVisualPreview(asset: ExerciseVisualAsset?, exerciseId: String, title: String) {
    var playing by rememberSaveable(exerciseId) { mutableStateOf(false) }
    val links = LocalUriHandler.current
    key(exerciseId, asset?.gif, playing) {
        var playbackFailed by remember { mutableStateOf(false) }
        val animation by produceState<Drawable?>(null) {
            if (playing) asset?.gif?.let { file ->
                value = VisualAssets.animation(file)
                playbackFailed = value == null
            }
        }
        val frame = animation
        val size = if (asset == null) 64.dp else 208.dp
        val pixels = with(LocalDensity.current) { size.roundToPx().coerceAtLeast(1) }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.size(size).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center) {
                if (frame != null) {
                    LifecycleResumeEffect(frame) {
                        (frame as? Animatable)?.start()
                        onPauseOrDispose { (frame as? Animatable)?.stop() }
                    }
                    AndroidView(factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
                        modifier = Modifier.fillMaxSize().testTag("exercise-gif"), update = {
                            it.contentDescription = title
                            it.setImageDrawable(frame)
                        })
                } else {
                    ExerciseStill(asset?.image ?: asset?.thumbnail, pixels, cache = false)
                }
            }
        }
        if (playbackFailed) Text(gymString(R.string.exercise_play_failed), style = MaterialTheme.typography.bodySmall)
    }
    asset?.let {
        TextButton(onClick = { links.openUri("https://gymvisual.com/") }) { Text(EXERCISE_MEDIA_CREDIT) }
    }
    when {
        asset?.gif != null -> TextButton(onClick = { playing = !playing }) {
            Text(gymString(if (playing) R.string.exercise_stop_animation else R.string.exercise_play_animation))
        }
        asset == null -> Text(gymString(R.string.exercise_no_visual), style = MaterialTheme.typography.bodySmall)
    }
}

/** Platform GIF fallback on Android 8.0 and 8.1. Timers are tied to Drawable attachment and the screen lifecycle. */
@Suppress("DEPRECATION")
private class GifDrawable(private val movie: Movie) : Drawable(), Animatable {
    private var running = false
    private var startedAt = 0L
    private val tick = Runnable { invalidateSelf() }

    override fun getIntrinsicWidth() = movie.width()
    override fun getIntrinsicHeight() = movie.height()
    override fun isRunning() = running
    override fun start() {
        if (running) return
        running = true
        startedAt = SystemClock.uptimeMillis()
        invalidateSelf()
    }

    override fun stop() {
        running = false
        unscheduleSelf(tick)
    }

    override fun draw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val progress = if (running) (now - startedAt) % movie.duration().coerceAtLeast(1) else 0L
        movie.setTime(progress.toInt())
        val state = canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width().toFloat() / intrinsicWidth, bounds.height().toFloat() / intrinsicHeight)
        movie.draw(canvas, 0f, 0f)
        canvas.restoreToCount(state)
        if (running) scheduleSelf(tick, now + 33)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Drawable opacity is unused")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
