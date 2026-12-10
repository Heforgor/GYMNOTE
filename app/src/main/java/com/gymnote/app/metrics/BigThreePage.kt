package com.gymnote.app.metrics

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gymnote.app.R
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.data.isCardio
import com.gymnote.app.training.ExercisePicker
import com.gymnote.app.ui.displayName
import com.gymnote.app.ui.gymString
import java.time.LocalDate

private val d = StatsDesign

private enum class BigThreeRange(val label: Int, val months: Long?) {
    Month(R.string.big_three_month, 1), Quarter(R.string.big_three_quarter, 3),
    HalfYear(R.string.big_three_half, 6), Year(R.string.big_three_year, 12),
    All(R.string.stats_all_time, null);
}

@Composable
internal fun BigThreePage(db: GymDatabase, back: () -> Unit, openExercise: (String) -> Unit) {
    val data = rememberDetailData(db, excludeWarmup = true)
    val catalog by remember(db) { db.dao().exercises() }.collectAsStateWithLifecycle(emptyList())
    val ids = remember(data.prefs) { BigThreeSlot.entries.map { data.prefs[it.settingKey] ?: it.defaultId } }
    var range by rememberSaveable { mutableStateOf(BigThreeRange.Quarter) }
    var metric by rememberSaveable { mutableStateOf(BigThreeMetric.Maximum) }
    var configuring by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf<BigThreeSlot?>(null) }
    val write = WriteAction()
    val scroll = rememberScrollState()
    val today = LocalDate.now()
    val totals = remember(data.records, ids, today, metric, data.formula) {
        bigThreeTotals(data.records, ids, today, metric, data.formula)
    }
    val points = remember(totals, range, today, data.unit) {
        totals.historySince(range.months?.let(today::minusMonths), today)
            .map { (date, kg) -> Measurement(date, data.mass(kg)) }
    }
    val names = BigThreeSlot.entries.map { slot ->
        val id = ids[slot.ordinal]
        catalog.firstOrNull { it.id == id }?.displayName()
            ?: if (id != slot.defaultId) id else gymString(when (slot) {
                BigThreeSlot.Bench -> R.string.big_three_bench
                BigThreeSlot.Squat -> R.string.big_three_squat
                BigThreeSlot.Deadlift -> R.string.big_three_deadlift
            })
    }
    val cardNames = BigThreeSlot.entries.map { slot ->
        if (ids[slot.ordinal] != slot.defaultId) names[slot.ordinal]
        else gymString(when (slot) {
            BigThreeSlot.Bench -> R.string.big_three_bench_short
            BigThreeSlot.Squat -> R.string.big_three_squat_short
            BigThreeSlot.Deadlift -> R.string.big_three_deadlift_short
        })
    }
    picking?.let { slot ->
        val used = ids.filterIndexed { index, _ -> index != slot.ordinal }.toSet()
        val eligible: (Exercise) -> Boolean = remember(used) {
            { it.weightMode == "external" && !it.isCardio && it.id !in used }
        }
        ExercisePicker(db, onBack = { picking = null }, single = true, onAdd = {
            val id = it.single()
            write {
                db.dao().save(Setting(slot.settingKey, id))
                picking = null
            }
        }, selectionFilter = eligible)
        return
    }
    Column(Modifier.fillMaxSize().background(d.background)) {
        DetailHeader(gymString(R.string.big_three_title), back) {
            TextButton(onClick = { configuring = true }) { Text(gymString(R.string.big_three_configure), color = d.lime) }
        }
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = d.inset, vertical = d.detailPadding),
            verticalArrangement = Arrangement.spacedBy(d.chartGap)) {
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                BigThreeMetric.entries.forEach { option ->
                    BigThreeChoice(gymString(if (option == BigThreeMetric.Maximum) R.string.record_max_weight else R.string.estimated_1rm),
                        metric == option, Modifier.weight(1f)) { metric = option }
                }
            }
            DetailValue(totals.totalKg?.let(data::mass)?.let(::detailNumber) ?: "—", data.unit, ink = d.lime)
            if (totals.totalKg == null) Text(gymString(R.string.big_three_incomplete), color = d.muted, fontSize = d.axis)
            val valueHeight = with(LocalDensity.current) { (d.body * 2.1f).toDp() }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(d.detailGap)) {
                ids.forEachIndexed { index, id ->
                    DetailCard(Modifier.weight(1f).clickable(role = Role.Button) { openExercise(id) }, inset = false) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = d.detailPadding, vertical = d.detailGap),
                            verticalArrangement = Arrangement.spacedBy(d.detailGap),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(cardNames[index], Modifier.fillMaxWidth(), color = d.muted, fontSize = d.compactAxis,
                                fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val value = totals.bestKg[index]
                            Box(Modifier.fillMaxWidth().height(valueHeight), contentAlignment = Alignment.Center) {
                                if (value == null) Text(gymString(R.string.big_three_no_record), color = d.muted,
                                    fontSize = d.axisTick, textAlign = TextAlign.Center, maxLines = 1)
                                else DetailValue(detailNumber(data.mass(value)), data.unit, size = d.body * 1.85f,
                                    center = true, unitRatio = .47f)
                            }
                        }
                    }
                }
            }
            StatsPlace(db, data)
            DetailHeading(gymString(R.string.big_three_trend))
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                BigThreeRange.entries.forEach { option ->
                    BigThreeChoice(gymString(option.label), range == option, Modifier.weight(1f)) { range = option }
                }
            }
            MeasurementChart(points, d.lime, data.unit, stepped = true, themedTooltip = true)
        }
    }
    if (configuring) {
        DetailChoices(gymString(R.string.big_three_configure), names, -1, close = { configuring = false }) {
            configuring = false
            picking = BigThreeSlot.entries[it]
        }
    }
}

@Composable
private fun BigThreeChoice(label: String, selected: Boolean, modifier: Modifier, choose: () -> Unit) {
    Box(modifier.heightIn(min = d.touch).selectable(selected, role = Role.RadioButton, onClick = choose),
        contentAlignment = Alignment.Center) {
        Text(label, color = if (selected) d.lime else d.muted, fontSize = d.compactAxis,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}
