package com.gymnote.app.metrics

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.MenuAction
import com.gymnote.app.ui.MenuCard
import com.gymnote.app.ui.MenuPage
import com.gymnote.app.ui.GymDesign
import com.gymnote.app.R
import com.gymnote.app.data.*
import org.json.JSONObject

@Composable
fun CalculatorScreen(db: GymDatabase, kind: String) {
    val dao = db.dao()
    val prefs = settings(db)
    val write = WriteAction()
    val history by remember(db) { dao.calculations() }.collectAsStateWithLifecycle(emptyList())
    val bodies by remember(db) { dao.bodies() }.collectAsStateWithLifecycle(emptyList())
    val body = bodies.firstOrNull { it.deletedAt == null }
    var showHistory by rememberSaveable(kind) { mutableStateOf(false) }
    fun record(inputs: Map<String, Any>, outputs: Map<String, Any>) {
        write {
            dao.save(CalcResult(type = kind, inputs = JSONObject(inputs).toString(), outputs = JSONObject(outputs).toString(),
                formulaVersion = FitnessMath.VERSION.toInt()))
            if (kind == "칼로리") (outputs["목표 kcal"] as? Number)?.let { dao.save(Setting("calorieTarget", it.toString())) }
        }
    }
    MenuPage {
        MenuCard(icon = "calculator") {
            Column(Modifier.fillMaxWidth().padding(GymDesign.menuInset),
                verticalArrangement = Arrangement.spacedBy(GymDesign.menuTitleGap)) {
                when (kind) {
                    "1RM" -> OneRm(prefs, ::record)
                    "칼로리" -> Calories(body, prefs, ::record)
                    "매크로" -> Macros(body, prefs, ::record)
                }
            }
        }
        MenuCard(icon = "time") {
            MenuAction(gymString(if (showHistory) R.string.hide_calc_history else R.string.show_calc_history),
                "time") { showHistory = !showHistory }
            if (showHistory) Column(Modifier.padding(horizontal = GymDesign.menuInset)) {
                val rows = history.filter { it.type == kind }
                if (rows.isEmpty()) Hint(gymString(R.string.calculator_empty))
                rows.take(25).forEach { result ->
                    Label(java.time.Instant.ofEpochMilli(result.createdAt).atZone(java.time.ZoneId.systemDefault())
                        .toLocalDateTime().withSecond(0).withNano(0).toString().replace('T', ' '))
                    if (result.type == "1RM") {
                        val inputs = runCatching { JSONObject(result.inputs) }.getOrNull()
                        val exercise = CalculatorLift.entries.find { it.name == inputs?.optString("종목") }
                        if (exercise != null) {
                            LineItem(gymString(R.string.exercise), gymString(exercise.label))
                            LineItem(gymString(R.string.formula), inputs?.optString("공식").orEmpty())
                        }
                    }
                    runCatching { JSONObject(result.outputs) }.getOrNull()?.let { json ->
                        json.keys().forEach { key -> LineItem(key, json.get(key).toString()) }
                    }
                }
            }
        }
    }

}

@Composable
private fun OneRm(prefs: Map<String, String>, record: (Map<String, Any>, Map<String, Any>) -> Unit) {
    val d = StatsDesign
    var unit by rememberSaveable { mutableStateOf(prefs["unit"] ?: "kg") }
    var exercise by rememberSaveable { mutableStateOf(CalculatorLift.Squat) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var weight by rememberSaveable { mutableStateOf("") }
    var enteredMass by rememberSaveable { mutableStateOf<Double?>(null) }
    var enteredUnit by rememberSaveable { mutableStateOf(unit) }
    var times by rememberSaveable { mutableStateOf("") }
    val count = times.trim().toIntOrNull()
    val factor = count?.let(exercise::factor)
    val exactWeight = enteredMass?.let {
        if (unit == enteredUnit) it else FitnessMath.display(FitnessMath.kg(it, enteredUnit), unit)
    }
    val value = if (factor != null) exactWeight?.times(factor)?.takeIf { it.isFinite() } else null

    val selectorLabel = gymString(R.string.exercise)
    LineItem(selectorLabel, gymString(exercise.label) + " ▾") { picking = true }
    if (picking) DetailChoices(selectorLabel, CalculatorLift.entries.map { gymString(it.label) }, exercise.ordinal,
        close = { picking = false }) { index ->
        exercise = CalculatorLift.entries[index]
        picking = false
    }
    Choices(listOf("kg", "lb"), unit) { next ->
        if (unit != next) {
            weight = enteredMass?.let {
                if (enteredUnit == next) it.fmt(10) else FitnessMath.display(FitnessMath.kg(it, enteredUnit), next).fmt(5)
            }.orEmpty()
            unit = next
        }
    }
    Field(gymString(R.string.calc_entry_weight, unit), weight, {
        weight = it
        enteredMass = it.positive()
        enteredUnit = unit
    }, true)
    val invalidReps = times.isNotBlank() && factor == null
    OutlinedTextField(times, { times = it }, Modifier.fillMaxWidth().padding(vertical = 2.dp),
        singleLine = true, label = { Text(gymString(R.string.reps)) }, isError = invalidReps,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
        supportingText = if (invalidReps) {
            { Text(gymString(if (exercise == CalculatorLift.Other) R.string.calc_1rm_positive_reps else R.string.calc_1rm_reps_range)) }
        } else null)
    val shape = RoundedCornerShape(d.detailCorner)
    Surface(shape = shape, color = d.detailNested) {
        Column(Modifier.fillMaxWidth().padding(d.detailPadding), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(gymString(R.string.estimated_1rm), color = d.muted, style = MaterialTheme.typography.bodyMedium)
            CalculatorMass(value, unit, d.detailNumber, FontWeight.Bold)
        }
    }
    Hint(gymString(R.string.calc_1rm_estimate))
    if (value != null) {
        Label(gymString(R.string.calc_reps_weight))
        Surface(shape = shape, color = d.detailNested) {
            Column(Modifier.fillMaxWidth().padding(horizontal = d.detailPadding)) {
                for (repetition in 1..12) {
                    if (repetition > 1) HorizontalDivider(color = d.divider)
                    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${repetition}RM", color = d.muted, style = MaterialTheme.typography.bodyMedium)
                        CalculatorMass(value / requireNotNull(exercise.factor(repetition)), unit, d.axis, FontWeight.SemiBold)
                    }
                }
            }
        }
    }
    Button(onClick = {
        val n = requireNotNull(value)
        record(mapOf("중량" to requireNotNull(exactWeight), "반복" to requireNotNull(count), "단위" to unit,
                "종목" to exercise.name, "공식" to exercise.method),
            mapOf("예상 1RM" to "${n.fmt(2)} $unit"))
    }, enabled = value != null) { Text(gymString(R.string.save_calculation)) }
}

@Composable
private fun CalculatorMass(value: Double?, unit: String, size: TextUnit, weight: FontWeight) {
    Text(buildAnnotatedString {
        append(value?.fmt(2) ?: "—")
        if (value != null) {
            append('\u00A0')
            withStyle(SpanStyle(color = StatsDesign.lime, fontSize = size * .7f)) { append(unit) }
        }
    }, color = Color.White, fontSize = size, fontWeight = weight)
}

// Only the standalone calculator uses these reference coefficients.
private enum class CalculatorLift(val label: Int) {
    Squat(R.string.calc_lift_squat), Bench(R.string.calc_lift_bench), Deadlift(R.string.calc_lift_deadlift),
    Overhead(R.string.calc_lift_overhead), Other(R.string.calc_lift_other);

    val method get() = if (this == Other) "Epley" else "NSCA"

    fun factor(reps: Int): Double? {
        if (reps < 1) return null
        if (this == Other) return if (reps == 1) 1.0 else 1 + reps / 30.0
        val factors = when (this) {
            Squat -> squatFactors
            Deadlift -> deadliftFactors
            else -> pressFactors
        }
        return factors.getOrNull(reps - 1)
    }
}

private val squatFactors = doubleArrayOf(1.0, 1.0475, 1.13, 1.1575, 1.2, 1.242, 1.284, 1.326, 1.368, 1.41, 1.452, 1.494)
private val pressFactors = doubleArrayOf(1.0, 1.035, 1.08, 1.115, 1.15, 1.18, 1.22, 1.255, 1.29, 1.325, 1.36, 1.395)
private val deadliftFactors = doubleArrayOf(1.0, 1.065, 1.13, 1.147, 1.164, 1.181, 1.198, 1.22, 1.232, 1.24, 1.252, 1.264)

@Composable
private fun Calories(body: BodyRecord?, prefs: Map<String, String>, record: (Map<String, Any>, Map<String, Any>) -> Unit) {
    var weight by rememberSaveable { mutableStateOf("") }
    var height by rememberSaveable { mutableStateOf(prefs["profileHeight"].orEmpty()) }
    var fat by rememberSaveable { mutableStateOf("") }
    var age by rememberSaveable { mutableStateOf(prefs["profileAge"].orEmpty()) }
    var sex by rememberSaveable { mutableStateOf(prefs["profileSex"].orEmpty()) }
    var method by rememberSaveable { mutableStateOf("Mifflin-St Jeor") }
    var activity by rememberSaveable { mutableStateOf("1.2") }
    var shift by rememberSaveable { mutableStateOf("0") }
    if (body != null) TextButton(onClick = {
        weight = body.weightKg?.fmt(5).orEmpty()
        height = body.heightCm?.fmt(5) ?: height
        fat = body.fatPercent?.fmt(5).orEmpty()
    }) { Text(gymString(R.string.use_latest_measurement)) }
    Choices(listOf("Mifflin-St Jeor", "Katch-McArdle", "측정 BMR"), method) { method = it }
    Field(gymString(R.string.body_weight_kg), weight, { weight = it }, true)
    if (method == "Katch-McArdle") Field(gymString(R.string.fat_percent), fat, { fat = it }, true)
    if (method == "Mifflin-St Jeor") {
        Choices(listOf("남성", "여성"), sex) { sex = it }
        Field(gymString(R.string.age_years), age, { age = it }, true)
        Field(gymString(R.string.height_cm), height, { height = it }, true)
    }
    Selector(gymString(R.string.activity_factor), activity, listOf("1.2" to "1.2 · 활동 적음", "1.375" to "1.375 · 가벼운 활동",
        "1.55" to "1.55 · 보통 활동", "1.725" to "1.725 · 활동 많음", "1.9" to "1.9 · 매우 활동적")) { activity = it }
    Field(gymString(R.string.calorie_adjustment), shift, { shift = it }, true)
    val kg = weight.positive()
    val bmr = when (method) {
        "측정 BMR" -> body?.bmr?.takeIf { it > 0 }
        "Katch-McArdle" -> if (kg != null) fat.number()?.let { FitnessMath.katch(kg, it) } else null
        else -> if (kg != null && height.positive() != null && age.toIntOrNull() != null)
            FitnessMath.mifflin(kg, requireNotNull(height.positive()), requireNotNull(age.toIntOrNull()), sex) else null
    }
    val tdee = bmr?.times(activity.toDouble())
    val target = tdee?.let { daily -> shift.number()?.let { daily + it } }?.takeIf { it > 0 && it.isFinite() }
    LineItem("BMR", bmr?.let { "${it.fmt()} kcal" } ?: "—")
    body?.bmr?.let { LineItem(gymString(R.string.recent_bmr), "${it.fmt()} kcal") }
    LineItem(gymString(R.string.maintenance_tdee), tdee?.let { "${it.fmt()} kcal" } ?: "—")
    if (tdee != null) {
        LineItem(gymString(R.string.loss_sample), "${(tdee - 200).coerceAtLeast(0.0).fmt()} kcal")
        LineItem(gymString(R.string.gain_sample), "${(tdee + 300).fmt()} kcal")
    }
    LineItem(gymString(R.string.goals), target?.let { "${it.fmt()} kcal" } ?: "—")
    Hint(gymString(R.string.calorie_estimates))
    Button(onClick = {
        record(mapOf("공식" to method, "체중" to weight, "활동" to activity, "조정" to shift),
            mapOf("BMR" to requireNotNull(bmr), "TDEE" to requireNotNull(tdee), "목표 kcal" to requireNotNull(target)))
    }, enabled = target != null) { Text(gymString(R.string.save_calorie_goal)) }
}

@Composable
private fun Macros(body: BodyRecord?, prefs: Map<String, String>, record: (Map<String, Any>, Map<String, Any>) -> Unit) {
    var kcal by rememberSaveable { mutableStateOf(prefs["calorieTarget"].orEmpty()) }
    var method by rememberSaveable { mutableStateOf("체중 기준") }
    var weight by rememberSaveable { mutableStateOf("") }
    var fatPercent by rememberSaveable { mutableStateOf("") }
    var protein by rememberSaveable { mutableStateOf("2") }
    var fat by rememberSaveable { mutableStateOf("0.9") }
    var meals by rememberSaveable { mutableStateOf("3") }
    Choices(listOf("체중 기준", "제지방량 기준", "직접 비율"), method) { current ->
        if ((current == "직접 비율") != (method == "직접 비율")) {
            protein = if (current == "직접 비율") "25" else "2"
            fat = if (current == "직접 비율") "25" else "0.9"
        }
        method = current
    }
    Field(gymString(R.string.target_calories), kcal, { kcal = it }, true)
    if (method != "직접 비율") {
        if (body != null) TextButton(onClick = { weight = body.weightKg?.fmt(5).orEmpty(); fatPercent = body.fatPercent?.fmt(5).orEmpty() }) {
            Text(gymString(R.string.use_latest_measurement))
        }
        Field(gymString(R.string.body_weight_kg), weight, { weight = it }, true)
        if (method == "제지방량 기준") Field(gymString(R.string.fat_percent), fatPercent, { fatPercent = it }, true)
    }
    Field(if (method == "직접 비율") "단백질 (%)" else "단백질 (g/kg)", protein, { protein = it }, true)
    Field(if (method == "직접 비율") "지방 (%)" else "지방 (g/kg)", fat, { fat = it }, true)
    Field(gymString(R.string.meals_per_day), meals, { meals = it }, true)
    val energy = kcal.positive()
    val mass = weight.positive()?.let { kg ->
        if (method == "제지방량 기준") fatPercent.number()?.let { FitnessMath.leanMass(kg, it) } else kg
    }
    val p = protein.number()
    val f = fat.number()
    val mealCount = meals.toIntOrNull()?.takeIf { it > 0 }
    val result = if (p != null && f != null && energy != null) {
        if (method == "직접 비율") FitnessMath.macros(energy, energy * p / 400, energy * f / 900)
        else mass?.let { FitnessMath.macros(energy, p * it, f * it) }
    } else null
    if (result != null && energy != null && mealCount != null) {
        val entries = listOf(Triple("단백질", result.protein, 4), Triple("지방", result.fat, 9), Triple("탄수화물", result.carbs, 4))
        val colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.outline)
        Canvas(Modifier.size(110.dp).padding(7.dp)) {
            var start = -90f
            entries.forEachIndexed { index, (_, grams, factor) ->
                val angle = (360 * grams * factor / energy).toFloat()
                drawArc(colors[index], start, angle, useCenter = false, size = Size(size.width, size.height), style = Stroke(12.dp.toPx()))
                start += angle
            }
        }
        entries.forEach { (name, grams, factor) ->
            LineItem(name, "${grams.fmt()} g · ${(grams * factor).fmt()} kcal · ${(grams * factor / energy * 100).fmt()}%")
            Hint(gymString(R.string.calc_meal_average, (grams / mealCount).fmt()))
        }
        Button(onClick = {
            record(mapOf("열량" to energy, "기준" to method, "식사 횟수" to mealCount),
                mapOf("단백질 g" to result.protein, "지방 g" to result.fat, "탄수화물 g" to result.carbs))
        }) { Text(gymString(R.string.save_calculation)) }
    } else Hint(gymString(R.string.macro_validation))
    Hint(gymString(R.string.daily_meal_estimate))
}
