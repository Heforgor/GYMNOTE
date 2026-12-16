package com.gymnote.app.training

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gymnote.app.R
import com.gymnote.app.ui.MenuIcon
import com.gymnote.app.ui.gymString
import kotlin.math.abs

internal data class PersonalRecordNotice(val exercise: String, val kind: String, val value: String, val increase: String?)

internal fun LiveRecord.notice(name: String, resources: android.content.res.Resources): PersonalRecordNotice {
    val byWeight = kind == "weight"
    val metric = resources.getString(if (byWeight) R.string.record_max_weight else R.string.pr_reps_same_weight)
    fun format(amount: Double) = if (byWeight)
        "${displayWeight((amount * 1_000_000).toLong(), unit)} $unit"
    else resources.getString(R.string.completed_rep_count, amount.toInt())
    return PersonalRecordNotice(name, metric, format(value), format(increase))
}

@Composable
internal fun PersonalRecordCard(notice: PersonalRecordNotice, progress: State<Float>, revision: Int, dismiss: () -> Unit) {
    val gold = Color(0xFFE8C567)
    val shape = RoundedCornerShape(16.dp)
    val onDismiss by rememberUpdatedState(dismiss)
    Column(Modifier.widthIn(max = 480.dp).fillMaxWidth()
        .clip(shape).background(Color(0xFF191B1A)).border(1.dp, gold, shape)
        .pointerInput(revision) {
            var distance = 0f
            detectHorizontalDragGestures(onDragStart = { distance = 0f }) { change, delta ->
                change.consume()
                distance += delta
                if (abs(distance) >= 32.dp.toPx()) onDismiss()
            }
        }) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            MenuIcon("trophy", gold, Modifier.size(36.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(gymString(R.string.pr_banner_title), color = gold, style = MaterialTheme.typography.titleMedium)
                Text("${notice.exercise} · ${notice.kind}", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(notice.value, color = Color.White, style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold)
                    notice.increase?.let { Text("+$it", color = gold, style = MaterialTheme.typography.titleSmall) }
                }
            }
        }
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(3.dp)) {
            drawRect(gold, size = size.copy(width = size.width * progress.value))
        }
    }
}
