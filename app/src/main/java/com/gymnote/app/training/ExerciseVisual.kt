package com.gymnote.app.training

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.util.LruCache
import android.widget.ImageView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.R
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.ExerciseMediaStore
import com.gymnote.app.data.ExerciseVisualAsset
import com.gymnote.app.data.WorkoutGuidePose
import com.gymnote.app.data.catalogDuplicateSources
import com.gymnote.app.ui.GymMotion
import com.gymnote.app.ui.displayMuscles
import com.gymnote.app.ui.gymString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds

private object VisualAssets {
    private val decoding = Dispatchers.IO.limitedParallelism(2)
    private val posters = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    suspend fun poster(asset: ExerciseVisualAsset): Bitmap? = withContext(decoding) {
        val key = "${asset.image?.path}|${asset.gif?.path}"
        posters.get(key)?.let { return@withContext it }
        val catalog = asset.gif?.name?.matches(catalogGif) == true || asset.image?.name?.matches(catalogJpeg) == true
        val opening = asset.gif?.let(::openingPose)
        val still = opening ?: asset.image?.let { decode(it, 768) }
            ?: asset.gif?.let { decode(it, 768) }
        still?.let { frame ->
            val fitted = fit(frame, 768)
            val data = IntArray(fitted.width * fitted.height)
            fitted.getPixels(data, 0, fitted.width, 0, 0, fitted.width, fitted.height)
            val poster = if (ExercisePosterMatte.apply(data, fitted.width, fitted.height, enclosed = catalog)) {
                Bitmap.createBitmap(data, fitted.width, fitted.height, Bitmap.Config.ARGB_8888)
            } else fitted
            posters.put(key, poster)
            poster
        }
    }

    private val catalogGif = Regex("[0-9]{4}\\.gif")
    private val catalogJpeg = Regex("[0-9]{4}\\.jpg")

    private fun decode(file: File, size: Int): Bitmap? = try {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, options)
        if (options.outWidth < 1 || options.outHeight < 1) null else {
            val longest = maxOf(options.outWidth, options.outHeight)
            var sample = 1
            while (longest / (sample * 2) >= size) sample *= 2
            options.inJustDecodeBounds = false
            options.inSampleSize = sample
            BitmapFactory.decodeFile(file.path, options)
        }
    } catch (_: IOException) { null }

    private fun openingPose(file: File): Bitmap? = try {
        val frames = WorkoutGifFrames.read(file.readBytes(), customSize = !file.name.matches(catalogGif))
        val last = (frames.count - 1).coerceAtMost(52)
        val candidates = ((0..minOf(last, 12)).toList() + (16..last step 4).toList() + last).distinct()
        val masks = candidates.map { index -> silhouette(frames.bitmap(index)) }
        if (frames.count == 1 && file.name.matches(catalogGif)) null
        else exerciseStartPose(masks)?.let { frames.bitmap(candidates[it]) }
    } catch (_: IOException) { null }
      catch (_: IllegalArgumentException) { null }

    private fun silhouette(frame: Bitmap): BooleanArray {
        // Use a fixed grid so thin JPEG/GIF border noise has little effect on pose comparison.
        val side = 48
        val scaled = Bitmap.createScaledBitmap(frame, side, side, true)
        val data = IntArray(side * side)
        scaled.getPixels(data, 0, side, 0, 0, side, side)
        if (scaled !== frame) scaled.recycle()
        return BooleanArray(data.size) { index ->
            val p = data[index]
            p ushr 24 >= 128 && minOf((p ushr 16) and 255, (p ushr 8) and 255, p and 255) <= 221
        }
    }

    private fun fit(frame: Bitmap, size: Int): Bitmap {
        val longest = maxOf(frame.width, frame.height)
        if (longest <= size) return frame
        return Bitmap.createScaledBitmap(frame, (frame.width * size / longest).coerceAtLeast(1),
            (frame.height * size / longest).coerceAtLeast(1), true)
    }

    suspend fun workoutAnimation(file: File): Drawable? = withContext(decoding) {
        try {
            if (Build.VERSION.SDK_INT >= 28) {
                ImageDecoder.decodeDrawable(ImageDecoder.createSource(file))
            } else {
                val frames = WorkoutGifFrames.read(file.readBytes(), customSize = !file.name.matches(catalogGif))
                WorkoutGifDrawable(frames, frames.bitmap(0), loop = false)
            }
        } catch (_: IOException) { null }
          catch (_: IllegalArgumentException) { null }
    }
}

@Composable
internal fun rememberExerciseVisuals(): Map<String, ExerciseVisualAsset> {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { ExerciseMediaStore.get(context) }
    LaunchedEffect(store) { store.load() }
    val assets = store.assets.collectAsStateWithLifecycle().value
    var guide by remember(context) { mutableStateOf(emptyMap<String, WorkoutGuidePose>()) }
    LaunchedEffect(context) { guide = WorkoutGuideArtwork.load(context) }
    return remember(assets, guide) {
        val resolved = assets.toMutableMap()
        for ((oldId, canonicalId) in catalogDuplicateSources) {
            val original = assets[oldId] ?: continue
            val current = resolved[canonicalId] ?: ExerciseVisualAsset()
            resolved[canonicalId] = current.copy(image = current.image ?: original.image, gif = current.gif ?: original.gif)
        }
        // Starter and catalog IDs for the same movement may have media on either entry.
        for ((starter, catalog) in listOf(
            "gymnote-lat-pulldown" to "exercises-dataset:0150",
            "gymnote-pull-up" to "exercises-dataset:0652",
            "gymnote-chin-up" to "exercises-dataset:1326",
        )) {
            fun retainExisting(id: String, other: String) {
                if (id !in resolved) resolved[other]?.let { resolved[id] = it }
            }
            retainExisting(starter, catalog)
            retainExisting(catalog, starter)
        }
        for ((id, pose) in guide) {
            val original = resolved[id] ?: ExerciseVisualAsset()
            resolved[id] = if (pose.fallbackOnly) original.copy(substituteGuide = pose) else original.copy(guide = pose)
        }
        resolved
    }
}

@Composable
internal fun ExerciseThumbnail(asset: ExerciseVisualAsset?, size: Dp, modifier: Modifier = Modifier) {
    ExerciseStill(asset, modifier.size(size), guideSize = 224)
}

@Composable
internal fun ExerciseStill(
    asset: ExerciseVisualAsset?, modifier: Modifier = Modifier, guideSize: Int = 512,
    onImageClick: (() -> Unit)? = null,
) {
    val light = MaterialTheme.colorScheme.background.luminance() > .5f
    val image = key(asset, light, guideSize) {
        val bitmap by produceState<Bitmap?>(null) {
            value = asset?.guide?.let { WorkoutGuideArtwork.render(it, 1, guideSize, light) }
                ?: asset?.let { VisualAssets.poster(it) }
                ?: asset?.substituteGuide?.let { WorkoutGuideArtwork.render(it, 1, guideSize, light) }
        }
        bitmap
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        if (image == null) {
            Icon(painterResource(R.drawable.ic_exercise_placeholder), contentDescription = null,
                modifier = Modifier.fillMaxSize(.58f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val interactive = if (onImageClick == null) Modifier else Modifier.clickable(
                role = Role.Button, onClickLabel = gymString(R.string.exercise_visual), onClick = onImageClick,
            )
            Image(image.asImageBitmap(), contentDescription = null,
                modifier = Modifier.fillMaxSize().then(interactive).testTag("exercise-still"), contentScale = ContentScale.Fit)
        }
    }
}

@Composable
internal fun ZoomableExerciseThumbnail(
    exercise: Exercise, title: String, asset: ExerciseVisualAsset?, modifier: Modifier, guideSize: Int = 224,
) {
    var showing by remember(exercise.id, asset) { mutableStateOf(false) }
    ExerciseStill(asset, modifier, guideSize) { showing = true }
    if (showing && asset != null) ExerciseImageDialog(exercise, title, asset) { showing = false }
}

@Composable
private fun ExerciseImageDialog(exercise: Exercise, title: String, asset: ExerciseVisualAsset, close: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val gif = asset.gif
    var playing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    val dismiss = {
        playing = false
        visible.targetState = false
    }
    LaunchedEffect(visible.isIdle, visible.targetState) {
        if (visible.isIdle && !visible.targetState) close()
    }

    val animation = key(gif, playing) {
        val drawable by produceState<Drawable?>(null) {
            if (playing && gif != null) {
                value = VisualAssets.workoutAnimation(gif)
                failed = value == null
            }
        }
        drawable
    }
    Dialog(onDismissRequest = dismiss) {
        AnimatedVisibility(visibleState = visible,
            enter = fadeIn(tween(GymMotion.popup)) + scaleIn(tween(GymMotion.popup), initialScale = .94f),
            exit = fadeOut(tween(GymMotion.popup)) + scaleOut(tween(GymMotion.popup), targetScale = .94f),
        ) {
            Surface(shape = RoundedCornerShape(WorkoutEntryDesign.sheetCorner), color = colors.surface,
                modifier = Modifier.fillMaxWidth()) {
                BoxWithConstraints {
                    val imageHeight = (this.maxHeight * .55f).coerceAtMost(360.dp)
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            val closeLabel = gymString(R.string.close)
                            IconButton(onClick = dismiss, modifier = Modifier.semantics { contentDescription = closeLabel }) {
                                EntryMark("close", colors.onSurface, Modifier.size(20.dp))
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(imageHeight)) {
                            if (playing && animation != null) ExerciseAnimationFrame(animation, title)
                            else ExerciseStill(asset, Modifier.fillMaxSize())
                        }
                        if (gif != null) {
                            TextButton(onClick = { failed = false; playing = !playing }) {
                                EntryMark(if (playing) "stop" else "play", colors.primary, Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(gymString(if (playing) R.string.exercise_stop_animation else R.string.exercise_play_animation))
                            }
                        }
                        if (failed) Text(gymString(R.string.exercise_play_failed), style = MaterialTheme.typography.bodySmall)
                        Text(gymString(R.string.catalog_primary_value, displayMuscles(exercise.primaryMuscle).ifBlank { "—" }),
                            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        if (exercise.secondaryMuscle.isNotBlank()) {
                            Text(gymString(R.string.catalog_secondary_value, displayMuscles(exercise.secondaryMuscle)),
                                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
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
        modifier = Modifier.fillMaxSize().testTag("exercise-gif"),
        onRelease = { view ->
            (view.drawable as? Animatable)?.stop()
            view.setImageDrawable(null)
        }, update = {
            it.contentDescription = title
            if (it.drawable !== frame) it.setImageDrawable(frame)
        })
}

@Composable
internal fun ExerciseVisualPreview(
    asset: ExerciseVisualAsset?, exerciseId: String, title: String, gifButton: Boolean = false,
) {
    val light = MaterialTheme.colorScheme.background.luminance() > .5f
    var playing by remember(exerciseId, asset) { mutableStateOf(false) }
    LifecycleResumeEffect(exerciseId, asset) {
        onPauseOrDispose { playing = false }
    }
    val canPlay = asset?.gif != null || asset?.guide != null
    val toggle = { playing = !playing }
    val label = gymString(if (playing) R.string.exercise_stop_animation else R.string.exercise_play_animation)
    var playbackFailed by remember(exerciseId, asset, playing) { mutableStateOf(false) }
    val playback = key(exerciseId, asset, light, playing) {
        val loaded by produceState<ExercisePlayback?>(null) {
            if (playing && asset != null) {
                val poses = if (gifButton && asset.gif != null) null else asset.guide?.let { workoutGuideSequence(it, light) }
                val gif = if (poses == null) asset.gif?.let { VisualAssets.workoutAnimation(it) } else null
                value = ExercisePlayback(poses, gif)
                playbackFailed = poses == null && gif == null
            }
        }
        loaded
    }
    val size = if (asset == null) 64.dp else 208.dp
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.size(size).clip(RoundedCornerShape(6.dp))
            .then(if (canPlay) Modifier.clickable(role = Role.Button, onClickLabel = label, onClick = toggle) else Modifier)
            .testTag("exercise-preview"), contentAlignment = Alignment.Center) {
            val poses = playback?.poses
            val gif = playback?.gif
            when {
                playing && poses != null -> WorkoutGuideAnimation(poses, title)
                playing && gif != null -> ExerciseAnimationFrame(gif, title)
                else -> ExerciseStill(asset, Modifier.fillMaxSize())
            }
            if (canPlay && !playing && !gifButton) {
                Box(Modifier.align(Alignment.BottomEnd).padding(6.dp).size(26.dp)
                    .background(Color.Black.copy(alpha = .72f), CircleShape), contentAlignment = Alignment.Center) {
                    EntryMark("play", Color.White, Modifier.size(12.dp))
                }
            }
        }
    }
    if (gifButton && asset?.gif != null) {
        TextButton(onClick = toggle) {
            if (!playing) EntryMark("play", MaterialTheme.colorScheme.primary, Modifier.size(14.dp))
            Text(label, Modifier.padding(start = if (playing) 0.dp else 6.dp), color = MaterialTheme.colorScheme.primary)
        }
    }
    if (asset == null) Text(gymString(R.string.exercise_no_visual), style = MaterialTheme.typography.bodySmall)
    if (playbackFailed) Text(gymString(R.string.exercise_play_failed), style = MaterialTheme.typography.bodySmall)
}

private data class ExercisePlayback(val poses: List<Bitmap>?, val gif: Drawable?)

private suspend fun workoutGuideSequence(pose: WorkoutGuidePose, light: Boolean): List<Bitmap>? {
    val frames = mutableListOf<Bitmap>()
    for (frame in 1..3) {
        frames += WorkoutGuideArtwork.render(pose, frame, 512, light) ?: return null
    }
    return frames
}

@Composable
private fun WorkoutGuideAnimation(poses: List<Bitmap>, title: String) {
    var frame by remember(poses) { mutableIntStateOf(0) }
    LaunchedEffect(poses) {
        val durations = longArrayOf(460, 310, 460, 310)
        val sequence = intArrayOf(0, 1, 2, 1)
        while (true) {
            for (step in sequence.indices) {
                frame = sequence[step]
                delay(durations[step].milliseconds)
            }
        }
    }
    Image(poses[frame].asImageBitmap(), contentDescription = title,
        modifier = Modifier.fillMaxSize().testTag("exercise-guide-animation"), contentScale = ContentScale.Fit)
}


