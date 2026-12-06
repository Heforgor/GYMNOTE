package com.gymnote.app.training

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import com.gymnote.app.R
import com.gymnote.app.data.WorkoutExercise
import com.gymnote.app.data.WorkoutSet
import com.gymnote.app.ui.gymString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock

internal data class MuscleLoad(val primary: Float = 0f, val secondary: Float = 0f) {
    fun opacity(): Float {
        fun blend(low: Float, high: Float, fraction: Float) = low + (high - low) * fraction.coerceIn(0f, 1f)
        val d = WorkoutDesign
        val load = primary + secondary * d.secondaryWeight
        val alpha = when {
            load <= 0f -> 0f
            load <= d.lightLoad -> blend(d.minimumAlpha, d.lightAlpha, load / d.lightLoad)
            load <= d.mediumLoad -> blend(d.lightAlpha, d.mediumAlpha, (load - d.lightLoad) / (d.mediumLoad - d.lightLoad))
            else -> blend(d.mediumAlpha, d.maxAlpha, (load - d.mediumLoad) / (d.fullLoad - d.mediumLoad))
        }
        return alpha * if (primary > 0f) 1f else d.secondaryWeight
    }
}

// 기존 카탈로그 분류를 전·후면 모델의 부위 코드로 연결한다.
private val muscleGroups = mapOf(
    "가슴" to setOf("CHEST"), "가슴 상부" to setOf("CHEST"),
    "등" to setOf("LATS", "RHOMBOIDS", "TRAPEZIUS"),
    "광배근" to setOf("LATS"), "능형근" to setOf("RHOMBOIDS"),
    "등 상부" to setOf("RHOMBOIDS", "TRAPEZIUS"), "승모근" to setOf("TRAPEZIUS"),
    "견갑거근" to setOf("TRAPEZIUS"), "목" to setOf("TRAPEZIUS"), "흉쇄유돌근" to setOf("TRAPEZIUS"),
    "어깨" to setOf("SHOULDERS_FRONT", "SHOULDERS_SIDE", "SHOULDERS_REAR"),
    "후면 삼각근" to setOf("SHOULDERS_REAR"), "회전근개" to setOf("SHOULDERS_REAR"),
    "이두" to setOf("BICEPS"), "상완근" to setOf("BICEPS"), "상완" to setOf("BICEPS", "TRICEPS"),
    "삼두" to setOf("TRICEPS"), "전완" to setOf("FOREARMS"),
    "손목" to setOf("FOREARMS"), "손목 신전근" to setOf("FOREARMS"), "손목 굴곡근" to setOf("FOREARMS"),
    "악력 근육" to setOf("FOREARMS"), "손" to setOf("FOREARMS"),
    "복근" to setOf("CORE"), "하복부" to setOf("CORE"), "복사근" to setOf("OBLIQUES"),
    "코어" to setOf("CORE", "OBLIQUES", "BACK_LOWER"),
    "허리" to setOf("BACK_LOWER"), "척추" to setOf("BACK_LOWER"),
    "대퇴사두" to setOf("QUADS"), "둔근" to setOf("GLUTES"), "햄스트링" to setOf("HAMSTRINGS"),
    "내전근" to setOf("ADDUCTORS"), "허벅지 안쪽" to setOf("ADDUCTORS"), "서혜부" to setOf("ADDUCTORS"),
    "외전근" to setOf("ABDUCTORS"),
    "종아리" to setOf("CALVES"), "가자미근" to setOf("CALVES"), "전경골근" to setOf("SHINS")
)

internal fun workoutMuscleGroups(value: String): Set<String> =
    muscles(value).flatMap { muscleGroups[it].orEmpty() }.toSet()

internal fun workoutMuscleLoads(
    items: List<WorkoutExercise>, setsByExercise: Map<String, List<WorkoutSet>>
): Map<String, MuscleLoad> {
    val totals = mutableMapOf<String, MuscleLoad>()
    for (item in items) {
        val sets = setsByExercise[item.id].orEmpty()
        val reps = sets.sumOf { it.reps?.coerceAtLeast(0)?.toLong() ?: 0L }
        val volume = sets.sumOf { set ->
            (set.weightMg ?: 0L).coerceAtLeast(0L) / 1_000_000.0 * (set.reps ?: 0).coerceAtLeast(0)
        }
        val completed = sets.count { it.done }
        val load = sets.size + completed * WorkoutDesign.completedSetLoad +
            reps / WorkoutDesign.repetitionsPerPoint + (volume / WorkoutDesign.volumeKgRepsPerPoint).toFloat()
        if (load <= 0f) continue
        val primary = workoutMuscleGroups(item.primaryMuscle)
        val secondary = workoutMuscleGroups(item.secondaryMuscle) - primary
        for (muscle in primary) {
            val before = totals[muscle] ?: MuscleLoad()
            totals[muscle] = before.copy(primary = before.primary + load)
        }
        for (muscle in secondary) {
            val before = totals[muscle] ?: MuscleLoad()
            totals[muscle] = before.copy(secondary = before.secondary + load)
        }
    }
    return totals
}

private data class MuscleMask(val region: String, val path: Path)
private data class AnatomyFigure(val base: ImageBitmap, val offset: IntOffset, val outline: Path, val masks: List<MuscleMask>)
private val anatomyLock = kotlinx.coroutines.sync.Mutex()
private var anatomyArt: List<AnatomyFigure>? = null

private fun AssetManager.readFigure(source: Bitmap, view: String, cropX: Int): AnatomyFigure =
    open("workout_anatomy/approved-$view.tsv").bufferedReader().useLines { lines ->
        val paths = lines.filter(String::isNotBlank).map { line ->
            val (region, svgPath) = line.split('\t', limit = 2)
            MuscleMask(region, PathParser().parsePathString(svgPath).toPath())
        }.toList()
        val d = WorkoutDesign
        val top = d.bodyCropTop.toInt()
        val base = Bitmap.createBitmap(source, cropX, top, d.bodyCropWidth.toInt(), d.bodyCropHeight.toInt())
        val outline = paths.single { it.region == "outline" }.path
        var occupied = Path()
        val masks = paths.filterNot { it.region == "outline" }.map { mask ->
            val inside = Path.combine(PathOperation.Intersect, outline, mask.path)
            // 겹치는 경계에서도 같은 픽셀이 두 부위에 중복으로 속하지 않게 한다.
            val exclusive = Path.combine(PathOperation.Difference, inside, occupied)
            occupied = Path.combine(PathOperation.Union, occupied, exclusive)
            mask.copy(path = exclusive)
        }
        AnatomyFigure(base.asImageBitmap(), IntOffset(cropX, top), outline, masks)
    }

// 승인 PNG의 원본 명암을 유지한다. 앞면과 뒷면은 별도 윤곽·근육 좌표를 사용한다.
private suspend fun AssetManager.approvedAnatomy(): List<AnatomyFigure> = withContext(Dispatchers.IO) {
    anatomyLock.withLock {
        anatomyArt ?: run {
            val bytes = java.io.ByteArrayOutputStream()
            repeat(8) { index ->
                open("workout_anatomy/approved-$index.b64").use { chunk ->
                    android.util.Base64InputStream(chunk, Base64.DEFAULT).use { it.copyTo(bytes) }
                }
            }
            val raster = bytes.toByteArray()
            val source = requireNotNull(BitmapFactory.decodeByteArray(raster, 0, raster.size))
            listOf(
                readFigure(source, "front", WorkoutDesign.bodyFrontLeft.toInt()),
                readFigure(source, "back", WorkoutDesign.bodyBackLeft.toInt()),
            ).also { anatomyArt = it }
        }
    }
}

@Composable
internal fun WorkoutAnatomy(
    loads: Map<String, MuscleLoad>,
    modifier: Modifier = Modifier,
    height: Dp = WorkoutDesign.bodyHeight,
    gap: Dp = WorkoutDesign.bodyGap,
    showNote: Boolean = true,
) {
    val assets = LocalContext.current.applicationContext.assets
    var failed by remember(assets) { mutableStateOf(false) }
    var art by remember(assets) { mutableStateOf<List<AnatomyFigure>?>(null) }
    LaunchedEffect(assets) {
        art = try {
            assets.approvedAnatomy()
        } catch (_: java.io.IOException) {
            failed = true
            null
        } catch (_: IllegalArgumentException) {
            failed = true
            null
        }
    }
    val d = WorkoutDesign
    val grayscale = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) }
    Column(modifier.fillMaxWidth().padding(top = d.bodyTop, bottom = d.bodyBottom),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().padding(horizontal = d.inset).height(height),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically) {
            art?.forEach { figure ->
                Canvas(Modifier.weight(1f).fillMaxHeight()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
                    val fit = minOf(size.width / d.bodyCropWidth, size.height / d.bodyCropHeight)
                    val left = (size.width - d.bodyCropWidth * fit) / 2 - figure.offset.x * fit
                    val top = (size.height - d.bodyCropHeight * fit) / 2 - figure.offset.y * fit
                    withTransform({ translate(left, top); scale(fit, fit, Offset.Zero) }) {
                        clipPath(figure.outline) {
                            val bounds = IntSize(figure.base.width, figure.base.height)
                            drawImage(figure.base, dstOffset = figure.offset, dstSize = bounds, colorFilter = grayscale)
                            for (mask in figure.masks) {
                                val opacity = loads[mask.region]?.opacity() ?: continue
                                drawPath(mask.path, d.muscleColor, alpha = opacity, blendMode = BlendMode.Color)
                            }
                            // 마스크 끝의 안티앨리어싱도 원본 인체의 알파 밖으로 나오지 않게 한다.
                            if (loads.isNotEmpty()) drawImage(figure.base, dstOffset = figure.offset,
                                dstSize = bounds, blendMode = BlendMode.DstIn)
                        }
                    }
                }
            }
            if (failed) Text(gymString(R.string.workout_anatomy_missing), color = d.muted)
        }
        if (showNote) Text(gymString(R.string.workout_anatomy_note), color = d.muted,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = d.noteSize))
    }
}
