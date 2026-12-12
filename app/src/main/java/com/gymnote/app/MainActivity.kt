package com.gymnote.app

import android.os.Bundle
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.content.Intent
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.lifecycleScope
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.data.ExerciseDataset
import com.gymnote.app.ui.*
import com.gymnote.app.training.CatalogScreen
import com.gymnote.app.training.TrainingScreen
import com.gymnote.app.training.SessionNotifications
import com.gymnote.app.training.WorkoutSessionService
import com.gymnote.app.training.SessionMiniBar
import com.gymnote.app.history.HistoryScreen
import com.gymnote.app.history.TrashScreen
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
import com.gymnote.app.transfer.CsvMatchScreen
import com.gymnote.app.transfer.UpdateScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val openWorkout = MutableStateFlow(false)
    private var exactRestAlarmAllowed = false

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == SessionNotifications.OPEN_WORKOUT) openWorkout.value = true
    }

    override fun onResume() {
        super.onResume()
        val allowed = SessionNotifications.canScheduleExactRestAlarm(this)
        if (Build.VERSION.SDK_INT >= 31 && allowed && !exactRestAlarmAllowed) {
            lifecycleScope.launch {
                SessionNotifications.refreshExactRestAlarm(applicationContext, GymDatabase.open(applicationContext))
            }
        }
        exactRestAlarmAllowed = allowed
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        volumeControlStream = android.media.AudioManager.STREAM_MUSIC
        if (savedInstanceState == null && intent.action == SessionNotifications.OPEN_WORKOUT) openWorkout.value = true
        val db = GymDatabase.open(applicationContext)
        setContent {
            val requested by openWorkout.collectAsStateWithLifecycle()
            GymRoot(db, requested, { openWorkout.value = false }) { light ->
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = light
                    isAppearanceLightNavigationBars = light
                }
            }
        }
    }
}

@Composable
internal fun GymRoot(
    db: GymDatabase, openWorkout: Boolean = false, onWorkoutOpened: () -> Unit = {},
    updateSystemBars: (Boolean) -> Unit = {},
) {
    val settings by remember(db) { db.dao().settings() }.collectAsStateWithLifecycle(emptyList())
    val options = remember(settings) { settings.associate { it.key to it.value } }
    val context = LocalContext.current
    val active by remember(db) { db.dao().activeWorkout() }.collectAsStateWithLifecycle(null)
    var permissionRevision by remember { mutableIntStateOf(0) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permissionRevision++ }
    var resumeSignal by rememberSaveable { mutableIntStateOf(0) }
    var resumeIntoSets by rememberSaveable { mutableStateOf(false) }
    var checkedWorkoutOnLaunch by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var route by rememberSaveable { mutableStateOf("") }
    var weightEntryDate by rememberSaveable { mutableStateOf<String?>(null) }
    var trainingFocused by rememberSaveable { mutableStateOf(false) }
    var historyFocused by rememberSaveable { mutableStateOf(false) }
    val openWeightEntry: (String) -> Unit = { date ->
        trainingFocused = false
        historyFocused = false
        selected = 1
        route = ""
        weightEntryDate = date
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val notices = remember { SnackbarHostState() }

    LaunchedEffect(db) {
        if (!checkedWorkoutOnLaunch) {
            val saved = db.dao().active()
            checkedWorkoutOnLaunch = true
            if (selected == 0 && route.isEmpty() && !trainingFocused &&
                saved != null && saved.routineId == null && saved.status in listOf("ACTIVE", "PAUSED")
            ) resumeSignal++
        }
        ExerciseDataset.refreshOnLaunch(context, db)
    }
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
    LaunchedEffect(db, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            db.dao().activeWorkout().distinctUntilChangedBy { it?.id to it?.status }.collect { row ->
                if (row?.status == "ACTIVE" || row?.status == "PAUSED") WorkoutSessionService.start(context)
            }
        }
    }
    LaunchedEffect(openWorkout, active?.id) {
        if (openWorkout && active?.status in listOf("ACTIVE", "PAUSED")) {
            route = ""
            selected = 0
            historyFocused = false
            resumeIntoSets = true
            resumeSignal++
            onWorkoutOpened()
        }
    }
    BackHandler(route.isNotEmpty()) { route = "" }
    GymTheme(options) {
        val light = MaterialTheme.colorScheme.background.red > .5f
        SideEffect { updateSystemBars(light) }
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding()) {
                ScreenMotion(selected to route, Modifier.weight(1f).fillMaxWidth(),
                    direction = { old, new -> when {
                        old.first != new.first -> 0
                        new.second.isEmpty() -> -1
                        else -> 1
                    } },
                ) { (tab, screenRoute) ->
                    when (screenRoute) {
                        "settings", "info" -> PreferencesScreen(db, { route = "" }, if (screenRoute == "info") "앱 정보" else "")
                        "profile" -> ProfileScreen(db) { route = "" }
                        "notes" -> AllNotesScreen(db) { route = "" }
                        "catalog" -> CatalogScreen(db) { route = "" }
                        "trash" -> TrashScreen(db) { route = "" }
                        "transfer" -> MenuDetailPage(gymString(R.string.backup_restore), { route = "" }) {
                            TransferScreen(db)
                        }
                        "csv-matches" -> MenuDetailPage("CSV 운동 매칭 관리", { route = "" }) {
                            CsvMatchScreen(db)
                        }
                        "update" -> MenuDetailPage(gymString(R.string.updates), { route = "" }) {
                            UpdateScreen(db)
                        }
                        "goals" -> MenuDetailPage(gymString(R.string.goals), { route = "" }) {
                            GoalsScreen(db)
                        }
                        "places" -> MenuDetailPage(gymString(R.string.gyms), { route = "" }) {
                            PlacesScreen(db)
                        }
                        else -> {
                            if (screenRoute in setOf("calc/1RM", "calc/칼로리", "calc/매크로")) {
                                val kind = screenRoute.substringAfter('/')
                                val name = when (kind) {
                                    "칼로리" -> gymString(R.string.calories)
                                    "매크로" -> gymString(R.string.macros)
                                    else -> kind
                                }
                                MenuDetailPage(gymString(R.string.menu_calculator_title, name), { route = "" }) {
                                    CalculatorScreen(db, kind)
                                }
                            } else when (tab) {
                                0 -> TrainingScreen(db, resumeSignal, onResumeHandled = {
                                    resumeSignal = 0
                                    resumeIntoSets = false
                                }, onEnterWeight = openWeightEntry, resumeIntoSets = resumeIntoSets) {
                                    if (selected == 0 && route.isEmpty()) trainingFocused = it
                                }
                                1 -> HistoryScreen(db, onResumeWorkout = {
                                    selected = 0
                                    resumeSignal++
                                }, onEnterWeight = openWeightEntry, newBodyDate = weightEntryDate,
                                    onBodyDateHandled = { weightEntryDate = null }) {
                                    if (selected == 1 && route.isEmpty()) historyFocused = it
                                }
                                2 -> StatsScreen(db, onEnterWeight = openWeightEntry)
                                else -> MenuScreen { route = it }
                            }
                        }
                    }
                }
                if (route.isEmpty() && !trainingFocused && !historyFocused) {
                    SnackbarHost(notices)
                    active?.let { workout ->
                        SessionMiniBar(db, workout) { selected = 0; resumeSignal++ }
                    }
                    TabBar(selected.coerceIn(0, 3)) {
                        if (selected != it) { trainingFocused = false; historyFocused = false; selected = it }
                    }
                } else {
                    SnackbarHost(notices)
                }
            }
        }

    }
}

@Composable
private fun MenuDetailPage(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        MenuHeader(title, onBack)
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
    }
}
