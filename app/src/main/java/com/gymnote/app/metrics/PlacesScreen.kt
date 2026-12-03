package com.gymnote.app.metrics

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.withTransaction
import com.gymnote.app.data.Gym
import com.gymnote.app.data.GymDatabase

@Composable
fun PlacesScreen(db: GymDatabase) {
    val dao = db.dao()
    val gyms by remember(db) { dao.gyms() }.collectAsStateWithLifecycle(emptyList())
    val write = WriteAction()
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    Page {
        TextButton(onClick = { editor = "new" }) { Text("＋ 장소 추가") }
        if (gyms.isEmpty()) Hint("등록한 장소가 없습니다.")
        gyms.forEach { gym ->
            LineItem(gym.name, if (gym.isDefault) "기본 장소" else "", action = { editor = gym.id })
            Hint("바벨 ${(gym.barMg / 1_000_000.0).fmt(3)} kg · ${FitnessMath.inventory(gym.plates)?.size ?: 0}종 원판")
            TextButton(onClick = { editor = gym.id }) { Text("장소·장비 편집") }
            HorizontalDivider()
        }
        Hint("기기마다 표시 중량과 실제 저항이 다를 수 있으며, 장소별 기록을 비교할 수 있습니다.")
    }
    editor?.let { id ->
        val row = gyms.firstOrNull { it.id == id }
        PlaceEditor(row, { editor = null }) { changed ->
            write {
                db.withTransaction {
                    if (changed.isDefault) dao.clearDefaultGym()
                    dao.save(changed)
                }
                editor = null
            }
        }
    }
}

@Composable
private fun PlaceEditor(initial: Gym?, close: () -> Unit, save: (Gym) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var bar by rememberSaveable { mutableStateOf((initial?.barMg?.div(1_000_000.0) ?: 20.0).fmt(3)) }
    var plates by rememberSaveable { mutableStateOf(initial?.plates.orEmpty()) }
    var default by rememberSaveable { mutableStateOf(initial?.isDefault ?: false) }
    val grams = FitnessMath.grams(bar)
    val valid = name.isNotBlank() && grams != null && FitnessMath.inventory(plates) != null
    AlertDialog(onDismissRequest = close, title = { Text(if (initial == null) "장소 추가" else "장소 편집") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Field("장소 이름", name, { name = it })
                Field("바벨 중량 (kg)", bar, { bar = it }, true)
                Field("원판 kg:개수", plates, { plates = it })
                Hint("양쪽 총수량을 ‘20:2, 5:4’와 같이 입력하세요.")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("기본 장소")
                    Switch(default, { default = it })
                }
            }
        }, dismissButton = { TextButton(onClick = close) { Text("취소") } },
        confirmButton = { TextButton(enabled = valid, onClick = {
            val row = initial ?: Gym(name = name.trim())
            save(row.copy(name = name.trim(), barMg = requireNotNull(grams) * 1000L, plates = plates.trim(), isDefault = default))
        }) { Text("저장") } })
}
