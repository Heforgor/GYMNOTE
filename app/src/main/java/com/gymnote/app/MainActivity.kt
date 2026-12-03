package com.gymnote.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.gymnote.app.ui.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { GymRoot() }
    }
}

@Composable
internal fun GymRoot() {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var light by rememberSaveable { mutableStateOf(false) }
    GymTheme(mapOf("theme" to if(light) "light" else "dark")) {
        Surface(modifier=Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding()) {
                Column(Modifier.weight(1f).fillMaxWidth().padding(16.dp)) {
                    Text(tabNames[selected], style=MaterialTheme.typography.titleLarge)
                    if (selected == 4) TextButton(onClick={light=!light}) { Text(if(light) "다크 테마" else "라이트 테마") }
                }
                TabBar(selected) { selected=it }
            }
        }
    }
}
