package com.gymnote.app.metrics

import android.app.DatePickerDialog
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.ui.gymString
import com.gymnote.app.R
import com.gymnote.app.data.BodyRecord
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.training.NoteAttachment
import com.gymnote.app.training.copyAttachment
import com.gymnote.app.training.attachmentFile
import com.gymnote.app.training.TitleBar
import com.gymnote.app.training.Confirm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun BodyScreen(db: GymDatabase, onFocusChange: (Boolean) -> Unit = {}) {
    val dao = db.dao()
    val all by remember(db) { dao.bodies() }.collectAsStateWithLifecycle(emptyList())
    val prefs = settings(db)
    val unit = prefs["unit"] ?: "kg"
    val mode = prefs["bodyMode"] ?: "차트"
    val write = WriteAction()
    var active by rememberSaveable { mutableStateOf<String?>(null) }
    var delete by remember { mutableStateOf<BodyRecord?>(null) }
    var photo by remember { mutableStateOf<String?>(null) }
    val editing = active != null
    LaunchedEffect(editing) { onFocusChange(editing) }
    if (editing) {
        val record = if (active == "new") null else all.singleOrNull { it.id == active && it.deletedAt == null }
        if (record != null || active == "new") key(active) {
            BodyEditor(db, record, unit) { active = null }
        }
        return
    }
    val items = remember(all) { all.filter { it.deletedAt == null } }
    Column(Modifier.fillMaxSize()) {
        TitleBar(gymString(R.string.body)) { TextButton(onClick = { active = "new" }) { Text(gymString(R.string.add)) } }
        Page {
            Choices(listOf("차트", "표", "카드"), mode) { write { dao.save(Setting("bodyMode", it)) } }
            val dates = PeriodControl(db, prefs, "body", "전체")
            val records = items.filter { it.date in dates }
            val latest = records.firstOrNull()
            if (latest == null) {
                Hint(gymString(R.string.body_range_empty))
            } else {
                BodySummary(latest, unit)
                when (mode) {
                    "차트" -> {
                        val ordered = records.asReversed()
                        Trend(gymString(R.string.weight), ordered.map { it.date to it.weightKg?.let { kg -> FitnessMath.display(kg, unit) } }, unit)
                        Trend(gymString(R.string.body_fat), ordered.map { it.date to it.fatPercent }, "%")
                        Trend(gymString(R.string.muscle_mass), ordered.map { it.date to it.muscleKg?.let { kg -> FitnessMath.display(kg, unit) } }, unit)
                        Label(gymString(R.string.latest_body))
                    }
                    "표" -> MetricColumns(listOf("날짜", "체중 ($unit)", "체지방 (%)", "골격근 ($unit)"))
                }
                records.forEach { row ->
                    HorizontalDivider()
                    if (mode == "표") {
                        Box(Modifier.fillMaxWidth().clickable { active = row.id }) {
                            MetricColumns(listOf(row.date, shown(row.weightKg, unit), row.fatPercent?.fmt() ?: "—", shown(row.muscleKg, unit)))
                        }
                    } else {
                        Text(row.date, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                        Text("${shown(row.weightKg, unit)} $unit · ${row.fatPercent?.fmt() ?: "—"}% · ${shown(row.muscleKg, unit)} $unit",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        row.photo?.let { file -> TextButton(onClick = { photo = file }) { Text(gymString(R.string.photo)) } }
                        TextButton(onClick = { active = row.id }) { Text(gymString(R.string.edit)) }
                        TextButton(onClick = { delete = row }) { Text(gymString(R.string.delete)) }
                    }
                }
            }
        }
    }
    delete?.let { row ->
        Confirm(gymString(R.string.delete_body), gymString(R.string.trash_retention), { delete = null }, {
            write { dao.save(row.copy(deletedAt = System.currentTimeMillis())); delete = null }
        }, gymString(R.string.delete))
    }
    photo?.let { file ->
        AlertDialog(onDismissRequest = { photo = null }, title = { Text(gymString(R.string.body_photo)) },
            text = { NoteAttachment(file) }, confirmButton = { TextButton(onClick = { photo = null }) { Text(gymString(R.string.close)) } })
    }
}

private fun shown(kg: Double?, unit: String) = kg?.let { FitnessMath.display(it, unit).fmt() } ?: "—"

@Composable
internal fun MetricColumns(values: List<String>) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        values.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun BodySummary(row: BodyRecord, unit: String) {
    MetricColumns(listOf("체중", "체지방률", "골격근량"))
    MetricColumns(listOf("${shown(row.weightKg, unit)} $unit", "${row.fatPercent?.fmt() ?: "—"}%", "${shown(row.muscleKg, unit)} $unit"))
    val kg = row.weightKg
    val fat = row.fatPercent
    val meters = row.heightCm?.div(100)
    if (kg != null && fat != null) {
        val lean = FitnessMath.leanMass(kg, fat) ?: return
        LineItem(gymString(R.string.lean_fat_mass), "${shown(lean, unit)} / ${shown(kg - lean, unit)} $unit")
        if (meters != null && meters > 0) LineItem("BMI · FFMI", "${(kg / (meters * meters)).fmt()} / ${(lean / (meters * meters)).fmt()}")
    } else if (kg != null && meters != null && meters > 0) LineItem("BMI", (kg / (meters * meters)).fmt())
    if (kg != null && kg > 0 && row.muscleKg != null) LineItem(gymString(R.string.muscle_percent), "${(row.muscleKg / kg * 100).fmt()}%")
}

@Composable
private fun BodyEditor(db: GymDatabase, existing: BodyRecord?, unit: String, close: () -> Unit) {
    val context = LocalContext.current
    val write = WriteAction()
    val initialDate = existing?.date ?: LocalDate.now().toString()
    var date by rememberSaveable { mutableStateOf(initialDate) }
    fun format(kg: Double?) = kg?.let { FitnessMath.display(it, unit).fmt(5) }.orEmpty()
    var weight by rememberSaveable { mutableStateOf(format(existing?.weightKg)) }
    var fat by rememberSaveable { mutableStateOf(existing?.fatPercent?.fmt(5).orEmpty()) }
    var muscle by rememberSaveable { mutableStateOf(format(existing?.muscleKg)) }
    var height by rememberSaveable { mutableStateOf(existing?.heightCm?.fmt(5).orEmpty()) }
    var bmr by rememberSaveable { mutableStateOf(existing?.bmr?.fmt(5).orEmpty()) }
    var photoUri by rememberSaveable { mutableStateOf<String?>(null) }
    var removingPhoto by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        photoUri = it?.toString()
        if (it != null) removingPhoto = false
    }
    val kg = weight.positive()?.let { FitnessMath.kg(it, unit) }
    val muscleKg = muscle.number()?.takeIf { it >= 0 }?.let { FitnessMath.kg(it, unit) }
    val percent = fat.number()?.takeIf { it in 0.0..100.0 }
    val heightCm = height.positive()
    val energy = bmr.number()?.takeIf { it >= 0 }
    val valuesValid = listOf(weight to kg, muscle to muscleKg, fat to percent, height to heightCm, bmr to energy)
        .all { (field, number) -> field.isBlank() || number != null } && (kg == null || muscleKg == null || muscleKg <= kg)
    val hasPhoto = photoUri != null || (!removingPhoto && existing?.photo != null)
    val hasData = hasPhoto || listOf(weight, muscle, fat, height, bmr).any { it.isNotBlank() }
    BackHandler { if (!saving) close() }
    Column(Modifier.fillMaxSize()) {
        TitleBar(gymString(R.string.body_entry), { if (!saving) close() })
        Page {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                TextButton(onClick = { pickPhoto.launch(arrayOf("image/*")) }, enabled = !saving) {
                    Text(if (hasPhoto) "사진 변경" else "＋ 사진 추가")
                }
                if (hasPhoto) TextButton(onClick = { photoUri = null; removingPhoto = true }, enabled = !saving) { Text(gymString(R.string.remove_photo)) }
            }
            LineItem(gymString(R.string.measurement_date), date) {
                val current = LocalDate.parse(date)
                DatePickerDialog(context, { _, y, m, d -> date = LocalDate.of(y, m + 1, d).toString() },
                    current.year, current.monthValue - 1, current.dayOfMonth).show()
            }
            Field("체중 ($unit)", weight, { weight = it }, true)
            Field(gymString(R.string.fat_percent), fat, { fat = it }, true)
            Field("골격근량 ($unit)", muscle, { muscle = it }, true)
            Field(gymString(R.string.height_optional), height, { height = it }, true)
            Field(gymString(R.string.measured_bmr), bmr, { bmr = it }, true)
            if (!valuesValid) Hint(gymString(R.string.body_validation))
            Button(onClick = {
                val source = photoUri
                write {
                    saving = true
                    try {
                        val newPhoto = source?.let { copyAttachment(context, Uri.parse(it), "body", allowVideo = false) }
                        val row = existing ?: BodyRecord(date = date)
                        val replaced = if (removingPhoto) null else newPhoto ?: existing?.photo
                        try {
                            db.dao().save(row.copy(date = date,
                                weightKg = if (existing != null && weight == format(existing.weightKg)) existing.weightKg else kg,
                                fatPercent = percent, muscleKg = if (existing != null && muscle == format(existing.muscleKg)) existing.muscleKg else muscleKg,
                                heightCm = heightCm, bmr = energy, photo = replaced))
                        } catch (e: Exception) {
                            if (newPhoto != null) withContext(Dispatchers.IO) { attachmentFile(context, newPhoto)?.delete() }
                            throw e
                        }
                        close()
                    } finally { saving = false }
                }
            }, Modifier.fillMaxWidth(), enabled = !saving && valuesValid && hasData) { Text(gymString(R.string.save)) }
        }
    }
}
