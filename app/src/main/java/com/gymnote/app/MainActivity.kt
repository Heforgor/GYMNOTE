package com.gymnote.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.ui.*
import com.gymnote.app.training.CatalogScreen
import com.gymnote.app.training.TrainingScreen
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
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var route by rememberSaveable { mutableStateOf("") }
    var trainingFocused by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }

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
                        else -> {
                            if (selected == 0) TrainingScreen(db) { trainingFocused = it }
                            else PageTitle(tabNames[selected])
                            if (selected == 4) {
                                TextButton(onClick = { route = "catalog" }, modifier = Modifier.padding(horizontal = 8.dp)) {
                                    Text("운동 목록")
                                }
                                TextButton(onClick = { route = "settings" }, modifier = Modifier.padding(horizontal = 8.dp)) {
                                    Text("설정")
                                }
                            }
                        }
                    }
                }
                if (route.isEmpty() && !trainingFocused) TabBar(selected) { selected = it }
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
