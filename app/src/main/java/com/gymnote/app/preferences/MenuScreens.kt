package com.gymnote.app.preferences

import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.room.withTransaction
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.training.*
import com.gymnote.app.ui.LocalOptions

@Composable
internal fun MenuScreen(open: (String) -> Unit) {
    val options = LocalOptions.current
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    Column(Modifier.fillMaxSize()) {
        TitleBar("메뉴") { TextButton(onClick = { open("settings") }) { Text("설정") } }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            OutlinedButton(onClick = { open("profile") }, modifier = Modifier.fillMaxWidth()) {
                Text(options["nickname"]?.ifBlank { "프로필" } ?: "프로필")
            }
            listOf("운동 목록" to "catalog", "모든 메모" to "notes", "목표" to "goals", "헬스장·기구" to "places")
                .forEach { (label, route) -> PrefAction(label, "") { open(route) } }
            Text("계산기", Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleSmall)
            listOf("1RM", "원판", "칼로리", "매크로").forEach { kind -> PrefAction(kind, "") { open("calc/$kind") } }
            Text("데이터", Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleSmall)
            PrefAction("백업·복원, 가져오기·내보내기", "") { open("transfer") }
            PrefAction("휴지통", "") { open("trash") }
            PrefAction("앱 버전", version) { open("info") }
            PrefAction("업데이트", "") { open("update") }
        }
    }
}

@Composable
internal fun ProfileScreen(db: GymDatabase, close: () -> Unit) {
    val options = LocalOptions.current
    val context = LocalContext.current
    val write = rememberWrite()
    var name by rememberSaveable { mutableStateOf(options["nickname"].orEmpty()) }
    var age by rememberSaveable { mutableStateOf(options["profileAge"].orEmpty()) }
    var height by rememberSaveable { mutableStateOf(options["profileHeight"].orEmpty()) }
    var sex by rememberSaveable { mutableStateOf(options["profileSex"].orEmpty()) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { pending = it?.toString() }
    BackHandler(onBack = close)
    Column(Modifier.fillMaxSize()) {
        TitleBar("프로필", close)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            options["profilePhoto"]?.takeIf { pending == null }?.let { NoteAttachment(it) }
            TextButton(onClick = { picker.launch(arrayOf("image/*")) }) { Text(if (pending == null) "프로필 사진 선택" else "새 사진 선택됨") }
            OutlinedTextField(name, { name = it }, label = { Text("닉네임") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(age, { age = it }, label = { Text("나이 (선택)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(height, { height = it }, label = { Text("키 (cm, 선택)") }, modifier = Modifier.fillMaxWidth())
            Row { listOf("", "남성", "여성").forEach {
                FilterChip(selected = sex == it, onClick = { sex = it }, label = { Text(it.ifBlank { "미설정" }) })
            } }
            Solid("저장", { write {
                require(age.isBlank() || age.toIntOrNull()?.let { it in 1..120 } == true) { "나이를 확인해 주세요." }
                require(height.isBlank() || height.toDoubleOrNull()?.let { it in 1.0..300.0 } == true) { "키를 확인해 주세요." }
                val file = pending?.let { copyAttachment(context, Uri.parse(it), "profile", allowVideo = false) }
                db.withTransaction {
                    val dao = db.dao()
                    mapOf("nickname" to name.trim(), "profileAge" to age, "profileHeight" to height, "profileSex" to sex)
                        .forEach { (key, value) -> dao.save(Setting(key, value)) }
                    if (file != null) dao.save(Setting("profilePhoto", file))
                }
                close()
            } }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
internal fun AllNotesScreen(db: GymDatabase, close: () -> Unit) {
    val notes by remember(db) { db.dao().notes() }.collectAsStateWithLifecycle(emptyList())
    val catalog by remember(db) { db.dao().exercises() }.collectAsStateWithLifecycle(emptyList())
    var query by rememberSaveable { mutableStateOf("") }
    var exerciseId by rememberSaveable { mutableStateOf<String?>(null) }
    val active = notes.filter { it.deletedAt == null }
    val grouped = active.groupBy { it.exerciseId }
    BackHandler { if (exerciseId != null) exerciseId = null else close() }
    Column(Modifier.fillMaxSize()) {
        TitleBar("모든 메모", close)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            label = { Text("메모 또는 종목 검색") }, singleLine = true)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            val matches = grouped.filter { (id, rows) ->
                val exercise = catalog.find { it.id == id }
                exercise?.nameKo?.contains(query.trim(), true) == true ||
                    exercise?.nameEn?.contains(query.trim(), true) == true ||
                    rows.any { it.text.contains(query.trim(), true) }
            }
            if (matches.isEmpty()) Text("표시할 메모가 없습니다.", Modifier.padding(vertical = 14.dp))
            matches.forEach { (id, rows) ->
                val exercise = catalog.find { it.id == id }
                PrefAction(exercise?.nameKo ?: "운동", "${rows.size}개") { exerciseId = id }
                rows.take(2).forEach { note -> Text(note.text.ifBlank { "첨부 메모" },
                    style = MaterialTheme.typography.bodySmall, maxLines = 1) }
            }
        }
    }
    exerciseId?.let { id ->
        ExerciseNotes(db, id, grouped[id].orEmpty(), LocalOptions.current["noteHelpClosed"] != "true") { exerciseId = null }
    }
}
