package com.gymnote.app.metrics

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
import com.gymnote.app.data.*
import com.gymnote.app.training.Confirm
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
    fun record(inputs: Map<String, Any>, outputs: Map<String, Any>) {
        write {
            dao.save(CalcResult(type = kind, inputs = JSONObject(inputs).toString(), outputs = JSONObject(outputs).toString(),
                formulaVersion = FitnessMath.VERSION.toInt()))
            if (kind == "칼로리") (outputs["목표 kcal"] as? Number)?.let { dao.save(Setting("calorieTarget", it.toString())) }
        }
    }
    Page {
        when (kind) {
            "1RM" -> OneRm(db, prefs, ::record)
            "원판" -> Plates(db, prefs, ::record)
            "칼로리" -> Calories(body, prefs, ::record)
            "매크로" -> Macros(body, prefs, ::record)
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        TextButton(onClick = { showHistory = !showHistory }) { Text(if (showHistory) "이력 접기" else "계산 이력") }
        if (showHistory) {
            val rows = history.filter { it.type == kind }
            if (rows.isEmpty()) Hint("저장한 계산이 없습니다.")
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

@Composable
private fun OneRm(db: GymDatabase, prefs: Map<String, String>, record: (Map<String, Any>, Map<String, Any>) -> Unit) {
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
    Selector("공식", formula, listOf("Epley" to "Epley", "Brzycki" to "Brzycki")) {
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
    }) { Text("최근 기록 불러오기 · ${recent.movement.nameKo}") }
    Field("중량 ($unit)", weight, { weight = it }, true)
    Field("반복 횟수", times, { times = it }, true)
    Field("목표 1RM ($unit, 선택)", goal, { goal = it }, true)
    LineItem("예상 1RM", value?.let { "${it.fmt(2)} $unit" } ?: "—")
    if ((count ?: 0) > 10) Hint("10회를 초과할수록 1RM 추정 오차가 커질 수 있습니다.")
    if (formula == "Brzycki" && (count ?: 0) >= 37) Hint("Brzycki는 37회 이상을 계산할 수 없습니다.")
    if (recent != null) {
        val pr = rows.filter { it.key == recent.key }.maxOfOrNull { FitnessMath.oneRm(it.kg ?: 0.0, it.set.reps ?: 0, formula) ?: 0.0 }
        if (pr != null && pr > 0) LineItem("${recent.movement.nameKo} 예상 1RM 최고기록", "${FitnessMath.display(pr, unit).fmt(2)} $unit")
    }
    if (value != null) {
        Label("1RM 비율표")
        (50..100 step 5).forEach { LineItem("$it%", "${(value * it / 100).fmt(2)} $unit") }
    }
    val target = goal.positive() ?: value
    if (target != null) {
        Label(if (goal.positive() == null) "반복 횟수별 중량" else "목표 1RM에 필요한 중량")
        (1..10).forEach { reps ->
            val factor = FitnessMath.oneRm(1.0, reps, formula) ?: 1.0
            LineItem("${reps}회", "${(target / factor).fmt(2)} $unit")
        }
    }
    Button(onClick = {
        val n = requireNotNull(value)
        record(mapOf("중량" to weight, "반복" to times, "단위" to unit, "공식" to formula),
            mapOf("예상 1RM" to "${n.fmt(2)} $unit"))
    }, enabled = value != null) { Text("계산 저장") }
}

@Composable
private fun Plates(db: GymDatabase, prefs: Map<String, String>, record: (Map<String, Any>, Map<String, Any>) -> Unit) {
    val gyms by remember(db) { db.dao().gyms() }.collectAsStateWithLifecycle(emptyList())
    val unit = prefs["unit"] ?: "kg"
    var target by rememberSaveable { mutableStateOf("") }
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
    if (gyms.isNotEmpty()) Selector("장소", gym, listOf("" to "직접 입력") + gyms.map { it.id to it.name }) { id ->
        gym = id
        gyms.find { it.id == id }?.let {
            bar = (it.barMg / 1_000_000.0).fmt(3)
            inventory = it.plates
        }
    }
    Field("목표 총 중량 ($unit)", target, { target = it }, true)
    Field("바벨 중량 (kg)", bar, { bar = it }, true)
    Field("원판 kg:개수 (양쪽 합계)", inventory, { inventory = it })
    val weights = FitnessMath.inventory(inventory)
    val n = target.positive()?.let { (FitnessMath.kg(it, unit) * 1000).toInt() }
    val base = FitnessMath.grams(bar)
    val result = remember(n, base, weights) {
        if (n != null && base != null && weights != null) FitnessMath.plates(n, base, weights) else null
    }
    if (weights == null) Hint("원판을 ‘20:2, 5:4’ 형식으로 입력하세요.")
    if (n != null && base != null && n < base) Hint("목표 중량이 바벨 자체보다 가볍습니다.")
    if (result != null) {
        Label(if (result.total == n) "정확한 구성" else "목표 이하에서 가장 가까운 구성")
        val display = FitnessMath.display(result.total / 1000.0, unit)
        LineItem("실제 총 중량", "${display.fmt(3)} $unit")
        if (result.eachSide.isEmpty()) Hint("장착할 원판이 없습니다.")
        result.eachSide.forEach { (grams, count) -> LineItem("좌 · 우 각각", "${(grams / 1000.0).fmt(3)} kg × $count") }
        Button(onClick = {
            record(mapOf("목표 중량" to target, "단위" to unit, "바벨 kg" to bar, "원판" to inventory),
                mapOf("실제 중량" to "${display.fmt(3)} $unit", "한쪽 원판" to result.eachSide.toString()))
        }) { Text("계산 저장") }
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
    }) { Text("최근 신체 기록 불러오기") }
    Choices(listOf("Mifflin-St Jeor", "Katch-McArdle", "측정 BMR"), method) { method = it }
    Field("체중 (kg)", weight, { weight = it }, true)
    if (method == "Katch-McArdle") Field("체지방률 (%)", fat, { fat = it }, true)
    if (method == "Mifflin-St Jeor") {
        Choices(listOf("남성", "여성"), sex) { sex = it }
        Field("나이 (세)", age, { age = it }, true)
        Field("키 (cm)", height, { height = it }, true)
    }
    Selector("활동계수", activity, listOf("1.2" to "1.2 · 활동 적음", "1.375" to "1.375 · 가벼운 활동",
        "1.55" to "1.55 · 보통 활동", "1.725" to "1.725 · 활동 많음", "1.9" to "1.9 · 매우 활동적")) { activity = it }
    Field("유지 대비 조정 (kcal, ±)", shift, { shift = it }, true)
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
    body?.bmr?.let { LineItem("최근 측정 BMR", "${it.fmt()} kcal") }
    LineItem("유지 추정 (TDEE)", tdee?.let { "${it.fmt()} kcal" } ?: "—")
    if (tdee != null) {
        LineItem("감량 예시", "${(tdee - 200).coerceAtLeast(0.0).fmt()} kcal")
        LineItem("증량 예시", "${(tdee + 300).fmt()} kcal")
    }
    LineItem("목표", target?.let { "${it.fmt()} kcal" } ?: "—")
    Hint("계산값은 추정치이며 별도 운동 소비 칼로리를 더하지 않습니다.")
    Button(onClick = {
        record(mapOf("공식" to method, "체중" to weight, "활동" to activity, "조정" to shift),
            mapOf("BMR" to requireNotNull(bmr), "TDEE" to requireNotNull(tdee), "목표 kcal" to requireNotNull(target)))
    }, enabled = target != null) { Text("목표와 계산 저장") }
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
    Field("목표 열량 (kcal)", kcal, { kcal = it }, true)
    if (method != "직접 비율") {
        if (body != null) TextButton(onClick = { weight = body.weightKg?.fmt(5).orEmpty(); fatPercent = body.fatPercent?.fmt(5).orEmpty() }) {
            Text("최근 신체 기록 불러오기")
        }
        Field("체중 (kg)", weight, { weight = it }, true)
        if (method == "제지방량 기준") Field("체지방률 (%)", fatPercent, { fatPercent = it }, true)
    }
    Field(if (method == "직접 비율") "단백질 (%)" else "단백질 (g/kg)", protein, { protein = it }, true)
    Field(if (method == "직접 비율") "지방 (%)" else "지방 (g/kg)", fat, { fat = it }, true)
    Field("하루 식사 횟수", meals, { meals = it }, true)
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
            Hint("한 끼 평균 ${(grams / mealCount).fmt()} g")
        }
        Button(onClick = {
            record(mapOf("열량" to energy, "기준" to method, "식사 횟수" to mealCount),
                mapOf("단백질 g" to result.protein, "지방 g" to result.fat, "탄수화물 g" to result.carbs))
        }) { Text("계산 저장") }
    } else Hint("양의 식사 횟수와 입력값을 확인하세요. 단백질과 지방이 목표 열량을 넘을 수 없습니다.")
    Hint("하루 목표와 한 끼 평균을 추정합니다.")
}
