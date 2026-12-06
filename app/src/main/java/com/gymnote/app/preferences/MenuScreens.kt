package com.gymnote.app.preferences

import com.gymnote.app.ui.displayName
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.withTransaction
import com.gymnote.app.R
import com.gymnote.app.ui.gymString
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.training.*
import com.gymnote.app.ui.LocalOptions
import com.gymnote.app.ui.MenuAction
import com.gymnote.app.ui.MenuCard
import com.gymnote.app.ui.MenuHeader
import com.gymnote.app.ui.MenuPage
import com.gymnote.app.ui.GymDesign

@Composable
internal fun MenuScreen(open: (String) -> Unit) {
    val options = LocalOptions.current
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    val profileDetail = listOfNotNull(options["nickname"]?.takeIf(String::isNotBlank),
        gymString(R.string.menu_profile_detail)).joinToString(" · ")
    Column(Modifier.fillMaxSize()) {
        MenuHeader(gymString(R.string.menu), settings = { open("settings") })
        MenuPage {
            MenuCard { MenuAction(gymString(R.string.menu_profile), "profile", detail = profileDetail, featured = true) { open("profile") } }
            MenuCard(gymString(R.string.menu_manage_training)) {
                MenuAction(gymString(R.string.exercise_catalog), "dumbbell", separator = true) { open("catalog") }
                MenuAction(gymString(R.string.all_notes), "note") { open("notes") }
            }
            MenuCard(gymString(R.string.calculators)) {
                MenuAction(gymString(R.string.menu_calculator_title, "1RM"), "calculator", separator = true) { open("calc/1RM") }
                MenuAction(gymString(R.string.menu_calculator_title, gymString(R.string.calories)), "fire", separator = true, labelSuffix = "(Beta)") { open("calc/칼로리") }
                MenuAction(gymString(R.string.menu_calculator_title, gymString(R.string.macros)), "pie", labelSuffix = "(Beta)") { open("calc/매크로") }
            }
            MenuCard(gymString(R.string.menu_manage_data)) {
                MenuAction(gymString(R.string.data_transfer), "cloud", separator = true) { open("transfer") }
                MenuAction("CSV 운동 매칭 관리", "link", detail = "기존 운동 연결 확인 및 변경", separator = true,
                    iconContent = { EntryMark("link", MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(19.dp)) }) {
                    open("csv-matches")
                }
                MenuAction(gymString(R.string.trash), "trash") { open("trash") }
            }
            MenuCard(gymString(R.string.app_info)) {
                MenuAction(gymString(R.string.app_version), "info", value = version, separator = true) { open("info") }
                MenuAction(gymString(R.string.updates), "download") { open("update") }
            }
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
        MenuHeader(gymString(R.string.profile), close)
        MenuPage {
            MenuCard(icon = "profile") {
            options["profilePhoto"]?.takeIf { pending == null }?.let { NoteAttachment(it) }
            TextButton(onClick = { picker.launch(arrayOf("image/*")) }) { Text(gymString(if (pending == null) R.string.profile_photo else R.string.new_photo)) }
            Column(Modifier.fillMaxWidth().padding(GymDesign.menuInset), verticalArrangement = Arrangement.spacedBy(GymDesign.menuTitleGap)) {
            OutlinedTextField(name, { name = it }, label = { Text(gymString(R.string.nickname)) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(age, { age = it }, label = { Text(gymString(R.string.age_optional)) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(height, { height = it }, label = { Text(gymString(R.string.height_optional)) }, modifier = Modifier.fillMaxWidth())
            Row {
                listOf("" to R.string.unspecified, "남성" to R.string.male, "여성" to R.string.female).forEach { (value, label) ->
                    FilterChip(selected = sex == value, onClick = { sex = value }, label = { Text(gymString(label)) })
                }
            }
            Solid(gymString(R.string.save), { write {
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
        MenuHeader(gymString(R.string.all_notes), close)
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            label = { Text(gymString(R.string.notes_search)) }, singleLine = true)
        MenuPage {
            val matches = grouped.filter { (id, rows) ->
                val exercise = catalog.find { it.id == id }
                exercise?.nameKo?.contains(query.trim(), true) == true ||
                    exercise?.nameEn?.contains(query.trim(), true) == true ||
                    rows.any { it.text.contains(query.trim(), true) }
            }
            if (matches.isEmpty()) Text(gymString(R.string.notes_empty), Modifier.padding(vertical = 14.dp))
            matches.forEach { (id, rows) ->
                val exercise = catalog.find { it.id == id }
                MenuCard {
                    val attachment = gymString(R.string.attachment_note)
                    val detail = rows.take(2).joinToString("\n") { note ->
                        note.text.ifBlank { attachment }.lineSequence().first().take(105)
                    }
                    MenuAction(exercise?.displayName() ?: gymString(R.string.exercise), "note",
                        value = gymString(R.string.item_count, rows.size), detail = detail) { exerciseId = id }
                }
            }
        }
    }
    exerciseId?.let { id ->
        ExerciseNotes(db, id, catalog.find { it.id == id }?.displayName().orEmpty(), grouped[id].orEmpty(), LocalOptions.current["noteHelpClosed"] != "true") { exerciseId = null }
    }
}
