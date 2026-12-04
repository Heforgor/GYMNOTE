package com.gymnote.app.training

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymnote.app.R
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.GymDesign
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable internal fun TitleBar(title: String, back: (() -> Unit)? = null, end: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = GymDesign.titleHeight), verticalAlignment = Alignment.CenterVertically) {
        if (back != null) TextButton(onClick = back) { Text(gymString(R.string.back)) }
        Text(title, Modifier.weight(1f).padding(horizontal = GymDesign.titleInset), fontWeight = FontWeight.Bold,
            fontSize = GymDesign.titleSize)
        end()
    }
}

@Composable internal fun Solid(label: String, click: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick = click, modifier = modifier.heightIn(min = GymDesign.primaryButtonHeight), enabled = enabled,
        shape = RoundedCornerShape(GymDesign.primaryButtonCorner), contentPadding = PaddingValues(
            horizontal = GymDesign.primaryButtonHorizontalPadding, vertical = GymDesign.primaryButtonVerticalPadding
        )) { Text(label, fontWeight = FontWeight.SemiBold) }
}

@Composable internal fun PickLine(label: String, onClick: () -> Unit, sub: String = "") {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)
        .padding(horizontal = GymDesign.rowInset, vertical = GymDesign.rowVerticalPadding)) {
        Text(label, fontWeight = FontWeight.Medium)
        if (sub.isNotBlank()) Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun Options(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(title, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable internal fun Confirm(title: String, message: String, close: () -> Unit, submit: () -> Unit, action: String? = null) {
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = { Text(message) },
        confirmButton = { TextButton(onClick = submit) { Text(action ?: gymString(R.string.confirm)) } },
        dismissButton = { TextButton(onClick = close) { Text(gymString(R.string.cancel)) } })
}

@Composable internal fun EditText(title: String, initial: String, close: () -> Unit, allowBlank: Boolean = false, save: (String) -> Unit) {
    var value by remember(title, initial) { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = close, title = { Text(title) },
        text = { OutlinedTextField(value, { value = it }, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { save(value.trim()) }, enabled = allowBlank || value.isNotBlank()) { Text(gymString(R.string.save)) } },
        dismissButton = { TextButton(onClick = close) { Text(gymString(R.string.cancel)) } })
}

@Composable internal fun rememberWrite(): (suspend () -> Unit) -> Unit {
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    error?.let {
        AlertDialog(onDismissRequest = { error = null }, title = { Text(gymString(R.string.unable_to_save)) },
            text = { Text(it) }, confirmButton = { TextButton(onClick = { error = null }) { Text(gymString(R.string.confirm)) } })
    }
    return remember(scope) { { block -> scope.launch {
        try { block() } catch (cancel: CancellationException) { throw cancel }
        catch (e: Exception) { error = e.localizedMessage ?: "다시 시도해 주세요." }
    }; Unit } }
}

internal fun elapsed(ms: Long): String {
    val sec = kotlin.math.abs(ms) / 1000
    return if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60)
    else "%02d:%02d".format(sec / 60, sec % 60)
}
