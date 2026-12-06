package com.gymnote.app.preferences

import android.Manifest
import android.content.Intent
import android.provider.Settings
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.gymnote.app.R
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.MenuAction
import com.gymnote.app.ui.MenuCard
import com.gymnote.app.ui.MenuHeader
import com.gymnote.app.ui.MenuPage
import com.gymnote.app.ui.MenuSwitch
import com.gymnote.app.ui.LocalMenuRowIcon
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.metrics.DetailChoices
import com.gymnote.app.metrics.SimpleChoiceRows
import androidx.compose.ui.graphics.Color
import com.gymnote.app.ui.MenuIcon
import com.gymnote.app.metrics.SHOW_WORKOUT_ENERGY
import com.gymnote.app.metrics.SHOW_MUSCLE_RECOVERY
import com.gymnote.app.metrics.RECOVERY_REFERENCE_HOURS
import com.gymnote.app.metrics.recoveryReferenceHours
import com.gymnote.app.metrics.recoveryHourChoices
import com.gymnote.app.metrics.BODY_REMINDER
import com.gymnote.app.metrics.BODY_REMINDER_ENABLED_ON
import com.gymnote.app.metrics.BODY_REMINDER_INTERVAL
import com.gymnote.app.metrics.reminderInterval
import com.gymnote.app.training.*
import com.gymnote.app.transfer.BACKUP_FAILURE_NOTICE
import com.gymnote.app.transfer.BACKUP_SUCCESS_NOTICE
import com.gymnote.app.transfer.TransferScreen
import com.gymnote.app.ui.LocalOptions
import com.gymnote.app.ui.GymDesign
import com.gymnote.app.ui.accentFromRgb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

@Composable
fun PreferencesScreen(db: GymDatabase, close: () -> Unit, start: String = "") {
    val context = LocalContext.current
    val links = LocalUriHandler.current
    val options = LocalOptions.current
    val write = rememberWrite()
    val dao = db.dao()
    var page by rememberSaveable(start) { mutableStateOf(start) }
    var license by remember { mutableStateOf("") }
    var textEdit by rememberSaveable { mutableStateOf("") }
    var picker by rememberSaveable { mutableStateOf("") }
    val dashboard = mapOf(
        "일반" to R.string.general, "알림" to R.string.notifications, "운동·루틴" to R.string.workout_routines,
        "휴식 타이머" to R.string.rest_timer, "키보드" to R.string.keypad, "테마" to R.string.theme,
        "운동 화면" to R.string.workout_screen,
        "운동 미디어" to R.string.exercise_media_settings, "통계" to R.string.statistics,
        "백업·복원" to R.string.backup_restore, "앱 정보" to R.string.app_info,
        "라이선스" to R.string.open_source_image_licenses
    )
    fun back() {
        when {
            page.isEmpty() || page == start -> close()
            page == "사용자 음성" -> page = "휴식 타이머"
            else -> page = start
        }
    }
    fun save(key: String, value: String) = write { dao.save(Setting(key, value)) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var exactRestAlarmAllowed by remember { mutableStateOf(SessionNotifications.canScheduleExactRestAlarm(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        exactRestAlarmAllowed = SessionNotifications.canScheduleExactRestAlarm(context)
    }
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
        MenuHeader(gymString(dashboard[page] ?: if (page == "사용자 음성") R.string.voice else R.string.app_settings), ::back)
        if (page == "사용자 음성") {
            VoiceScreen(db)
        } else if (page == "키보드") {
            KeyboardPreferences(options, ::save) { textEdit = it }
        } else if (page == "백업·복원") {
            TransferScreen(db)
        } else MenuPage {
            val groups = listOf(
                R.string.general to listOf("일반" to "settings", "알림" to "bell", "테마" to "pie"),
                R.string.menu_manage_training to listOf("운동·루틴" to "dumbbell", "휴식 타이머" to "time",
                    "키보드" to "calculator", "운동 화면" to "dumbbell",
                    "운동 미디어" to "upload", "통계" to "goal"),
                R.string.menu_manage_data to listOf("백업·복원" to "cloud", "앱 정보" to "info", "라이선스" to "note")
            )
            if (page.isEmpty()) {
                groups.forEach { (section, entries) ->
                    MenuCard(gymString(section)) {
                        entries.forEachIndexed { index, (name, icon) ->
                            MenuAction(gymString(dashboard.getValue(name)), icon, separator = index != entries.lastIndex) {
                                page = name
                            }
                        }
                    }
                }
            } else MenuCard(icon = groups.flatMap { it.second }.toMap()[page] ?: "settings") {
            when (page) {
                "일반" -> {
                    MenuAction(gymString(R.string.language), "globe",
                        value = if (options["language"] == "en") "English" else "한국어", separator = true) { picker = "language" }
                    if (options["language"] == "en") {
                        Text(gymString(R.string.language_incomplete), style = MaterialTheme.typography.bodySmall)
                    }
                    MenuAction(gymString(R.string.weight_unit), "scale", value = options["unit"] ?: "kg",
                        separator = true) { picker = "unit" }
                    MenuAction(gymString(R.string.week_start), "calendar",
                        value = gymString(if (options["weekStart"] == "Sunday") R.string.sunday else R.string.monday),
                        separator = true) { picker = "weekStart" }
                    MenuSwitch(gymString(R.string.clock_format), "time", enabled(options, "clock24"), separator = true) {
                        save("clock24", it.toString())
                    }
                    MenuSwitch(gymString(R.string.button_vibration), "vibration", enabled(options, "haptics"), separator = true) {
                        save("haptics", it.toString())
                    }
                    MenuSwitch(gymString(R.string.keep_screen_on), "phone", enabled(options, "keepScreen"), separator = true) {
                        save("keepScreen", it.toString())
                    }
                }
                "알림" -> {
                    PrefToggle(gymString(R.string.pr_notifications), enabled(options, "prNotice"), { save("prNotice", it.toString()) })
                    PrefToggle(gymString(R.string.goal_notifications), enabled(options, "goalNotice"), { save("goalNotice", it.toString()) })
                    PrefToggle(gymString(R.string.session_status), enabled(options, "sessionNotice"), { save("sessionNotice", it.toString()) })
                    PrefToggle(gymString(R.string.backup_success_notification), options[BACKUP_SUCCESS_NOTICE] == "true", { save(BACKUP_SUCCESS_NOTICE, it.toString()) })
                    PrefToggle(gymString(R.string.backup_failure_notification), enabled(options, BACKUP_FAILURE_NOTICE), { save(BACKUP_FAILURE_NOTICE, it.toString()) })
                    PrefToggle(gymString(R.string.body_reminder), options[BODY_REMINDER] == "true") { on ->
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
                        PrefAction(gymString(R.string.reminder_interval), gymString(R.string.interval_days, reminderInterval(options[BODY_REMINDER_INTERVAL]))) {
                            picker = BODY_REMINDER_INTERVAL
                        }
                    }
                    PrefToggle(gymString(R.string.rest_notifications), enabled(options, "timerEndSound"), { save("timerEndSound", it.toString()) })
                    if (Build.VERSION.SDK_INT >= 31 && !exactRestAlarmAllowed) {
                        PrefAction(gymString(R.string.exact_rest_alarm), gymString(R.string.alarms_and_reminders)) {
                            write {
                                context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                    Uri.fromParts("package", context.packageName, null)))
                            }
                        }
                    }
                    PrefToggle(gymString(R.string.end_vibration), enabled(options, "timerVibration"), { save("timerVibration", it.toString()) })
                }
                "운동·루틴" -> {
                    PrefToggle(gymString(R.string.allow_duplicates), enabled(options, "duplicates"), { save("duplicates", it.toString()) })
                    PrefToggle(gymString(R.string.show_rir), options["useRir"] == "true", { save("useRir", it.toString()) })
                    PrefToggle(gymString(R.string.auto_next), enabled(options, "autoNext"), { save("autoNext", it.toString()) })
                    PrefToggle(gymString(R.string.confirm_routine_update), enabled(options, "confirmRoutineUpdate"), { save("confirmRoutineUpdate", it.toString()) })
                    PrefToggle(gymString(R.string.load_previous_sets), enabled(options, "autoLoad"), { save("autoLoad", it.toString()) })
                    PrefToggle(gymString(R.string.overload_suggestions), enabled(options, "enableOverload"), { save("enableOverload", it.toString()) })
                    PrefAction(gymString(R.string.autosave), gymString(R.string.always_on), null)
                }
                "휴식 타이머" -> {
                    PrefAction(gymString(R.string.default_rest), gymString(R.string.duration_seconds, options["restSeconds"] ?: "60")) { textEdit = "restSeconds" }
                    PrefAction(gymString(R.string.rest_setting_step),
                        gymString(R.string.duration_seconds, restAdjustment(options["restSettingStep"], 10).toString())) { picker = "restSettingStep" }
                    PrefAction(gymString(R.string.rest_live_step),
                        gymString(R.string.duration_seconds, restAdjustment(options["restLiveStep"], 5).toString())) { picker = "restLiveStep" }
                    PrefToggle(gymString(R.string.end_sound), enabled(options, "timerEndSound"), { save("timerEndSound", it.toString()) })
                    PrefToggle(gymString(R.string.auto_full_screen), options["timerFull"] == "true", { save("timerFull", it.toString()) })
                    PrefToggle(gymString(R.string.minimize_timer), enabled(options, "timerMinimize"), { save("timerMinimize", it.toString()) })
                    PrefAction(gymString(R.string.audio_settings), "") { page = "사용자 음성" }
                }
                "테마" -> {
                    PrefAction(gymString(R.string.theme_mode), gymString(when (options["theme"]) { "light" -> R.string.light; "system" -> R.string.system; else -> R.string.dark })) { picker = "theme" }
                    PrefAction(gymString(R.string.accent), options["accent"] ?: GymDesign.defaultAccent) { picker = "accent" }
                    PrefAction(gymString(R.string.font), when (options["font"]) {
                        "custom" -> gymString(R.string.custom_font)
                        "system" -> gymString(R.string.system)
                        "noto" -> "Noto Sans KR"
                        "pretendard" -> "Pretendard"
                        else -> "Jua"
                    }) { picker = "font" }
                    PrefAction(gymString(R.string.font_size), "${((options["fontScale"]?.toDoubleOrNull() ?: 1.0) * 100).toInt()}%") { textEdit = "fontScale" }
                    PrefToggle(gymString(R.string.bold_text), options["bold"] == "true", { save("bold", it.toString()) })
                    PrefAction(gymString(R.string.reset_theme), "") {
                        write { db.withTransaction {
                            mapOf("theme" to "dark", "accent" to GymDesign.defaultAccent, "font" to "pretendard", "fontScale" to "1.0", "bold" to "false")
                                .forEach { (key, value) -> dao.save(Setting(key, value)) }
                        } }
                    }
                }
                "운동 화면" -> listOf(R.string.show_muscles to "showMedia", R.string.show_workout_demo to "showWorkoutDemo",
                    R.string.show_volume to "showVolume",
                    R.string.pinned_notes to "showNotes", R.string.previous_comparison to "showComparison",
                    R.string.current_stats to "showStats", R.string.show_recent_exercise to "showRecentExercise",
                    R.string.plate_tool to "showPlates")
                    .forEach { (label, key) -> PrefToggle(gymString(label), enabled(options, key), { save(key, it.toString()) }) }
                "통계" -> {
                    PrefAction(gymString(R.string.one_rm_formula), options["formula"] ?: "Epley") { picker = "formula" }
                    PrefToggle(gymString(R.string.include_warmup), options["includeWarmup"] == "true", { save("includeWarmup", it.toString()) })
                    PrefToggle(gymString(R.string.include_drop), enabled(options, "includeDrop"), { save("includeDrop", it.toString()) })
                    PrefToggle(gymString(R.string.include_secondary), enabled(options, "includeSecondary"), { save("includeSecondary", it.toString()) })
                    PrefToggle(gymString(R.string.compare_periods), enabled(options, "comparePeriod"), { save("comparePeriod", it.toString()) })
                    PrefToggle(gymString(R.string.show_workout_energy), enabled(options, SHOW_WORKOUT_ENERGY),
                        { save(SHOW_WORKOUT_ENERGY, it.toString()) })
                    PrefToggle(gymString(R.string.show_muscle_recovery), enabled(options, SHOW_MUSCLE_RECOVERY),
                        { save(SHOW_MUSCLE_RECOVERY, it.toString()) })
                    PrefAction(gymString(R.string.recovery_reference_hours),
                        gymString(R.string.recovery_duration_hours, recoveryReferenceHours(options[RECOVERY_REFERENCE_HOURS]))) {
                        picker = RECOVERY_REFERENCE_HOURS
                    }
                    PrefToggle(gymString(R.string.records_by_gym), enabled(options, "prByGym"), { save("prByGym", it.toString()) })
                }
                "운동 미디어" -> ExerciseMediaSettings()
                "라이선스" -> {
                    PrefAction("Jua", "OFL 1.1") { license = "licenses/Jua-OFL.txt" }
                    PrefAction(gymString(R.string.font_license), "OFL 1.1") { license = "licenses/Pretendard-OFL.txt" }
                    PrefAction(gymString(R.string.catalog_license), "MIT") { license = "licenses/exercises-dataset.txt" }
                    PrefAction("Workout Guide", "CC BY-SA 4.0") { license = "licenses/workout-guide.txt" }
                    PrefAction(gymString(R.string.audio_settings), "Pixabay Content License") { license = "rest_audio_licenses.txt" }
                    PrefAction(gymString(R.string.workout_anatomy_license), "MuscleMap · MIT") {
                        license = "workout_anatomy/LICENSE.txt"
                    }
                    PrefAction("© Gym visual — Aliaksandr Makatserchyk", "https://gymvisual.com/") {
                        links.openUri("https://gymvisual.com/content/9-license")
                    }
                }
                "앱 정보" -> {
                    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
                    PrefAction("GYMNOTE", version, null)
                    PrefAction(gymString(R.string.github_releases), "") {
                        links.openUri("https://github.com/Heforgor/GYMNOTE/releases")
                    }
                    PrefAction(gymString(R.string.open_source_image_licenses), "") { page = "라이선스" }
                }
            }
            }
        }
    }
    if (picker.isNotEmpty()) {
        val choices = when (picker) {
            "unit" -> listOf("kg" to "kg", "lb" to "lb")
            "language" -> listOf("ko" to "한국어", "en" to "English")
            "restSettingStep", "restLiveStep" -> restAdjustmentChoices.map {
                it.toString() to gymString(R.string.duration_seconds, it.toString())
            }
            "weekStart" -> listOf("Monday" to gymString(R.string.monday), "Sunday" to gymString(R.string.sunday))
            BODY_REMINDER_INTERVAL -> listOf(1, 3, 7, 14, 30).map { it.toString() to gymString(R.string.interval_days, it) }
            RECOVERY_REFERENCE_HOURS -> recoveryHourChoices.map { it.toString() to gymString(R.string.recovery_duration_hours, it) }
            "theme" -> listOf("dark" to gymString(R.string.dark), "light" to gymString(R.string.light), "system" to gymString(R.string.system))
            "font" -> listOf("jua" to "Jua", "pretendard" to "Pretendard", "system" to gymString(R.string.system), "noto" to "Noto Sans KR", "file" to gymString(R.string.import_font))
            "accent" -> listOf(GymDesign.defaultAccent to gymString(R.string.lime), "#72CCFF" to gymString(R.string.sky_blue),
                "#FF9E56" to gymString(R.string.orange), "#D7A7FA" to gymString(R.string.purple),
                "hex" to gymString(R.string.custom_hex), "rgb" to gymString(R.string.custom_rgb))
            else -> listOf("Epley" to "Epley", "Brzycki" to "Brzycki")
        }
        val title = when (picker) {
            "language" -> gymString(R.string.language)
            "unit" -> gymString(R.string.weight_unit)
            "weekStart" -> gymString(R.string.week_start)
            "restSettingStep" -> gymString(R.string.rest_setting_step)
            "restLiveStep" -> gymString(R.string.rest_live_step)
            "theme" -> gymString(R.string.theme)
            "font" -> gymString(R.string.font)
            "accent" -> gymString(R.string.accent)
            BODY_REMINDER_INTERVAL -> gymString(R.string.reminder_interval)
            RECOVERY_REFERENCE_HOURS -> gymString(R.string.recovery_reference_hours)
            else -> gymString(R.string.choose)
        }
        val selected = when (picker) {
            BODY_REMINDER_INTERVAL -> reminderInterval(options[picker]).toString()
            RECOVERY_REFERENCE_HOURS -> recoveryReferenceHours(options[picker]).toString()
            "language" -> options[picker] ?: "ko"
            "unit" -> options[picker] ?: "kg"
            "weekStart" -> options[picker] ?: "Monday"
            "theme" -> options[picker] ?: "dark"
            "accent" -> options[picker] ?: GymDesign.defaultAccent
            "formula" -> options[picker] ?: "Epley"
            "font" -> options[picker] ?: "jua"
            "restSettingStep" -> restAdjustment(options[picker], 10).toString()
            "restLiveStep" -> restAdjustment(options[picker], 5).toString()
            else -> options[picker]
        }
        val choose: (String) -> Unit = { value ->
            when (value) {
                "file" -> font.launch(arrayOf("font/*", "application/octet-stream"))
                "hex" -> textEdit = "accent"
                "rgb" -> textEdit = "accentRgb"
                else -> save(picker, value)
            }
            picker = ""
        }
        if (picker == BODY_REMINDER_INTERVAL) {
            Options(title, { picker = "" }) {
                choices.forEach { (value, label) ->
                    PrefAction(label, if (selected == value) gymString(R.string.gym_selected) else "") { choose(value) }
                }
            }
        } else if (picker in listOf("font", "accent")) {
            val actions = setOf("file", "hex", "rgb")
            val optionsOnly = choices.filterNot { it.first in actions }
            EntryOptionSheet(title, { picker = "" }) {
                SimpleChoiceRows(optionsOnly.map { it.second }, optionsOnly.indexOfFirst { it.first == selected }) {
                    choose(optionsOnly[it].first)
                }
                choices.filter { it.first in actions }.forEach { (value, label) ->
                    TrainingActionRow(label, { choose(value) }) {
                        if (value == "file") MenuIcon("upload", Color.White, Modifier.size(21.dp))
                        else EntryMark("pencil", Color.White, Modifier.size(21.dp))
                    }
                }
            }
        } else DetailChoices(title, choices.map { it.second }, choices.indexOfFirst { it.first == selected },
            { picker = "" }) { choose(choices[it].first) }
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
            "accentRgb" -> gymString(R.string.accent_rgb_input)
            else -> "기본 휴식 시간 (0~600초)"
        }
        val default = when {
            key.startsWith("key") -> {
                val values = keyAmounts(options, weight = key.endsWith("Weight"))
                labelAmount(if (key.startsWith("keySmall")) values.small else values.large)
            }
            key == "fontScale" -> "1"
            key == "accent" -> GymDesign.defaultAccent
            key == "accentRgb" -> {
                val hex = options["accent"] ?: GymDesign.defaultAccent
                runCatching { hex.removePrefix("#").chunked(2).joinToString(", ") { it.toInt(16).toString() } }
                    .getOrDefault("163, 255, 18")
            }
            else -> "60"
        }
        EditText(title, options[key] ?: default, { textEdit = "" }) { value ->
            write {
                val valid = when (key) { "accent" -> value.matches(Regex("#[0-9a-fA-F]{6}"))
                    "accentRgb" -> accentFromRgb(value) != null
                    "fontScale" -> value.toDoubleOrNull()?.let { it in .85..1.4 } == true
                    "keySmallWeight", "keyLargeWeight" -> value.toDoubleOrNull()?.let { it.isFinite() && it in 0.000001..1000.0 } == true
                    "keySmallReps", "keyLargeReps" -> value.toIntOrNull()?.let { it in 1..1000 } == true
                    else -> value.toIntOrNull()?.let { it in 0..600 } == true
                }
                require(valid) { "설정 범위를 확인해 주세요." }
                dao.save(if (key == "accentRgb") Setting("accent", requireNotNull(accentFromRgb(value))) else Setting(key, value))
                textEdit = ""
            }
        }
    }
    if (license.isNotEmpty()) AlertDialog(onDismissRequest = { license = "" },
        title = {
            Text(when (license) {
                "licenses/Jua-OFL.txt" -> "Jua · SIL OFL 1.1"
                "licenses/workout-guide.txt" -> "Workout Guide · CC BY-SA 4.0"
                "licenses/Pretendard-OFL.txt" -> "Pretendard · SIL OFL 1.1"
                "workout_anatomy/LICENSE.txt" -> "MuscleMap · MIT"
                "rest_audio_licenses.txt" -> "Pixabay Content License"
                else -> "exercises-dataset · MIT"
            })
        },
        text = {
            val legal = remember(license) { context.assets.open(license).bufferedReader().use { it.readText() } }
            Text(legal, Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall)
        }, confirmButton = { TextButton(onClick = { license = "" }) { Text(gymString(R.string.close)) } })
}

@Composable
internal fun PrefToggle(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    val icon = LocalMenuRowIcon.current
    if (icon != null) {
        MenuSwitch(label, icon, checked, separator = true, change = change)
        return
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked, change)
    }
    HorizontalDivider()
}

@Composable
internal fun PrefAction(label: String, value: String, action: (() -> Unit)?) {
    val icon = LocalMenuRowIcon.current
    if (icon != null) {
        MenuAction(label, icon, value = value, separator = true, onClick = action)
        return
    }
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
    "recent" to R.string.recent,
    "goals" to R.string.goals, "pr" to R.string.personal_records, "body" to R.string.body_summary,
    "recovery" to R.string.muscle_recovery
)
internal fun homeOrder(options: Map<String, String>) =
    (options["homeOrder"].orEmpty().split(',').filter { it in homeLabels } + homeLabels.keys).distinct()

internal fun homeVisible(widget: String, options: Map<String, String>): Boolean =
    options["home:$widget"]?.toBooleanStrictOrNull() ?: (widget == "recent")

@Composable
private fun KeyboardPreferences(options: Map<String, String>, save: (String, String) -> Unit, change: (String) -> Unit) {
    var weight by rememberSaveable { mutableStateOf(true) }
    val storedHeight = (options["keyHeight"]?.toIntOrNull() ?: com.gymnote.app.training.WorkoutEntryDesign.keypadDefaultHeight).coerceIn(44, 64)
    var height by remember(storedHeight) { mutableFloatStateOf(storedHeight.toFloat()) }
    val amounts = keyAmounts(options, weight)
    val suffix = if (weight) "Weight" else "Reps"
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            MenuPage {
                MenuCard(icon = "calculator") {
                    Column(Modifier.padding(horizontal = GymDesign.menuInset)) {
            Text("키 높이 · ${height.toInt()} dp", modifier = Modifier.padding(vertical = 6.dp))
            Slider(height, { height = it }, valueRange = 44f..64f, steps = 19,
                onValueChangeFinished = { save("keyHeight", height.toInt().toString()) })
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(weight, { weight = true }, label = { Text(gymString(R.string.load_weight)) })
                FilterChip(!weight, { weight = false }, label = { Text(gymString(R.string.repetition_count)) })
            }
            PrefAction(gymString(R.string.small_step), labelAmount(amounts.small)) { change("keySmall$suffix") }
            PrefAction(gymString(R.string.large_step), labelAmount(amounts.large)) { change("keyLarge$suffix") }
                    }
                }
            }
        }
        WorkoutKeypad(weight, options + ("keyHeight" to height.toInt().toString()), amounts)
    }
}
