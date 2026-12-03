package com.gymnote.app

import android.os.Bundle
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.data.deviceBootCount
import com.gymnote.app.data.restRemaining
import com.gymnote.app.ui.*
import com.gymnote.app.training.CatalogScreen
import com.gymnote.app.training.TrainingScreen
import com.gymnote.app.training.SessionNotifications
import com.gymnote.app.training.SessionMiniBar
import com.gymnote.app.history.HistoryScreen
import com.gymnote.app.history.TrashScreen
import com.gymnote.app.metrics.BodyScreen
import com.gymnote.app.metrics.StatsScreen
import com.gymnote.app.metrics.GoalsScreen
import com.gymnote.app.metrics.CalculatorScreen
import com.gymnote.app.metrics.PlacesScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val db = GymDatabase.open(applicationContext)
        setContent {
            GymRoot(db) { light ->
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = light
                    isAppearanceLightNavigationBars = light
                }
            }
        }
    }
}

@Composable
internal fun GymRoot(db: GymDatabase, updateSystemBars: (Boolean) -> Unit = {}) {
    val settings by remember(db) { db.dao().settings() }.collectAsStateWithLifecycle(emptyList())
    val options = remember(settings) { settings.associate { it.key to it.value } }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val workouts by remember(db) { db.dao().workouts() }.collectAsStateWithLifecycle(emptyList())
    val active = workouts.firstOrNull { it.activeSlot == 1 }
    var permissionRevision by remember { mutableIntStateOf(0) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permissionRevision++ }
    var resumeSignal by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var route by rememberSaveable { mutableStateOf("") }
    var trainingFocused by rememberSaveable { mutableStateOf(false) }
    var historyFocused by rememberSaveable { mutableStateOf(false) }
    var bodyFocused by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }

    LaunchedEffect(active?.id, active?.status, options["notificationPermissionAsked"]) {
        if (active?.status == "ACTIVE" && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            options["notificationPermissionAsked"] != "true"
        ) {
            db.dao().save(Setting("notificationPermissionAsked", "true"))
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(active, options["sessionNotice"], permissionRevision) {
        SessionNotifications.sync(context, active, options["sessionNotice"] != "false")
    }
    LaunchedEffect(SessionNotifications.token(active), permissionRevision) {
        val token = SessionNotifications.token(active)
        val remaining = active?.restRemaining(System.currentTimeMillis(), SystemClock.elapsedRealtime(), deviceBootCount(context))
        if (token != null && remaining != null && remaining > 0) {
            delay(remaining)
            SessionNotifications.ring(context, db, token)
        }
    }
    BackHandler(route.isNotEmpty()) { route = if (route == "theme") "settings" else "" }
    GymTheme(options) {
        val light = MaterialTheme.colorScheme.background.red > .5f
        SideEffect { updateSystemBars(light) }
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding()) {
                Column(Modifier.weight(1f).fillMaxWidth()) {
                    when (route) {
                        "theme" -> ThemeOptions(options["theme"] ?: "dark", { value ->
                            scope.launch {
                                try {
                                    db.dao().save(Setting("theme", value))
                                } catch (cancel: CancellationException) {
                                    throw cancel
                                } catch (_: Exception) {
                                    error = true
                                }
                            }
                        }) { route = "settings" }
                        "settings" -> {
                            PageTitle("설정") { route = "" }
                            TextButton(onClick = { route = "theme" }, modifier = Modifier.padding(horizontal = 8.dp)) {
                                Text("테마")
                            }
                        }
                        "catalog" -> CatalogScreen(db) { route = "" }
                        "trash" -> TrashScreen(db) { route = "" }
                        "goals" -> {
                            PageTitle("목표") { route = "" }
                            GoalsScreen(db)
                        }
                        "places" -> {
                            PageTitle("헬스장·기구") { route = "" }
                            PlacesScreen(db)
                        }
                        "calculators" -> {
                            PageTitle("계산기") { route = "" }
                            listOf("1RM", "원판", "칼로리", "매크로").forEach { kind ->
                                TextButton(onClick = { route = "calc/$kind" }, modifier = Modifier.padding(horizontal = 8.dp)) {
                                    Text(kind)
                                }
                            }
                        }
                        else -> {
                            if (route.startsWith("calc/")) {
                                val kind = route.substringAfter('/')
                                PageTitle("$kind 계산기") { route = "calculators" }
                                CalculatorScreen(db, kind)
                            } else {
                            when (selected) {
                                0 -> TrainingScreen(db, resumeSignal) { trainingFocused = it }
                                1 -> HistoryScreen(db, onResumeWorkout = {
                                    selected = 0
                                    resumeSignal++
                                }) { historyFocused = it }
                                2 -> StatsScreen(db)
                                3 -> BodyScreen(db) { bodyFocused = it }
                                else -> PageTitle(tabNames[selected])
                            }
                            if (selected == 4) {
                                TextButton(onClick = { route = "catalog" }, modifier = Modifier.padding(horizontal = 8.dp)) {
                                    Text("운동 목록")
                                }
                                TextButton(onClick = { route = "trash" }, modifier = Modifier.padding(horizontal = 8.dp)) {
                                    Text("휴지통")
                                }
                                TextButton(onClick = { route = "goals" }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("목표") }
                                TextButton(onClick = { route = "places" }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("헬스장·기구") }
                                TextButton(onClick = { route = "calculators" }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("계산기") }
                                TextButton(onClick = { route = "settings" }, modifier = Modifier.padding(horizontal = 8.dp)) {
                                    Text("설정")
                                }
                            }
                            }
                        }
                    }
                }
                if (route.isEmpty() && !trainingFocused && !historyFocused && !bodyFocused) {
                    if (selected != 0 && active != null) SessionMiniBar(db, active) {
                        selected = 0
                        resumeSignal++
                    }
                    TabBar(selected) { selected = it }
                }
            }
        }
        if (error) AlertDialog(
            onDismissRequest = { error = false },
            title = { Text("테마를 저장할 수 없습니다") },
            confirmButton = { TextButton(onClick = { error = false }) { Text("확인") } }
        )
    }
}

@Composable
internal fun PageTitle(title: String, onBack: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) TextButton(onClick = onBack) { Text("‹ 뒤로") }
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun ThemeOptions(selected: String, choose: (String) -> Unit, back: () -> Unit) {
    PageTitle("테마", back)
    Column(Modifier.selectableGroup()) {
        listOf("dark" to "다크", "light" to "라이트", "system" to "시스템").forEach { (value, label) ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                    selected = value == selected, role = Role.RadioButton, onClick = { choose(value) }
                ).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(label)
                RadioButton(selected = value == selected, onClick = null)
            }
        }
    }
}
