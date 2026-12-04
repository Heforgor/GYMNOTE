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
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.preferences.PrefAction
import com.gymnote.app.preferences.PrefToggle
import com.gymnote.app.training.Confirm
import com.gymnote.app.training.Options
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
                problem = if (e is IllegalArgumentException || e is IllegalStateException) e.message ?: "작업 실패"
                else if (e is SecurityException) "파일 권한이 없거나 만료되었습니다."
                else "작업을 완료하지 못했습니다. 저장 공간과 파일을 확인하세요."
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
            csvRows = withContext(Dispatchers.IO) { requireNotNull(resolver.openInputStream(uri)).bufferedReader().use(csv::parse) }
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

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        Text("백업", style = MaterialTheme.typography.titleMedium)
        Text("운동·신체 기록, 메모, 고른 첨부 및 사용자 음성이 ZIP에 포함됩니다.",
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 5.dp))
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        options["_device:lastBackup"]?.toLongOrNull()?.let {
            Text("마지막 자동 백업 ${Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime().withSecond(0).withNano(0)}",
                style = MaterialTheme.typography.bodySmall)
        }
        options["_device:backupResult"]?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        val configured = !options[FOLDER_URI].isNullOrBlank()
        PrefAction("자동 백업 폴더", if (configured) "선택됨" else "선택 필요", if (busy) null else { { folder.launch(null) } })
        PrefToggle("매일 자동 백업", options["backupDaily"] == "true") { run("settings") { dao.save(Setting("backupDaily", it.toString())) } }
        PrefToggle("운동 완료 후 백업", options["backupAfterWorkout"] == "true") {
            run("settings") { dao.save(Setting("backupAfterWorkout", it.toString())) }
        }
        if (configured) PrefAction("폴더에 지금 백업", "", if (busy) null else { { run("backup-folder") {
            local.inTree(Uri.parse(options.getValue(FOLDER_URI)))
            dao.save(Setting("_device:lastBackup", System.currentTimeMillis().toString()))
            status = "폴더에 백업했습니다."
        } } })
        if (configured) PrefAction("폴더 백업 이력", "", if (busy) null else { {
            run("backup-history") { folderHistory = local.history(Uri.parse(options.getValue(FOLDER_URI))) }
        } })
        PrefAction("백업 ZIP 내보내기", "", if (busy) null else { { export.launch("GYMNOTE-${LocalDate.now()}.zip") } })
        PrefAction("백업 ZIP 복원", "", if (busy) null else { { restore.launch(arrayOf("application/zip", "application/octet-stream")) } })
        PrefAction("복원 전 보관본", "", if (busy) null else { { chooseRecovery = true } })
        Text("Google Drive", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
        DriveBackup(db, busy, { importing = it }, { status = it })
        Text("Android 파일 선택기에서 Drive가 표시되면 저장하거나 불러올 수 있습니다.", style = MaterialTheme.typography.bodySmall)
        PrefAction("Drive에 파일 저장", "", if (busy) null else { { export.launch("GYMNOTE-${LocalDate.now()}.zip") } })
        PrefAction("Drive 파일 열기", "", if (busy) null else { { restore.launch(arrayOf("application/zip", "application/octet-stream")) } })
        Text("CSV", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
        PrefAction("CSV 내보내기", "", if (busy) null else { { exportForm = true } })
        PrefAction("GYMNOTE 세트 CSV 가져오기", "", if (busy) null else { { csvImport.launch(arrayOf("text/*", "application/octet-stream")) } })
        Text("앱 정보", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
        PrefAction("로그 내보내기", "", if (busy) null else { { logExport.launch("GYMNOTE-errors.txt") } })
        PrefAction("GitHub 빌드·변경 이력", "브라우저") {
            val link = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Heforgor/GYMNOTE/actions/workflows/android.yml"))
            runCatching { context.startActivity(link) }.onFailure { problem = "브라우저에서 GitHub를 열 수 없습니다." }
        }
    }
    importing?.let { snapshot ->
        AlertDialog(onDismissRequest = { if (!busy) importing = null },
            title = { Text("복원 미리보기") },
            text = {
                Column {
                    Text(Instant.ofEpochMilli(snapshot.createdAt).atZone(ZoneId.systemDefault()).toLocalDateTime().toString())
                    Text(snapshot.description)
                    Text("복원 전에 현재 데이터를 별도 ZIP으로 보관합니다.")
                    PrefToggle("현재 기록과 병합", merging) { merging = it }
                }
            }, dismissButton = { TextButton(onClick = { importing = null }, enabled = !busy) { Text("취소") } },
            confirmButton = { TextButton(enabled = !busy, onClick = {
                if (!merging) confirmReplace = true
                else run("merge-zip") {
                    backup.restore(snapshot, true)
                    importing = null
                    status = "백업을 병합했습니다."
                }
            }) { Text(if (merging) "병합" else "교체") } })
        if (confirmReplace) Confirm("데이터 교체", "현재 앱 데이터를 백업 ZIP의 내용으로 교체하시겠습니까?", { confirmReplace = false }, {
            confirmReplace = false
            run("replace-zip") {
                backup.restore(snapshot, false)
                importing = null
                status = "백업에서 복원했습니다."
            }
        }, "교체 후 복원")
    }
    folderHistory?.let { archives ->
        Options("폴더 백업 이력", { if (!busy) folderHistory = null }) {
            if (archives.isEmpty()) Text("저장된 백업이 없습니다.", Modifier.padding(16.dp))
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
    if (chooseRecovery) Options("복원 전 보관본", { chooseRecovery = false }) {
        val copies = remember { backup.recoveries() }
        if (copies.isEmpty()) Text("보관본이 없습니다.", Modifier.padding(16.dp))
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
    if (exportForm) Options("CSV 내보내기", { exportForm = false }) {
        csvTypes.forEach { kind -> PrefAction(kind, if (csvType == kind) "선택됨" else "") { csvType = kind } }
        OutlinedTextField(start, { start = it }, label = { Text("시작 날짜 (YYYY-MM-DD, 선택)") })
        OutlinedTextField(end, { end = it }, label = { Text("종료 날짜 (YYYY-MM-DD, 선택)") })
        val valid = datesValid(start, end)
        TextButton(onClick = { exportForm = false; csvExport.launch("GYMNOTE-${csvTypes.indexOf(csvType)}.csv") }, enabled = valid) {
            Text("저장")
        }
    }
    if (csvRows.isNotEmpty()) CsvPreview(csvRows, exercises, busy, { csvRows = emptyList() }) { mappings ->
        run("csv-import") {
            val (added, duplicates) = csv.import(csvRows, mappings)
            status = "${added}개 운동 추가 · 동일 기록 ${duplicates}개 확인"
            csvRows = emptyList()
        }
    }
    problem?.let { message ->
        AlertDialog(onDismissRequest = { problem = null }, title = { Text("데이터 작업 확인") }, text = { Text(message) },
            confirmButton = { TextButton(onClick = { problem = null }) { Text("닫기") } })
    }
}

@Composable
private fun CsvPreview(rows: List<CsvTransfer.Row>, exercises: List<Exercise>, busy: Boolean, close: () -> Unit,
    confirm: (Map<String, String>) -> Unit) {
    val known = exercises.associateBy { it.id }
    val missing = rows.map { it.item }.distinctBy { it.exerciseId }.filterNot { it.exerciseId in known }
    val mapping = remember(rows) { mutableStateMapOf<String, String>() }
    var choosing by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = { if (!busy) close() }, title = { Text("CSV 가져오기 미리보기") }, text = {
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
            Text("${rows.map { it.workout.id }.distinct().size}개 운동 · ${rows.size}세트")
            missing.forEach { source ->
                PrefAction(source.nameKo, known[mapping[source.exerciseId]]?.nameKo ?: "종목 연결") {
                    choosing = source.exerciseId
                }
            }
        }
    }, dismissButton = { TextButton(onClick = close, enabled = !busy) { Text("취소") } },
        confirmButton = { TextButton(enabled = !busy && missing.all { it.exerciseId in mapping }, onClick = { confirm(mapping.toMap()) }) {
            Text("확인 후 가져오기")
        } })
    choosing?.let { id -> Options("연결할 운동", { choosing = null }) {
        var query by remember { mutableStateOf("") }
        OutlinedTextField(query, { query = it }, label = { Text("운동 검색") }, singleLine = true)
        exercises.filter { it.deletedAt == null && it.nameKo.contains(query) }.take(100).forEach { item ->
            PrefAction(item.nameKo, "") { mapping[id] = item.id; choosing = null }
        }
    } }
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
