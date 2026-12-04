package com.gymnote.app.preferences

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.metrics.BODY_REMINDER
import com.gymnote.app.metrics.BODY_REMINDER_ENABLED_ON
import com.gymnote.app.metrics.BODY_REMINDER_INTERVAL
import com.gymnote.app.metrics.reminderInterval
import com.gymnote.app.training.*
import com.gymnote.app.transfer.BACKUP_FAILURE_NOTICE
import com.gymnote.app.transfer.BACKUP_SUCCESS_NOTICE
import com.gymnote.app.ui.LocalOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

@Composable
fun PreferencesScreen(db: GymDatabase, close: () -> Unit, start: String = "") {
    val context = LocalContext.current
    val options = LocalOptions.current
    val write = rememberWrite()
    val dao = db.dao()
    var page by rememberSaveable(start) { mutableStateOf(start) }
    var license by remember { mutableStateOf(false) }
    var textEdit by rememberSaveable { mutableStateOf("") }
    var picker by rememberSaveable { mutableStateOf("") }
    val dashboard = listOf("일반", "알림", "운동·루틴", "휴식 타이머", "키보드", "테마", "홈 화면", "운동 화면", "통계", "앱 정보")
    fun back() { if (page.isNotEmpty() && page != start) page = if (page == "사용자 음성") "휴식 타이머" else "" else close() }
    fun save(key: String, value: String) = write { dao.save(Setting(key, value)) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val font = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) write {
            val name = copyFont(context, uri)
            db.withTransaction {
                dao.save(Setting("fontPath", name))
                dao.save(Setting("font", "custom"))
            }
        }
    }
    BackHandler(onBack = ::back)
    Column(Modifier.fillMaxSize()) {
        TitleBar(page.ifBlank { "앱 설정" }, ::back)
        if (page == "사용자 음성") {
            VoiceScreen(db)
        } else if (page == "키보드") {
            KeyboardPreferences(options, ::save) { textEdit = it }
        } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            when (page) {
                "" -> dashboard.forEach { name -> PrefAction(name, "") { page = name } }
                "일반" -> {
                    PrefAction("무게 단위", options["unit"] ?: "kg") { picker = "unit" }
                    PrefAction("주 시작 요일", if (options["weekStart"] == "Sunday") "일요일" else "월요일") { picker = "weekStart" }
                    PrefToggle("24시간 표시", enabled(options, "clock24"), { save("clock24", it.toString()) })
                    PrefToggle("버튼 진동", enabled(options, "haptics"), { save("haptics", it.toString()) })
                    PrefToggle("운동 중 화면 켜짐", enabled(options, "keepScreen"), { save("keepScreen", it.toString()) })
                }
                "알림" -> {
                    PrefToggle("최고기록 알림", enabled(options, "prNotice"), { save("prNotice", it.toString()) })
                    PrefToggle("목표 달성 알림", enabled(options, "goalNotice"), { save("goalNotice", it.toString()) })
                    PrefToggle("운동 진행 상태", enabled(options, "sessionNotice"), { save("sessionNotice", it.toString()) })
                    PrefToggle("백업 성공 알림", options[BACKUP_SUCCESS_NOTICE] == "true", { save(BACKUP_SUCCESS_NOTICE, it.toString()) })
                    PrefToggle("백업 실패 알림", enabled(options, BACKUP_FAILURE_NOTICE), { save(BACKUP_FAILURE_NOTICE, it.toString()) })
                    PrefToggle("신체 측정 알림", options[BODY_REMINDER] == "true") { on ->
                        write {
                            db.withTransaction {
                                dao.save(Setting(BODY_REMINDER, on.toString()))
                                if (on) dao.save(Setting(BODY_REMINDER_ENABLED_ON, LocalDate.now().toString()))
                            }
                            if (on && Build.VERSION.SDK_INT >= 33 &&
                                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    if (options[BODY_REMINDER] == "true") {
                        PrefAction("신체 측정 주기", "${reminderInterval(options[BODY_REMINDER_INTERVAL])}일") {
                            picker = BODY_REMINDER_INTERVAL
                        }
                    }
                    PrefToggle("휴식 종료 알림", enabled(options, "timerEndSound"), { save("timerEndSound", it.toString()) })
                    PrefToggle("종료 진동", enabled(options, "timerVibration"), { save("timerVibration", it.toString()) })
                }
                "운동·루틴" -> {
                    PrefToggle("중복 운동 추가", enabled(options, "duplicates"), { save("duplicates", it.toString()) })
                    PrefToggle("스와이프로 세트 삭제", options["swipeDelete"] == "true", { save("swipeDelete", it.toString()) })
                    PrefToggle("RIR로 표시", options["useRir"] == "true", { save("useRir", it.toString()) })
                    PrefToggle("마지막 세트 후 다음 운동", enabled(options, "autoNext"), { save("autoNext", it.toString()) })
                    PrefToggle("완료 후 루틴 변경 확인", enabled(options, "confirmRoutineUpdate"), { save("confirmRoutineUpdate", it.toString()) })
                    PrefToggle("이전 기록 구성 불러오기", enabled(options, "autoLoad"), { save("autoLoad", it.toString()) })
                    PrefToggle("과부하 제안", enabled(options, "enableOverload"), { save("enableOverload", it.toString()) })
                    PrefAction("자동 저장", "항상 사용", null)
                }
                "휴식 타이머" -> {
                    PrefAction("기본 휴식 시간", "${options["restSeconds"] ?: "60"}초") { textEdit = "restSeconds" }
                    PrefToggle("종료 3초 전 카운트다운", enabled(options, "count3"), { save("count3", it.toString()) })
                    PrefToggle("종료 10초 전 알림", options["count10"] == "true", { save("count10", it.toString()) })
                    PrefToggle("종료음", enabled(options, "timerEndSound"), { save("timerEndSound", it.toString()) })
                    PrefToggle("초과 시간 표시", enabled(options, "timerOvertime"), { save("timerOvertime", it.toString()) })
                    PrefToggle("전체화면 자동 표시", options["timerFull"] == "true", { save("timerFull", it.toString()) })
                    PrefToggle("종료 후 자동 최소화", enabled(options, "timerMinimize"), { save("timerMinimize", it.toString()) })
                    PrefAction("사용자 음성과 알림음", "") { page = "사용자 음성" }
                }
                "테마" -> {
                    PrefAction("화면 테마", mapOf("dark" to "다크", "light" to "라이트", "system" to "시스템")[options["theme"]] ?: "다크") { picker = "theme" }
                    PrefAction("강조 색", options["accent"] ?: "#A3FF12") { picker = "accent" }
                    PrefAction("글꼴", mapOf("custom" to "사용자 글꼴", "system" to "시스템", "noto" to "Noto Sans KR")[options["font"]] ?: "Pretendard") { picker = "font" }
                    PrefAction("글자 크기", "${((options["fontScale"]?.toDoubleOrNull() ?: 1.0) * 100).toInt()}%") { textEdit = "fontScale" }
                    PrefToggle("강조된 글자 굵기", options["bold"] == "true", { save("bold", it.toString()) })
                    PrefAction("테마 기본값 복원", "") {
                        write { db.withTransaction {
                            mapOf("theme" to "dark", "accent" to "#A3FF12", "font" to "pretendard", "fontScale" to "1.0", "bold" to "false")
                                .forEach { (key, value) -> dao.save(Setting(key, value)) }
                        } }
                    }
                }
                "홈 화면" -> HomePreferences(options, ::save) {
                    write {
                        db.withTransaction {
                            dao.save(Setting("homeOrder", homeLabels.keys.joinToString(",")))
                            for (widget in homeLabels.keys) {
                                dao.save(Setting("home:$widget", homeVisible(widget, emptyMap()).toString()))
                            }
                        }
                    }
                }
                "운동 화면" -> listOf("근육 그림" to "showMedia", "총볼륨" to "showVolume", "고정 메모" to "showNotes",
                    "이전 비교" to "showComparison", "현재 통계" to "showStats", "원판 도구" to "showPlates")
                    .forEach { (label, key) -> PrefToggle(label, enabled(options, key), { save(key, it.toString()) }) }
                "통계" -> {
                    PrefAction("1RM 공식", options["formula"] ?: "Epley") { picker = "formula" }
                    PrefToggle("웜업 포함", options["includeWarmup"] == "true", { save("includeWarmup", it.toString()) })
                    PrefToggle("드랍 포함", enabled(options, "includeDrop"), { save("includeDrop", it.toString()) })
                    PrefToggle("보조근 표시", enabled(options, "includeSecondary"), { save("includeSecondary", it.toString()) })
                    PrefToggle("이전 기간 비교", enabled(options, "comparePeriod"), { save("comparePeriod", it.toString()) })
                    PrefToggle("최고기록을 장소별로 비교", enabled(options, "prByGym"), { save("prByGym", it.toString()) })
                }
                "앱 정보" -> {
                    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
                    PrefAction("GYMNOTE", version, null)
                    PrefAction("Pretendard 라이선스", "OFL 1.1") { license = true }
                }
            }
        }
    }
    if (picker.isNotEmpty()) {
        val choices = when (picker) {
            "unit" -> listOf("kg" to "kg", "lb" to "lb")
            "weekStart" -> listOf("Monday" to "월요일", "Sunday" to "일요일")
            BODY_REMINDER_INTERVAL -> listOf(1, 3, 7, 14, 30).map { it.toString() to "${it}일" }
            "theme" -> listOf("dark" to "다크", "light" to "라이트", "system" to "시스템")
            "font" -> listOf("pretendard" to "Pretendard", "system" to "시스템", "noto" to "Noto Sans KR", "file" to "TTF·OTF 가져오기")
            "accent" -> listOf("#A3FF12" to "라임", "#72CCFF" to "하늘색", "#FF9E56" to "주황", "#D7A7FA" to "보라", "hex" to "HEX 직접 입력")
            else -> listOf("Epley" to "Epley", "Brzycki" to "Brzycki")
        }
        val title = when (picker) {
            "theme" -> "테마"
            "font" -> "글꼴"
            "accent" -> "강조 색"
            BODY_REMINDER_INTERVAL -> "신체 측정 주기"
            else -> "선택"
        }
        val selected = if (picker == BODY_REMINDER_INTERVAL) reminderInterval(options[picker]).toString() else options[picker]
        Options(title, { picker = "" }) {
            choices.forEach { (value, label) ->
                PrefAction(label, if (selected == value) "선택됨" else "") {
                    when (value) {
                        "file" -> font.launch(arrayOf("font/*", "application/octet-stream"))
                        "hex" -> textEdit = "accent"
                        else -> save(picker, value)
                    }
                    picker = ""
                }
            }
        }
    }
    if (textEdit.isNotBlank()) {
        val key = textEdit
        val title = when (key) {
            "keySmallWeight" -> "중량 작은 증감"
            "keyLargeWeight" -> "중량 큰 증감"
            "keySmallReps" -> "횟수 작은 증감"
            "keyLargeReps" -> "횟수 큰 증감"
            "fontScale" -> "글자 크기 (0.85~1.4)"
            "accent" -> "강조 색 (#RRGGBB)"
            else -> "기본 휴식 시간 (0~600초)"
        }
        val default = when {
            key.startsWith("key") -> {
                val values = keyAmounts(options, weight = key.endsWith("Weight"))
                labelAmount(if (key.startsWith("keySmall")) values.small else values.large)
            }
            key == "fontScale" -> "1"
            key == "accent" -> "#A3FF12"
            else -> "60"
        }
        EditText(title, options[key] ?: default, { textEdit = "" }) { value ->
            write {
                val valid = when (key) { "accent" -> value.matches(Regex("#[0-9a-fA-F]{6}"))
                    "fontScale" -> value.toDoubleOrNull()?.let { it in .85..1.4 } == true
                    "keySmallWeight", "keyLargeWeight" -> value.toDoubleOrNull()?.let { it.isFinite() && it in 0.000001..1000.0 } == true
                    "keySmallReps", "keyLargeReps" -> value.toIntOrNull()?.let { it in 1..1000 } == true
                    else -> value.toIntOrNull()?.let { it in 0..600 } == true
                }
                require(valid) { "설정 범위를 확인해 주세요." }
                dao.save(Setting(key, value))
                textEdit = ""
            }
        }
    }
    if (license) AlertDialog(onDismissRequest = { license = false }, title = { Text("Pretendard · SIL OFL 1.1") },
        text = {
            val legal = remember { context.assets.open("licenses/Pretendard-OFL.txt").bufferedReader().use { it.readText() } }
            Text(legal, Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall)
        }, confirmButton = { TextButton(onClick = { license = false }) { Text("닫기") } })
}

@Composable
internal fun PrefToggle(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked, change)
    }
    HorizontalDivider()
}

@Composable
internal fun PrefAction(label: String, value: String, action: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = action != null) { action?.invoke() }.padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (value.isNotBlank()) Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
    HorizontalDivider()
}

private fun enabled(options: Map<String, String>, key: String) = options[key] != "false"

private suspend fun copyFont(context: android.content.Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val name = "font-${java.util.UUID.randomUUID()}.ttf"
    val root = File(context.filesDir, "attachments").apply { mkdirs() }
    val target = File(root, name)
    try {
        requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(8192)
                var length = 0
                while (true) {
                    val size = input.read(buffer)
                    if (size == -1) break
                    length += size
                    require(length <= 20 * 1024 * 1024) { "글꼴은 20MB까지 가져올 수 있습니다." }
                    output.write(buffer, 0, size)
                }
                require(length > 0)
            }
        }
        Typeface.createFromFile(target)
        name
    } catch (e: Exception) { target.delete(); throw e }
}

internal val homeLabels = mapOf(
    "weekly" to "이번 주", "routines" to "내 루틴", "recent" to "최근 운동",
    "goals" to "목표", "pr" to "최고기록", "body" to "신체 요약"
)
internal fun homeOrder(options: Map<String, String>) =
    (options["homeOrder"].orEmpty().split(',').filter { it in homeLabels } + homeLabels.keys).distinct()

internal fun homeVisible(widget: String, options: Map<String, String>): Boolean =
    widget == "routines" || (options["home:$widget"]?.toBooleanStrictOrNull() ?: (widget == "weekly" || widget == "recent"))

@Composable
private fun HomePreferences(options: Map<String, String>, save: (String, String) -> Unit, reset: () -> Unit) {
    val order = homeOrder(options)
    order.forEachIndexed { position, key ->
        fun reorder(step: Int) {
            val destination = (position + step).coerceIn(order.indices)
            if (destination == position) return
            val copy = order.toMutableList()
            copy.add(destination, copy.removeAt(position))
            save("homeOrder", copy.joinToString(","))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(homeLabels.getValue(key), Modifier.weight(1f))
            if (key != "routines") Switch(homeVisible(key, options), { save("home:$key", it.toString()) })
            else Text("항상 표시", style = MaterialTheme.typography.labelSmall)
            for ((step, icon) in listOf(-1 to "↑", 1 to "↓")) {
                TextButton(enabled = position + step in order.indices, onClick = { reorder(step) }) { Text(icon) }
            }
            Box(Modifier.size(44.dp).semantics { contentDescription = "${homeLabels.getValue(key)} 위치 변경" }
                .pointerInput(order, key) {
                    var offset = 0f
                    detectDragGesturesAfterLongPress(
                        onDragStart = { offset = 0f },
                        onDragEnd = { reorder((offset / 48.dp.toPx()).toInt()) },
                        onDrag = { change, amount -> change.consume(); offset += amount.y }
                    )
                }, contentAlignment = Alignment.Center) { Text("≡") }
        }
    }
    TextButton(onClick = reset) { Text("기본 구성 복원") }
}

@Composable
private fun KeyboardPreferences(options: Map<String, String>, save: (String, String) -> Unit, change: (String) -> Unit) {
    var weight by rememberSaveable { mutableStateOf(true) }
    val storedHeight = (options["keyHeight"]?.toIntOrNull() ?: 48).coerceIn(44, 64)
    var height by remember(storedHeight) { mutableFloatStateOf(storedHeight.toFloat()) }
    val amounts = keyAmounts(options, weight)
    val suffix = if (weight) "Weight" else "Reps"
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Text("키 높이 · ${height.toInt()} dp", modifier = Modifier.padding(vertical = 6.dp))
            Slider(height, { height = it }, valueRange = 44f..64f, steps = 19,
                onValueChangeFinished = { save("keyHeight", height.toInt().toString()) })
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(weight, { weight = true }, label = { Text("중량") })
                FilterChip(!weight, { weight = false }, label = { Text("횟수") })
            }
            PrefAction("작은 증감 값", labelAmount(amounts.small)) { change("keySmall$suffix") }
            PrefAction("큰 증감 값", labelAmount(amounts.large)) { change("keyLarge$suffix") }
        }
        WorkoutKeypad(weight, options + ("keyHeight" to height.toInt().toString()), amounts)
    }
}
