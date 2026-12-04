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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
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
import com.gymnote.app.metrics.GoalMonitor
import com.gymnote.app.ui.DeviceNotice
import com.gymnote.app.metrics.displayName
import com.gymnote.app.metrics.observeBodyReminder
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
    val active by remember(db) { db.dao().activeWorkout() }.collectAsStateWithLifecycle(null)
    var permissionRevision by remember { mutableIntStateOf(0) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permissionRevision++ }
    var resumeSignal by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var route by rememberSaveable { mutableStateOf("") }
    var trainingFocused by rememberSaveable { mutableStateOf(false) }
    var historyFocused by rememberSaveable { mutableStateOf(false) }
    var bodyFocused by rememberSaveable { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val notices = remember { SnackbarHostState() }

    LaunchedEffect(db) { BackupSchedule.observe(context.applicationContext, db) }
    LaunchedEffect(db) { observeBodyReminder(context.applicationContext, db) }
    LaunchedEffect(db, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            GoalMonitor(db).observe { goals ->
                if (db.dao().setting("goalNotice") != "false") {
                    val resources = gymResources(context, db.dao().setting("language"))
                    val message = if (goals.size == 1) {
                        val goal = goals.single()
                        val label = if (goal.metric == "사용자 지정") goal.displayName()
                            else optionLabelResource(goal.metric)?.let(resources::getString) ?: goal.metric
                        resources.getString(R.string.notice_one_goal, label)
                    } else resources.getString(R.string.notice_goals_count, goals.size)
                    DeviceNotice.GOAL.post(context, resources, message)
                    notices.showSnackbar(message, withDismissAction = true, duration = SnackbarDuration.Short)
                }
            }
        }
    }
    LaunchedEffect(active?.id, active?.status, options["notificationPermissionAsked"]) {
        if (active?.status == "ACTIVE" && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            options["notificationPermissionAsked"] != "true"
        ) {
            db.dao().save(Setting("notificationPermissionAsked", "true"))
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(active, options["sessionNotice"], options["language"], permissionRevision) {
        SessionNotifications.sync(context, active, options["sessionNotice"] != "false", options["language"])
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
                            PageTitle(gymString(R.string.backup_restore)) { route = "" }
                            TransferScreen(db)
                        }
                        "update" -> {
                            PageTitle(gymString(R.string.updates)) { route = "" }
                            UpdateScreen(db)
                        }
                        "goals" -> {
                            PageTitle(gymString(R.string.goals)) { route = "" }
                            GoalsScreen(db)
                        }
                        "places" -> {
                            PageTitle(gymString(R.string.gyms)) { route = "" }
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
                    if (selected != 0) active?.let { workout ->
                        SessionMiniBar(db, workout) { selected = 0; resumeSignal++ }
                    }
                    SnackbarHost(notices)
                    TabBar(selected) { selected = it }
                } else {
                    SnackbarHost(notices)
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
        if (onBack != null) TextButton(onClick = onBack) { Text(gymString(R.string.back)) }
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}
