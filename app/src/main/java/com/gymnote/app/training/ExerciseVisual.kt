package com.gymnote.app.training

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.util.LruCache
import android.widget.ImageView
import androidx.compose.foundation.Image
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.R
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
    suspend fun image(file: File, maxPixels: Int, cache: Boolean, neutralizeBackdrop: Boolean = false): Bitmap? = withContext(decoding) {
        val key = "${file.path}@$maxPixels:$neutralizeBackdrop"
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
            BitmapFactory.decodeFile(file.path, options)?.let { decoded ->
                if (neutralizeBackdrop) transparentBackdrop(decoded) else decoded
            }?.also { if (cache) thumbnails.put(key, it) }
        } catch (_: IOException) {
            null
        }
    }

    fun transparentBackdrop(bitmap: Bitmap): Bitmap {
        val d = WorkoutDesign
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        if (pixels.any { android.graphics.Color.alpha(it) < 255 }) return bitmap
        val corners = listOf(0, width - 1, pixels.size - width, pixels.lastIndex)
        val lightCorners = corners.count {
            val pixel = pixels[it]
            val red = android.graphics.Color.red(pixel)
            val green = android.graphics.Color.green(pixel)
            val blue = android.graphics.Color.blue(pixel)
            val low = minOf(red, green, blue)
            low >= d.backdropSolid && maxOf(red, green, blue) - low <= d.backdropMaxChroma
        }
        if (lightCorners < 3) return bitmap
        val visited = BooleanArray(pixels.size)
        val queue = IntArray(pixels.size)
        var read = 0
        var write = 0
        fun enqueue(index: Int) {
            if (visited[index]) return
            visited[index] = true
            val pixel = pixels[index]
            val alpha = android.graphics.Color.alpha(pixel)
            if (alpha != 0) {
                val red = android.graphics.Color.red(pixel)
                val green = android.graphics.Color.green(pixel)
                val blue = android.graphics.Color.blue(pixel)
                val low = minOf(red, green, blue)
                if (low < d.backdropMin || maxOf(red, green, blue) - low > d.backdropMaxChroma) return
                val remaining = (d.backdropSolid - low).toFloat() /
                    (d.backdropSolid - d.backdropMin).coerceAtLeast(1)
                pixels[index] = (pixel and 0x00FFFFFF) or ((alpha * remaining.coerceIn(0f, 1f)).toInt() shl 24)
            }
            queue[write++] = index
        }
        for (x in 0 until width) {
            enqueue(x)
            enqueue((height - 1) * width + x)
        }
        for (y in 0 until height) {
            enqueue(y * width)
            enqueue(y * width + width - 1)
        }
        while (read < write) {
            val index = queue[read++]
            val column = index % width
            if (column > 0) enqueue(index - 1)
            if (column + 1 < width) enqueue(index + 1)
            if (index >= width) enqueue(index - width)
            if (index + width < pixels.size) enqueue(index + width)
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    private val animations = LruCache<String, WorkoutGifFrames>(2)

    suspend fun workoutAnimation(file: File, loop: Boolean): Drawable? = withContext(decoding) {
        val key = "${file.absolutePath}:${file.length()}:${file.lastModified()}"
        try {
            val frames = animations.get(key) ?: WorkoutGifFrames.read(file.readBytes(), customSize = file.name == "custom.gif").also {
                it.bitmap(0)
                animations.put(key, it)
            }
            WorkoutGifDrawable(frames, transparentBackdrop(frames.bitmap(0)), loop, ::transparentBackdrop)
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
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
internal fun ExerciseThumbnail(
    asset: ExerciseVisualAsset?, size: Dp, modifier: Modifier = Modifier, neutralizeBackdrop: Boolean = true
) {
    val pixels = with(LocalDensity.current) { size.roundToPx().coerceAtLeast(1) }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        ExerciseStill(asset?.thumbnail, pixels, cache = true, fallback = asset?.image,
            neutralizeBackdrop = neutralizeBackdrop)
    }
}

@Composable
private fun ExerciseStill(
    path: File?, pixels: Int, cache: Boolean, fallback: File? = null, neutralizeBackdrop: Boolean = false
) {
    key(path, pixels, fallback, neutralizeBackdrop) {
        val bitmap by produceState<Bitmap?>(null) {
            value = path?.let { VisualAssets.image(it, pixels, cache, neutralizeBackdrop) }
                ?: fallback?.takeUnless { it == path }?.let { VisualAssets.image(it, pixels, cache, neutralizeBackdrop) }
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
internal fun WorkoutEntryAnimation(asset: ExerciseVisualAsset?, title: String, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val pixels = with(LocalDensity.current) { maxHeight.roundToPx().coerceAtLeast(1) }
        key(asset?.gif) {
            val animation by produceState<Drawable?>(null) {
                value = asset?.gif?.let { VisualAssets.workoutAnimation(it, loop = true) }
            }
            val frame = animation
            if (frame != null) ExerciseAnimationFrame(frame, title)
            else if (asset != null) ExerciseStill(asset.image ?: asset.thumbnail, pixels, cache = true,
                neutralizeBackdrop = true)
        }
    }
}

@Composable
private fun ExerciseAnimationFrame(frame: Drawable, title: String) {
    LifecycleResumeEffect(frame) {
        (frame as? Animatable)?.start()
        onPauseOrDispose { (frame as? Animatable)?.stop() }
    }
    AndroidView(factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
        modifier = Modifier.fillMaxSize().testTag("exercise-gif"), update = {
            it.contentDescription = title
            if (it.drawable !== frame) it.setImageDrawable(frame)
        })
}

@Composable
internal fun ExerciseVisualPreview(
    asset: ExerciseVisualAsset?, exerciseId: String, title: String,
    playbackControl: (@Composable (Boolean, () -> Unit) -> Unit)? = null,
) {
    var playing by rememberSaveable(exerciseId) { mutableStateOf(false) }
    key(exerciseId, asset?.gif, playing) {
        var playbackFailed by remember { mutableStateOf(false) }
        val animation by produceState<Drawable?>(null) {
            if (playing) asset?.gif?.let { file ->
                value = VisualAssets.workoutAnimation(file, loop = false)
                playbackFailed = value == null
            }
        }
        val frame = animation
        val size = if (asset == null) 64.dp else 208.dp
        val pixels = with(LocalDensity.current) { size.roundToPx().coerceAtLeast(1) }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.size(size).clip(RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center) {
                if (frame != null) {
                    ExerciseAnimationFrame(frame, title)
                } else {
                    ExerciseStill(asset?.image ?: asset?.thumbnail, pixels, cache = true, neutralizeBackdrop = true)
                }
            }
        }
        if (playbackFailed) Text(gymString(R.string.exercise_play_failed), style = MaterialTheme.typography.bodySmall)
    }
    when {
        asset?.gif != null -> {
            val toggle = { playing = !playing }
            if (playbackControl != null) playbackControl(playing, toggle)
            else TextButton(onClick = toggle) {
                Text(gymString(if (playing) R.string.exercise_stop_animation else R.string.exercise_play_animation))
            }
        }
        asset == null -> Text(gymString(R.string.exercise_no_visual), style = MaterialTheme.typography.bodySmall)
    }
}


