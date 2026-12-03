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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import com.gymnote.app.preferences.*
import com.gymnote.app.transfer.BackupSchedule
import com.gymnote.app.transfer.TransferScreen
import com.gymnote.app.transfer.UpdateScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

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

    LaunchedEffect(db) { BackupSchedule.observe(context.applicationContext, db) }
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
    LaunchedEffect(SessionNotifications.token(active), permissionRevision, options["count3"], options["count10"]) {
        val token = SessionNotifications.token(active)
        val remaining = active?.restRemaining(System.currentTimeMillis(), SystemClock.elapsedRealtime(), deviceBootCount(context))
        if (token != null && remaining != null && remaining > 0) {
            val countdown = buildList {
                if (options["count10"] == "true") add(10)
                if (options["count3"] != "false") addAll(listOf(3, 2, 1))
            }
            countdown.filter { remaining > it * 1000L }.forEach { seconds ->
                launch {
                    delay(remaining - seconds * 1000)
                    if (SessionNotifications.token(db.dao().active()) == token) {
                        try {
                            RestAudio.play(context, options["countVoice"] ?: "spoken",
                                options["voiceVolume"]?.toFloatOrNull()?.coerceIn(0f, 1f) ?: .7f,
                                options["duckAudio"] != "false", seconds)
                        } catch (cancel: CancellationException) { throw cancel }
                        catch (_: RuntimeException) { return@launch }
                    }
                }
            }
            delay(remaining)
            SessionNotifications.ring(context, db, token, inApp = true)
        }
    }
    BackHandler(route.isNotEmpty()) { route = "" }
    GymTheme(options) {
        val light = MaterialTheme.colorScheme.background.red > .5f
        SideEffect { updateSystemBars(light) }
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding()) {
                Column(Modifier.weight(1f).fillMaxWidth()) {
                    when (route) {
                        "settings", "info" -> PreferencesScreen(db, { route = "" }, if (route == "info") "앱 정보" else "")
                        "profile" -> ProfileScreen(db) { route = "" }
                        "notes" -> AllNotesScreen(db) { route = "" }
                        "catalog" -> CatalogScreen(db) { route = "" }
                        "trash" -> TrashScreen(db) { route = "" }
                        "transfer" -> {
                            PageTitle("백업·복원") { route = "" }
                            TransferScreen(db)
                        }
                        "update" -> {
                            PageTitle("업데이트") { route = "" }
                            UpdateScreen(db)
                        }
                        "goals" -> {
                            PageTitle("목표") { route = "" }
                            GoalsScreen(db)
                        }
                        "places" -> {
                            PageTitle("헬스장·기구") { route = "" }
                            PlacesScreen(db)
                        }
                        else -> {
                            if (route.startsWith("calc/")) {
                                val kind = route.substringAfter('/')
                                PageTitle("$kind 계산기") { route = "" }
                                CalculatorScreen(db, kind)
                            } else when (selected) {
                                0 -> TrainingScreen(db, resumeSignal) { trainingFocused = it }
                                1 -> HistoryScreen(db, onResumeWorkout = {
                                    selected = 0
                                    resumeSignal++
                                }) { historyFocused = it }
                                2 -> StatsScreen(db)
                                3 -> BodyScreen(db) { bodyFocused = it }
                                else -> MenuScreen { route = it }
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
