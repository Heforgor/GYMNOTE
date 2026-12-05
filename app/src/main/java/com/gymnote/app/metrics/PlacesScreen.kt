package com.gymnote.app.metrics

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.withTransaction
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.MenuAction
import com.gymnote.app.ui.MenuCard
import com.gymnote.app.ui.MenuPage
import com.gymnote.app.ui.MenuSwitch
import com.gymnote.app.R
import com.gymnote.app.data.Gym
import com.gymnote.app.data.GymDatabase

@Composable
fun PlacesScreen(db: GymDatabase) {
    val dao = db.dao()
    val gyms by remember(db) { dao.gyms() }.collectAsStateWithLifecycle(emptyList())
    val write = WriteAction()
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    MenuPage {
        MenuCard { MenuAction(gymString(R.string.add_gym), "gym") { editor = "new" } }
        if (gyms.isEmpty()) Hint(gymString(R.string.gyms_empty))
        gyms.forEach { gym ->
            MenuCard {
                val gear = "바벨 ${(gym.barMg / 1_000_000.0).fmt(3)} kg · ${FitnessMath.inventory(gym.plates)?.size ?: 0}종 원판"
                MenuAction(gym.name, "gym", value = if (gym.isDefault) "기본 장소" else "", detail = gear) { editor = gym.id }
            }
        }
        Hint(gymString(R.string.equipment_note))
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
                Field(gymString(R.string.gym_name), name, { name = it })
                Field(gymString(R.string.barbell_mass), bar, { bar = it }, true)
                Field(gymString(R.string.plate_stock), plates, { plates = it })
                Hint(gymString(R.string.plate_quantity_explanation))
                MenuSwitch(gymString(R.string.default_gym), "gym", default) { default = it }
            }
        }, dismissButton = { TextButton(onClick = close) { Text(gymString(R.string.cancel)) } },
        confirmButton = { TextButton(enabled = valid, onClick = {
            val row = initial ?: Gym(name = name.trim())
            save(row.copy(name = name.trim(), barMg = requireNotNull(grams) * 1000L, plates = plates.trim(), isDefault = default))
        }) { Text(gymString(R.string.save)) } })
}
