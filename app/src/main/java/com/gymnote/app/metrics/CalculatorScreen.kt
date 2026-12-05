package com.gymnote.app.metrics

import com.gymnote.app.ui.displayName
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
import com.gymnote.app.training.Confirm
import com.gymnote.app.training.Options
import org.json.JSONObject

private val defaultPlates = "20:2,15:2,10:2,5:4,2.5:4,1.25:2"

@Composable
fun CalculatorScreen(db: GymDatabase, kind: String) {
    val dao = db.dao()
    val prefs = settings(db)
    val write = WriteAction()
    val history by remember(db) { dao.calculations() }.collectAsStateWithLifecycle(emptyList())
    val bodies by remember(db) { dao.bodies() }.collectAsStateWithLifecycle(emptyList())
    val body = bodies.firstOrNull { it.deletedAt == null }
    var showHistory by rememberSaveable(kind) { mutableStateOf(false) }
    var plateTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var plateUnit by rememberSaveable { mutableStateOf("kg") }
    fun recordFor(type: String, inputs: Map<String, Any>, outputs: Map<String, Any>) {
        write {
            dao.save(CalcResult(type = type, inputs = JSONObject(inputs).toString(), outputs = JSONObject(outputs).toString(),
                formulaVersion = FitnessMath.VERSION.toInt()))
            if (type == "칼로리") (outputs["목표 kcal"] as? Number)?.let { dao.save(Setting("calorieTarget", it.toString())) }
        }
    }
    fun record(inputs: Map<String, Any>, outputs: Map<String, Any>) = recordFor(kind, inputs, outputs)
    MenuPage {
        MenuCard(icon = "calculator") {
            Column(Modifier.fillMaxWidth().padding(GymDesign.menuInset),
                verticalArrangement = Arrangement.spacedBy(GymDesign.menuTitleGap)) {
                when (kind) {
                    "1RM" -> OneRm(db, prefs, ::record) { target, unit ->
                        plateTarget = target.fmt(5)
                        plateUnit = unit
                    }
                    "원판" -> Plates(db, prefs, record = ::record)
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
                    runCatching { JSONObject(result.outputs) }.getOrNull()?.let { json ->
                        json.keys().forEach { key -> LineItem(key, json.get(key).toString()) }
                    }
                }
            }
        }
    }
    plateTarget?.let { target ->
        Options(gymString(R.string.plate_setup), { plateTarget = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Plates(db, prefs + ("unit" to plateUnit), initialTarget = target) { input, result ->
                    recordFor("원판", input, result)
                }
            }
        }
    }
}

@Composable
private fun OneRm(db: GymDatabase, prefs: Map<String, String>, record: (Map<String, Any>, Map<String, Any>) -> Unit,
    openPlates: (Double, String) -> Unit) {
    val dao = db.dao()
    val work by remember(db) { dao.workouts() }.collectAsStateWithLifecycle(emptyList())
    val moves by remember(db) { dao.instances() }.collectAsStateWithLifecycle(emptyList())
    val sets by remember(db) { dao.sets() }.collectAsStateWithLifecycle(emptyList())
    val write = WriteAction()
    var unit by rememberSaveable { mutableStateOf(prefs["unit"] ?: "kg") }
    var weight by rememberSaveable { mutableStateOf("") }
    var times by rememberSaveable { mutableStateOf("") }
    var goal by rememberSaveable { mutableStateOf("") }
    val formula = prefs["formula"] ?: "Epley"
    val count = times.trim().toIntOrNull()
    val value = if (count != null) weight.positive()?.let { FitnessMath.oneRm(it, count, formula) } else null
    Selector(gymString(R.string.formula), formula, listOf("Epley" to "Epley", "Brzycki" to "Brzycki")) {
        write { dao.save(Setting("formula", it)) }
    }
    Choices(listOf("kg", "lb"), unit) { next ->
        if (unit != next) {
            weight = weight.number()?.let { FitnessMath.display(FitnessMath.kg(it, unit), next).fmt(5) }.orEmpty()
            goal = goal.number()?.let { FitnessMath.display(FitnessMath.kg(it, unit), next).fmt(5) }.orEmpty()
            unit = next
        }
    }
    val rows = remember(work, moves, sets, prefs["includeWarmup"], prefs["includeDrop"]) {
        lifts(work, moves, sets, prefs["includeWarmup"] == "true", prefs["includeDrop"] != "false")
            .filter { (it.kg ?: 0.0) > 0 && (it.set.reps ?: 0) > 0 }
    }
    val recent = rows.maxByOrNull { it.set.completedAt ?: it.workout.endedAt ?: it.workout.createdAt }
    if (recent != null) TextButton(onClick = {
        weight = FitnessMath.display(recent.kg ?: 0.0, unit).fmt(5)
        times = recent.set.reps?.toString().orEmpty()
    }) { Text(gymString(R.string.load_latest_movement, recent.movement.displayName())) }
    Field(gymString(R.string.calc_entry_weight, unit), weight, { weight = it }, true)
    Field(gymString(R.string.reps), times, { times = it }, true)
    Field(gymString(R.string.calc_target_1rm, unit), goal, { goal = it }, true)
    LineItem(gymString(R.string.estimated_1rm), value?.let { "${it.fmt(2)} $unit" } ?: "—")
    if ((count ?: 0) > 10) Hint(gymString(R.string.estimate_accuracy))
    if (formula == "Brzycki" && (count ?: 0) >= 37) Hint(gymString(R.string.brzycki_limit))
    if (recent != null) {
        val pr = rows.filter { it.key == recent.key }.maxOfOrNull { FitnessMath.oneRm(it.kg ?: 0.0, it.set.reps ?: 0, formula) ?: 0.0 }
        if (pr != null && pr > 0) LineItem(gymString(R.string.movement_1rm_record, recent.movement.displayName()), "${FitnessMath.display(pr, unit).fmt(2)} $unit")
    }
    if (value != null) {
        Label(gymString(R.string.one_rm_percent))
        (50..100 step 5).forEach { LineItem("$it%", "${(value * it / 100).fmt(2)} $unit") }
    }
    val target = goal.positive() ?: value
    if (target != null) {
        TextButton(onClick = { openPlates(target, unit) }) { Text(gymString(R.string.plate_setup)) }
        Label(if (goal.positive() == null) gymString(R.string.calc_reps_weight) else gymString(R.string.calc_target_weights))
        (1..10).forEach { reps ->
            val factor = FitnessMath.oneRm(1.0, reps, formula) ?: 1.0
            LineItem(gymString(R.string.completed_rep_count, reps), "${(target / factor).fmt(2)} $unit")
        }
    }
    Button(onClick = {
        val n = requireNotNull(value)
        record(mapOf("중량" to weight, "반복" to times, "단위" to unit, "공식" to formula),
            mapOf("예상 1RM" to "${n.fmt(2)} $unit"))
    }, enabled = value != null) { Text(gymString(R.string.save_calculation)) }
}

@Composable
private fun Plates(db: GymDatabase, prefs: Map<String, String>, initialTarget: String = "",
    record: (Map<String, Any>, Map<String, Any>) -> Unit) {
    val gyms by remember(db) { db.dao().gyms() }.collectAsStateWithLifecycle(emptyList())
    val unit = prefs["unit"] ?: "kg"
    var target by rememberSaveable(initialTarget) { mutableStateOf(initialTarget) }
    var bar by rememberSaveable { mutableStateOf("20") }
    var inventory by rememberSaveable { mutableStateOf(defaultPlates) }
    var gym by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(gyms) {
        if (gym.isEmpty()) gyms.find { it.isDefault }?.let {
            gym = it.id
            bar = (it.barMg / 1_000_000.0).fmt(3)
            inventory = it.plates
        }
    }
    if (gyms.isNotEmpty()) Selector(gymString(R.string.gym), gym, listOf("" to "직접 입력") + gyms.map { it.id to it.name }) { id ->
        gym = id
        gyms.find { it.id == id }?.let {
            bar = (it.barMg / 1_000_000.0).fmt(3)
            inventory = it.plates
        }
    }
    Field(gymString(R.string.calc_plate_target, unit), target, { target = it }, true)
    Field(gymString(R.string.barbell_mass), bar, { bar = it }, true)
    Field(gymString(R.string.plate_input), inventory, { inventory = it })
    val weights = FitnessMath.inventory(inventory)
    val n = target.positive()?.let { (FitnessMath.kg(it, unit) * 1000).toInt() }
    val base = FitnessMath.grams(bar)
    val result = remember(n, base, weights) {
        if (n != null && base != null && weights != null) FitnessMath.plates(n, base, weights) else null
    }
    if (weights == null) Hint(gymString(R.string.plate_input_error))
    if (n != null && base != null && n < base) Hint(gymString(R.string.under_barbell))
    if (result != null) {
        Label(if (result.total == n) gymString(R.string.calc_exact_plates) else gymString(R.string.calc_closest_plates))
        val display = FitnessMath.display(result.total / 1000.0, unit)
        LineItem(gymString(R.string.actual_total), "${display.fmt(3)} $unit")
        if (result.eachSide.isEmpty()) Hint(gymString(R.string.no_plates))
        result.eachSide.forEach { (grams, count) -> LineItem(gymString(R.string.plates_per_side), "${(grams / 1000.0).fmt(3)} kg × $count") }
        Button(onClick = {
            record(mapOf("목표 중량" to target, "단위" to unit, "바벨 kg" to bar, "원판" to inventory),
                mapOf("실제 중량" to "${display.fmt(3)} $unit", "한쪽 원판" to result.eachSide.toString()))
        }) { Text(gymString(R.string.save_calculation)) }
    }
}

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
