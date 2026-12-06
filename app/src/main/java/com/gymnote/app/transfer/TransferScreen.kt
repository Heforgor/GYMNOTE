package com.gymnote.app.transfer

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.GymDesign
import com.gymnote.app.ui.MenuAction
import com.gymnote.app.ui.MenuCard
import com.gymnote.app.ui.MenuPage
import com.gymnote.app.ui.MenuSwitch
import com.gymnote.app.R
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.ExerciseDataset
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.data.isCardio
import com.gymnote.app.preferences.PrefAction
import com.gymnote.app.preferences.PrefToggle
import com.gymnote.app.training.Confirm
import com.gymnote.app.training.Options
import com.gymnote.app.training.SearchableExerciseSheet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun TransferScreen(db: GymDatabase) {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val dao = db.dao()
    val backup = remember(context, db) { BackupStore(context, db) }
    val local = remember(context, db) { LocalBackup(context, db) }
    val csv = remember(db) { CsvTransfer(db) }
    val settings by remember(db) { dao.settings() }.collectAsStateWithLifecycle(emptyList())
    val exercises by remember(db) { dao.exercises() }.collectAsStateWithLifecycle(emptyList())
    val options = settings.associate { it.key to it.value }
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf<Snapshot?>(null) }
    var merging by remember { mutableStateOf(false) }
    var confirmReplace by remember { mutableStateOf(false) }
    var fleekFile by remember { mutableStateOf<FleekCsvFile?>(null) }
    var csvRows by remember { mutableStateOf<List<CsvTransfer.Row>>(emptyList()) }
    var csvType by rememberSaveable { mutableStateOf("세트") }
    var start by rememberSaveable { mutableStateOf("") }
    var end by rememberSaveable { mutableStateOf("") }
    var exportForm by rememberSaveable { mutableStateOf(false) }
    var chooseRecovery by remember { mutableStateOf(false) }
    var folderHistory by remember { mutableStateOf<List<LocalArchive>?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun run(action: String, task: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { task() }
            catch (cancel: CancellationException) { throw cancel }
            catch (e: Exception) {
                LocalTransferLog.add(context, action, e.javaClass.simpleName)
                problem = when (e) {
                    is IllegalArgumentException, is IllegalStateException -> e.message ?: "작업 실패"
                    is SecurityException -> "파일 권한이 없거나 만료되었습니다."
                    is android.database.sqlite.SQLiteFullException -> "기기 저장 공간이 부족합니다."
                    is android.database.sqlite.SQLiteConstraintException -> "기존 데이터와 식별자가 충돌해 저장을 취소했습니다."
                    is java.io.FileNotFoundException -> "선택한 파일을 찾거나 열 수 없습니다."
                    else -> "작업을 완료하지 못했습니다. 저장 공간과 파일을 확인하세요."
                }
            } finally { busy = false }
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) run("zip-export") {
            local.output(uri)
            status = "백업 ZIP을 저장하고 내용 일치를 확인했습니다."
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run("zip-read") {
            importing = local.read(uri)
        }
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) run("folder-select") {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            val previous = dao.setting(FOLDER_URI)
            dao.save(Setting(FOLDER_URI, uri.toString()))
            if (previous != null && previous != uri.toString()) runCatching {
                resolver.releasePersistableUriPermission(Uri.parse(previous), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        }
    }
    val csvExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) run("csv-export") {
            withContext(Dispatchers.IO) {
                val first = start.takeIf { it.isNotBlank() }?.let(LocalDate::parse)
                val last = end.takeIf { it.isNotBlank() }?.let(LocalDate::parse)
                require(first == null || last == null || first <= last)
                requireNotNull(resolver.openOutputStream(uri, "wt")).bufferedWriter().use { csv.export(csvType, first, last, it) }
            }
            status = "CSV를 저장했습니다."
        }
    }
    val csvImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run("csv-read") {
            val header = withContext(Dispatchers.IO) {
                requireNotNull(resolver.openInputStream(uri)).bufferedReader().use(Csv::header)
            }
            when (header) {
                fleekColumns -> {
                    ExerciseDataset.install(context, db)
                    fleekFile = withContext(Dispatchers.IO) {
                        requireNotNull(resolver.openInputStream(uri)).use(FleekCsvFile::read)
                    }
                }
                setColumns -> {
                    ExerciseDataset.install(context, db)
                    csvRows = withContext(Dispatchers.IO) {
                        requireNotNull(resolver.openInputStream(uri)).bufferedReader().use(csv::parse)
                    }
                }
                else -> error("지원하지 않는 CSV 헤더입니다. 플릭 운동 기록 CSV 또는 GYMNOTE 세트 CSV를 선택하세요.")
            }
        }
    }
    val logExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) run("log-export") {
            withContext(Dispatchers.IO) {
                requireNotNull(resolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(LocalTransferLog.read(context)) }
            }
            status = "오류 로그를 저장했습니다."
        }
    }
    DisposableEffect(importing) { val snapshot = importing; onDispose { snapshot?.close() } }

    MenuPage {
        MenuCard {
            MenuAction(gymString(R.string.menu_backup_protection), "shield",
                detail = gymString(R.string.backup_contents), featured = true)
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        options["_device:lastBackup"]?.toLongOrNull()?.let {
            Text(gymString(R.string.backup_last,
                Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime().withSecond(0).withNano(0).toString()),
                style = MaterialTheme.typography.bodySmall)
        }
        options["_device:backupResult"]?.let { Text(backupStatusLabel(it), style = MaterialTheme.typography.bodySmall) }
        val configured = !options[FOLDER_URI].isNullOrBlank()
        MenuCard(gymString(R.string.menu_automatic_backup), icon = "folder") {
            MenuAction(gymString(R.string.auto_backup_folder), "folder",
                value = gymString(if (configured) R.string.menu_backup_selected else R.string.menu_backup_required),
                separator = true, onClick = if (busy) null else { { folder.launch(null) } })
            MenuSwitch(gymString(R.string.backup_daily), "calendar", options["backupDaily"] == "true", separator = true) {
                run("settings") { dao.save(Setting("backupDaily", it.toString())) }
            }
            MenuSwitch(gymString(R.string.backup_after_workout), "dumbbell", options["backupAfterWorkout"] == "true") {
                run("settings") { dao.save(Setting("backupAfterWorkout", it.toString())) }
            }
        }
        MenuCard(gymString(R.string.menu_local_backups)) {
            if (configured) MenuAction(gymString(R.string.backup_now), "folder", separator = true, onClick =
                if (busy) null else { { run("backup-folder") {
                    local.inTree(Uri.parse(options.getValue(FOLDER_URI)))
                    dao.save(Setting("_device:lastBackup", System.currentTimeMillis().toString()))
                    status = "폴더에 백업했습니다."
                } } })
            if (configured) MenuAction(gymString(R.string.local_backup_history), "time", separator = true, onClick =
                if (busy) null else { { run("backup-history") {
                    folderHistory = local.history(Uri.parse(options.getValue(FOLDER_URI)))
                } } })
            MenuAction(gymString(R.string.export_zip), "upload", separator = true,
                onClick = if (busy) null else { { export.launch("GYMNOTE-${LocalDate.now()}.zip") } })
            MenuAction(gymString(R.string.restore_zip), "download", separator = true,
                onClick = if (busy) null else { { restore.launch(arrayOf("application/zip", "application/octet-stream")) } })
            MenuAction(gymString(R.string.pre_restore_copies), "time", onClick = if (busy) null else { { chooseRecovery = true } })
        }
        MenuCard("Google Drive", icon = "cloud") {
            DriveBackup(db, busy, { importing = it }, { status = it })
            Text(gymString(R.string.drive_file_picker), Modifier.padding(horizontal = GymDesign.menuInset,
                vertical = GymDesign.menuTitleGap), style = MaterialTheme.typography.bodySmall)
            MenuAction(gymString(R.string.drive_save_file), "upload", separator = true,
                onClick = if (busy) null else { { export.launch("GYMNOTE-${LocalDate.now()}.zip") } })
            MenuAction(gymString(R.string.drive_open_file), "download",
                onClick = if (busy) null else { { restore.launch(arrayOf("application/zip", "application/octet-stream")) } })
        }
        MenuCard(gymString(R.string.menu_csv)) {
            MenuAction(gymString(R.string.export_csv), "upload", separator = true, onClick = if (busy) null else { { exportForm = true } })
            MenuAction(gymString(R.string.import_gymnote_csv), "download",
                onClick = if (busy) null else { { csvImport.launch(arrayOf("text/*", "application/octet-stream")) } })
        }
        MenuCard(gymString(R.string.app_info)) {
            MenuAction(gymString(R.string.export_logs), "note", separator = true,
                onClick = if (busy) null else { { logExport.launch("GYMNOTE-errors.txt") } })
            MenuAction(gymString(R.string.build_history), "note") {
                val link = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Heforgor/GYMNOTE/actions/workflows/android.yml"))
                runCatching { context.startActivity(link) }.onFailure { problem = "브라우저에서 GitHub를 열 수 없습니다." }
            }
        }
    }
    importing?.let { snapshot ->
        AlertDialog(onDismissRequest = { if (!busy) importing = null },
            title = { Text(gymString(R.string.restore_preview)) },
            text = {
                Column {
                    Text(Instant.ofEpochMilli(snapshot.createdAt).atZone(ZoneId.systemDefault()).toLocalDateTime().toString())
                    Text(snapshot.description)
                    Text(gymString(R.string.pre_restore_message))
                    PrefToggle(gymString(R.string.merge_records), merging) { merging = it }
                }
            }, dismissButton = { TextButton(onClick = { importing = null }, enabled = !busy) { Text(gymString(R.string.cancel)) } },
            confirmButton = { TextButton(enabled = !busy, onClick = {
                if (!merging) confirmReplace = true
                else run("merge-zip") {
                    backup.restore(snapshot, true)
                    importing = null
                    status = "백업을 병합했습니다."
                }
            }) { Text(gymString(if (merging) R.string.merge else R.string.replace)) } })
        if (confirmReplace) Confirm(gymString(R.string.replace_data), gymString(R.string.restore_replace_prompt), { confirmReplace = false }, {
            confirmReplace = false
            run("replace-zip") {
                backup.restore(snapshot, false)
                importing = null
                status = "백업에서 복원했습니다."
            }
        }, gymString(R.string.replace_and_restore))
    }
    folderHistory?.let { archives ->
        Options(gymString(R.string.local_backup_history), { if (!busy) folderHistory = null }) {
            if (archives.isEmpty()) Text(gymString(R.string.backups_empty), Modifier.padding(16.dp))
            archives.forEach { archive ->
                PrefAction(archive.name, "", if (busy) null else { {
                    run("backup-history-open") {
                        importing = local.read(archive.uri)
                        folderHistory = null
                    }
                } })
            }
        }
    }
    if (chooseRecovery) Options(gymString(R.string.pre_restore_copies), { chooseRecovery = false }) {
        val copies = remember { backup.recoveries() }
        if (copies.isEmpty()) Text(gymString(R.string.recovery_empty), Modifier.padding(16.dp))
        copies.forEach { file ->
            val date = file.name.substringBefore('-').toLongOrNull()?.let {
                Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime().withNano(0)
            }
            PrefAction(date?.toString() ?: "복원 전 보관본", "${file.length() / 1024} KB") {
                chooseRecovery = false
                run("inspect-local") { importing = backup.inspect(file) }
            }
        }
    }
    if (exportForm) Options(gymString(R.string.export_csv), { exportForm = false }) {
        csvTypes.forEach { kind -> PrefAction(kind, if (csvType == kind) "선택됨" else "") { csvType = kind } }
        OutlinedTextField(start, { start = it }, label = { Text(gymString(R.string.optional_start)) })
        OutlinedTextField(end, { end = it }, label = { Text(gymString(R.string.optional_end)) })
        val valid = datesValid(start, end)
        TextButton(onClick = { exportForm = false; csvExport.launch("GYMNOTE-${csvTypes.indexOf(csvType)}.csv") }, enabled = valid) {
            Text(gymString(R.string.save))
        }
    }
    fleekFile?.let { file ->
        FleekImportScreen(db, file, exercises, options, busy, close = { fleekFile = null }) { mapping, staged, manual ->
            run("fleek-csv-import") {
                val result = csv.importFleek(file, mapping, staged, manual)
                status = "운동 기록 ${result.workouts}개 · ${result.sets}세트 가져오기 완료 · 신규 커스텀 운동 ${result.customExercises}개"
                fleekFile = null
            }
        }
    }
    if (csvRows.isNotEmpty()) CsvPreview(csvRows, exercises, options, busy, { csvRows = emptyList() }) { mappings, manual ->
        run("csv-import") {
            val result = csv.importGymnote(csvRows, mappings, manual)
            status = "운동 기록 ${result.workouts}개 · ${result.sets}세트 · 신규 커스텀 운동 ${result.customExercises}개 · 동일 기록 ${result.duplicates}개"
            csvRows = emptyList()
        }
    }
    problem?.let { message ->
        AlertDialog(onDismissRequest = { problem = null }, title = { Text(gymString(R.string.transfer_result)) }, text = { Text(message) },
            confirmButton = { TextButton(onClick = { problem = null }) { Text(gymString(R.string.close)) } })
    }
}

@Composable
private fun CsvPreview(rows: List<CsvTransfer.Row>, exercises: List<Exercise>, settings: Map<String, String>, busy: Boolean, close: () -> Unit,
    confirm: (Map<String, String>, Set<String>) -> Unit) {
    val strength = remember(exercises) { exercises.filter { it.deletedAt == null && !it.isCardio } }
    val known = remember(exercises) { exercises.associateBy { it.id } }
    val missing = rows.map { it.item }.distinctBy { it.exerciseId }
    val matcher = remember(exercises, settings) { CsvExerciseMatcher(exercises, settings) }
    val automatic = remember(missing, matcher) {
        missing.mapNotNull { source -> matcher.gymnote(source)?.let { source.exerciseId to it.id } }.toMap()
    }
    val mapping = remember(rows) { mutableStateMapOf<String, String>() }
    val resolved = automatic + mapping
    var choosing by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = { if (!busy) close() }, title = { Text(gymString(R.string.csv_import_preview)) }, text = {
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            Text("${rows.map { it.workout.id }.distinct().size}개 운동 · ${rows.size}세트")
            if (missing.any { it.exerciseId !in resolved }) Text("미매칭 종목은 원본 이름으로 자동 등록됩니다.")
            missing.forEach { source ->
                PrefAction(source.nameKo, known[resolved[source.exerciseId]]?.nameKo ?: "종목 연결") {
                    choosing = source.exerciseId
                }
                if (source.exerciseId !in resolved) {
                    matcher.suggestions(source.nameKo, source.weightMode).forEach { candidate ->
                        PrefAction(candidate.nameKo, "추천") { mapping[source.exerciseId] = candidate.id }
                    }
                }
            }
        }
    }, dismissButton = { TextButton(onClick = close, enabled = !busy) { Text(gymString(R.string.cancel)) } },
        confirmButton = { TextButton(enabled = !busy, onClick = { confirm(resolved, mapping.keys.toSet()) }) {
            Text(gymString(R.string.confirm_import))
        } })
    choosing?.let { id ->
        SearchableExerciseSheet(gymString(R.string.map_exercise), strength, { choosing = null }) { item ->
            mapping[id] = item.id
            choosing = null
        }
    }
}

private fun datesValid(start: String, end: String): Boolean = runCatching {
    val first = start.takeIf(String::isNotBlank)?.let(LocalDate::parse)
    val last = end.takeIf(String::isNotBlank)?.let(LocalDate::parse)
    first == null || last == null || first <= last
}.getOrDefault(false)

internal object LocalTransferLog {
    suspend fun add(context: android.content.Context, action: String, code: String) = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(context.filesDir, "transfer-errors.log")
            val next = (read(context).lineSequence().filter(String::isNotBlank).toList() +
                "${Instant.now()} ${action.filter { it.isLetterOrDigit() || it == '-' }} ${code.filter(Char::isLetterOrDigit)}").takeLast(40)
            file.writeText(next.joinToString("\n", postfix = "\n"))
        }
        Unit
    }
    fun read(context: android.content.Context) = File(context.filesDir, "transfer-errors.log").takeIf { it.isFile }?.readText().orEmpty()
}
