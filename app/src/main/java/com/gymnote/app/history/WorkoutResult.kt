package com.gymnote.app.history

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import com.gymnote.app.training.WorkoutDesign
import com.gymnote.app.ui.GymMotion
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.withTransaction
import com.gymnote.app.ui.gymString
import com.gymnote.app.R
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Workout
import com.gymnote.app.training.EditText
import com.gymnote.app.training.rememberWrite
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Composable
internal fun RatingRow(rating: Int?, enabled: Boolean = true, compact: Boolean = false, choose: (Int?) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        for (value in 1..5) {
            TextButton(onClick = { choose(value.takeUnless { it == rating }) }, enabled = enabled,
                modifier = Modifier.size(if (compact) 44.dp else 48.dp).semantics { contentDescription = "평가 ${value}점" },
                contentPadding = PaddingValues(0.dp)) {
                val filled = value <= (rating ?: 0)
                val color by animateColorAsState(if (filled) WorkoutDesign.accent else WorkoutDesign.muted,
                    tween(GymMotion.pulse), label = "Rating color")
                val scale by animateFloatAsState(if (value == rating) 1.08f else 1f,
                    tween(GymMotion.pulse), label = "Rating scale")
                CompletionIcon(CompletionGlyph.Star, color, Modifier.size(if (compact) 27.dp else 31.dp).graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                })
            }
        }
    }
}

@Composable
fun WorkoutResultScreen(
    db: GymDatabase, workoutId: String, onHome: () -> Unit, onEnterWeight: (String) -> Unit = {},
) {
    val dao = db.dao()
    val workouts by remember(db) { dao.workouts() }.collectAsStateWithLifecycle(emptyList())
    val settings by remember(db) { dao.settings() }.collectAsStateWithLifecycle(emptyList())
    val opts = settings.historyOptions()
    val row = workouts.find { it.id == workoutId && it.status == "FINISHED" && it.deletedAt == null }
    var detail by rememberSaveable { mutableStateOf(false) }
    var editTitle by rememberSaveable { mutableStateOf(false) }
    var memoDraft by rememberSaveable(workoutId) { mutableStateOf<String?>(null) }
    val memoLock = remember(workoutId) { Mutex() }
    val write = rememberWrite()
    suspend fun saveResult(transform: (Workout) -> Workout) {
        db.withTransaction {
            val latest = requireNotNull(dao.workout(workoutId)?.takeIf { it.status == "FINISHED" && it.deletedAt == null })
            val updated = transform(latest)
            if (updated != latest) dao.save(updated.copy(updatedAt = System.currentTimeMillis()))
        }
    }
    suspend fun saveMemo() = memoLock.withLock {
        val memo = memoDraft ?: return@withLock
        saveResult { it.copy(memo = memo) }
        if (memoDraft == memo) memoDraft = null
    }
    BackHandler {
        if (detail) detail = false else write {
            saveMemo()
            onHome()
        }
    }
    if (detail) {
        HistoryDetail(db, workoutId, opts, { detail = false }, onEnterWeight = onEnterWeight)
    } else if (row != null) {
        WorkoutCompletionContent(
            workout = row,
            clock = clockLabel(row, opts),
            memo = memoDraft ?: row.memo,
            onEditTitle = { editTitle = true },
            onRate = { rating -> write { saveResult { it.copy(rating = rating) } } },
            onMemo = { memo ->
                memoDraft = memo
                write { saveMemo() }
            },
            onDetails = { write { saveMemo(); detail = true } },
            onHome = { write { saveMemo(); onHome() } }
        )
    }
    if (row != null && editTitle) EditText(gymString(R.string.workout_name), row.title, { editTitle = false }) { title ->
        write {
            saveResult { it.copy(title = title) }
            editTitle = false
        }
    }
}


