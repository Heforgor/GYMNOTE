package com.gymnote.app.training

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gymnote.app.R
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.ExerciseMediaStore
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.InvalidExerciseMedia
import com.gymnote.app.ui.displayMuscles
import com.gymnote.app.ui.displayName
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.optionLabel

@Composable
internal fun CustomExerciseMedia(id: String) {
    val context = LocalContext.current
    val store = remember(context) { ExerciseMediaStore.get(context) }
    val visual = rememberExerciseVisuals()[id]
    val write = rememberWrite()
    var busy by remember(id) { mutableStateOf(false) }
    var removing by remember(id) { mutableStateOf<Boolean?>(null) }
    fun update(gif: Boolean, uri: android.net.Uri?) {
        if (busy) return
        busy = true
        write {
            try {
                store.changeCustomMedia(id, gif, uri?.let {
                    { requireNotNull(context.contentResolver.openInputStream(it)) { "선택한 파일을 열 수 없습니다." } }
                })
            } catch (_: InvalidExerciseMedia) {
                error("운동 이미지와 GIF는 각각 4MB 이하 파일을 선택하세요.")
            } finally {
                busy = false
            }
        }
    }
    val image = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) update(false, uri)
    }
    val gif = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) update(true, uri)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ExerciseThumbnail(visual, 64.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(enabled = !busy, onClick = { image.launch(arrayOf("image/jpeg", "image/png", "image/webp")) }) {
                Text(if (visual?.image != null) "사진 교체" else "사진 추가")
            }
            if (visual?.image != null) TextButton(enabled = !busy, onClick = { removing = false }) { Text("사진 삭제") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(enabled = !busy, onClick = { gif.launch(arrayOf("image/gif")) }) {
                Text(if (visual?.gif != null) "GIF 교체" else "GIF 추가")
            }
            if (visual?.gif != null) TextButton(enabled = !busy, onClick = { removing = true }) { Text("GIF 삭제") }
        }
    }
    removing?.let { isGif ->
        Confirm(if (isGif) "GIF 삭제" else "사진 삭제", "이 운동에 등록한 미디어를 삭제할까요?",
            { removing = null }, { removing = null; update(isGif, null) }, gymString(R.string.delete))
    }
}

@Composable
internal fun MergeCustomExercise(
    db: GymDatabase, source: Exercise, targets: List<Exercise>, close: () -> Unit, complete: (String) -> Unit,
) {
    val context = LocalContext.current
    var target by remember(source.id) { mutableStateOf<Exercise?>(null) }
    var busy by remember(source.id) { mutableStateOf(false) }
    val write = rememberWrite()
    val selected = target
    if (selected == null) {
        MergeExercisePicker(targets, close) { target = it }
    } else {
        var count by remember(db, source.id, selected.id) { mutableStateOf<Int?>(null) }
        LaunchedEffect(db, source.id, selected.id) {
            count = db.dao().countMergeWorkouts(source.id)
        }
        val visuals = rememberExerciseVisuals()
        val title = selected.displayName()
        TrainingActionSheet(title, { if (!busy) target = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ExerciseVisualPreview(visuals[selected.id], selected.id, title)
                Text(gymString(R.string.catalog_primary_value, displayMuscles(selected.primaryMuscle).ifBlank { "—" }))
                Text(gymString(R.string.catalog_secondary_value, displayMuscles(selected.secondaryMuscle).ifBlank { "—" }))
                if (selected.equipment.isNotBlank()) Text(gymString(R.string.catalog_equipment_value, optionLabel(selected.equipment)))
                Text("${source.displayName()} → $title")
                count?.let { Text("연결할 과거 운동 기록 ${it}개") }
                Text("세트, 날짜, 메모와 루틴이 대상 종목에 연결됩니다.", style = MaterialTheme.typography.bodySmall)
                if (source.weightMode != selected.weightMode) {
                    Text("대상 종목의 중량 계산 방식이 적용됩니다. 저장된 중량과 횟수는 유지됩니다.",
                        style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(enabled = !busy, onClick = close) { Text(gymString(R.string.cancel)) }
                    Button(enabled = !busy && count != null, onClick = {
                        busy = true
                        write {
                            try {
                                val media = stageMergedExerciseMedia(context, source.id)
                                val updated = ExerciseMerges(db).merge(source.id, selected.id, media)
                                complete("운동 기록 ${updated}개를 ‘$title’에 연결했습니다.")
                            } finally {
                                busy = false
                            }
                        }
                    }) { Text("병합 확인") }
                }
            }
        }
    }
}
