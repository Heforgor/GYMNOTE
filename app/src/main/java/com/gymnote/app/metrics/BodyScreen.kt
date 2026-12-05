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

private fun shown(kg: Double?, unit: String) = kg?.let { FitnessMath.display(it, unit).fmt() } ?: "—"

@Composable
internal fun MetricColumns(values: List<String>) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        values.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
internal fun BodySummary(row: BodyRecord, unit: String) {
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
internal fun BodyEditor(
    db: GymDatabase, existing: BodyRecord?, unit: String, initialDay: String = LocalDate.now().toString(),
    close: () -> Unit
) {
    val context = LocalContext.current
    val write = WriteAction()
    val initialDate = existing?.date ?: initialDay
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
