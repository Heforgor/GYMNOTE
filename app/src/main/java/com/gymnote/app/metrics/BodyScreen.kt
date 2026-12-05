package com.gymnote.app.metrics

import android.app.DatePickerDialog
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
internal fun BodySummary(row: BodyRecord, unit: String) {
    val d = StatsDesign
    val type = MaterialTheme.typography
    val kg = row.weightKg
    val fat = row.fatPercent
    val meters = row.heightCm?.div(100)
    val lean = if (kg != null && fat != null) FitnessMath.leanMass(kg, fat) else null
    val hasValidComposition = kg == null || fat == null || lean != null
    val bmi = if (hasValidComposition && kg != null && meters != null && meters > 0) kg / (meters * meters) else null
    val ffmi = if (lean != null && meters != null && meters > 0) lean / (meters * meters) else null
    val musclePercent = if (hasValidComposition && kg != null && kg > 0) row.muscleKg?.let { it / kg * 100 } else null
    val tiles = listOf(
        Triple(gymString(R.string.weight), shown(kg, unit), unit),
        Triple(gymString(R.string.body_fat), fat?.fmt() ?: "—", "%"),
        Triple(gymString(R.string.muscle_mass), shown(row.muscleKg, unit), unit),
    )
    val details = listOf(
        Triple(gymString(R.string.body_detail_lean_mass), shown(lean, unit), unit),
        Triple(gymString(R.string.body_detail_fat_mass), shown(if (kg != null && lean != null) kg - lean else null, unit), unit),
        Triple("BMI / FFMI", "${bmi?.fmt() ?: "—"} / ${ffmi?.fmt() ?: "—"}", ""),
        Triple(gymString(R.string.muscle_percent), musclePercent?.fmt() ?: "—", "%"),
    )
    val shape = RoundedCornerShape(d.detailCorner)
    val detailRowHeight = with(LocalDensity.current) { (type.bodyMedium.lineHeight * 2f).toDp() }.coerceAtLeast(38.dp)
    Column(verticalArrangement = Arrangement.spacedBy(d.detailGap)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(d.detailGap)) {
            tiles.forEach { (label, value, suffix) ->
                Column(
                    Modifier.weight(1f).fillMaxHeight().heightIn(min = 70.dp)
                        .background(d.detailCard, shape).padding(horizontal = 4.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                ) {
                    Text(label, color = d.muted, style = type.bodySmall, textAlign = TextAlign.Center)
                    BodyDetailValue(value, suffix, type.titleLarge.copy(fontWeight = FontWeight.Bold), TextAlign.Center)
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(Color(0xFF202020), shape).padding(horizontal = 12.dp)) {
            details.forEachIndexed { index, (label, value, suffix) ->
                if (index > 0) HorizontalDivider(color = d.divider)
                Row(Modifier.fillMaxWidth().height(detailRowHeight),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), color = d.muted, style = type.bodyMedium)
                    BodyDetailValue(value, suffix, type.bodyMedium.copy(fontSize = type.bodyMedium.fontSize * 1.18f),
                        TextAlign.End)
                }
            }
        }
    }
}

@Composable
private fun BodyDetailValue(value: String, unit: String, style: TextStyle, alignment: TextAlign) {
    Text(buildAnnotatedString {
        append(value)
        if (unit.isNotEmpty()) {
            append('\u00A0')
            withStyle(SpanStyle(color = StatsDesign.lime, fontSize = style.fontSize * .78f)) { append(unit) }
        }
    }, color = Color.White, style = style, textAlign = alignment)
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
