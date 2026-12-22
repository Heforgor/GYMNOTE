package com.gymnote.app.training

import androidx.compose.foundation.Canvas
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.MotionDurationScale
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import com.gymnote.app.ui.GymMotion
import com.gymnote.app.ui.motionClick
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gymnote.app.R
import com.gymnote.app.ui.gymString

internal object WorkoutEntryDesign {
    // 한 줄을 5칸으로 맞추고 화면이 짧으면 버튼 높이만 줄인다.
    const val keypadDefaultHeight = 60
    val keypadGap = 6.dp
    val keypadInset = 4.dp
    val keypadCorner = 9.dp
    val keypadDigit = 28.sp
    val keypadSymbol = 24.sp
    val keypadIcon = 28.dp
    val keypadNumberBackground = Color(0xFF444444)
    val keypadActionBackground = Color(0xFF303030)
    val keypadPressed = Color(0xFF555555)
    // 검정 바탕, 세트 입력칸과 비활성 표시
    val background = Color(0xFF101010)
    val cell = Color(0xFF262626)
    val muted = Color(0xFFA0A0A0)
    val text = Color.White
    val accent get() = WorkoutDesign.accent

    // 헤더, GIF 영역과 제목 글자
    val inset = 23.dp
    val headerHeight = 58.dp
    val mediaHeight = 242.dp
    val mediaGap = 15.dp
    val titleSize = 22.sp
    // 한 시간 이상은 숫자 폭을 줄여 중앙 진행 표시와 간섭하지 않게 한다.
    val clockSize = 28.sp
    val longClockSize = 24.sp
    val clockWidth = 116.dp
    val sectionChevron = 24.dp
    val chevronStroke = 2.25.dp
    val icon = 24.dp
    val touch = 48.dp
    // 좁은 화면에서는 타이머와 진행 막대 사이의 여백을 우선 확보한다.
    val compactHeaderWidth = 360.dp
    val activeSegment = 13.dp
    val inactiveSegment = 6.dp
    val progressWidth = 86.dp
    val progressThickness = 3.dp
    val progressGap = 3.dp

    // 승인 시안의 칸 비율과 간격. 같은 가중치를 제목 행과 입력 행에 적용한다.
    const val indexWeight = 47f
    const val inputWeight = 86f
    const val doneWeight = 50f
    val menuWidth = 30.dp
    val cellGap = 15.dp
    val cellHeight = 40.dp
    val cellCorner = 8.dp
    val doneBorder = 1.6.dp
    val doneIcon = 27.dp
    val doneIconStroke = 3.1.dp
    val cellText = 20.sp
    val columnLabelSize = 15.sp
    val setMenuIcon = 23.dp
    val cellRowGap = 11.dp

    // 좌우 스와이프 인식 거리와 종목 전환 애니메이션
    val exerciseSwipeThreshold = 44.dp
    const val exerciseSwipeDistance = .18f
    const val exerciseSwipeExit = 85
    const val exerciseSwipeEnter = 165
    val detailHeight = 47.dp
    val sectionHeight = 44.dp
    val headingGap = 7.dp
    val detailText = 15.sp

    // 원본 시트 폭에 맞춘 제목, 기능 아이콘과 최근 기록 카드
    val sheetHeader = Color(0xFF1B1B1B)
    val sheetBody = Color(0xFF121212)
    val sheetCorner = 27.dp
    val sheetGap = 12.dp
    val sheetRow = 50.dp
    val sheetRowWithSubtitle = 65.dp
    val sheetIcon = 21.dp
    val sheetIconGap = 19.dp
    val recentColumnWidth = 168.dp
    val recentColumnGap = 22.dp
    val recentDot = 7.dp
    val recentRowHeight = 32.dp
    val actionHeight = 49.dp
    val actionIcon = 20.dp
    val actionText = 15.sp
    val yellow = Color(0xFFF2C331)
    val green = Color(0xFF42C877)
    val loss = Color(0xFFD64040)

    // 세트별 휴식 시간 선택기의 중앙 강조, 행 높이 및 기본 간격
    const val restWheelStep = 10
    val restWheelPadding = 20.dp
    val restWheelIcon = 27.dp
    val restWheelTitle = 21.sp
    val restWheelRow = 46.dp
    val restWheelActiveText = 29.sp
    val restWheelText = 19.sp

    // 접힌 타이머와 확장 타이머의 손잡이, 숫자 및 조작 버튼
    val timerCorner = 18.dp
    val timerHandleWidth = 42.dp
    val timerHandleHeight = 3.4.dp
    val timerPadding = 8.dp
    val timerHeight = 76.dp
    val timerClock = 31.sp
    val timerDot = 25.dp
    val timerButtonWidth = 49.dp
    val timerIcon = 20.dp
    val timerIconStroke = 2.5.dp
    val expandThreshold = 24.dp
    // 확장 원은 원본 화면 폭의 약 70%, 링 두께는 원 지름의 약 7.7%
    const val ringWidthFraction = .70f
    const val ringStrokeFraction = .077f
    val ringClock = 92.sp
    val expandedRingTop = 31.dp
    val expandedButtonsTop = 22.dp
    val expandedButtonWidth = 67.dp
    val expandedDot = 42.dp
    val presetTop = 30.dp
    val presetHeight = 42.dp
    val presetGap = 7.dp
    val timerPresets = listOf(30, 60, 90, 120)
}

@Composable
internal fun EntryHeader(
    timeText: () -> String, index: Int, count: Int, paused: Boolean, back: () -> Unit, menu: () -> Unit
) {
    val d = WorkoutEntryDesign
    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = d.headerHeight)) {
        val visibleCount = count.coerceIn(0, if (this.maxWidth < d.compactHeaderWidth) 5 else 9)
        val progressSpace = if (visibleCount == 0) 0.dp
            else d.activeSegment + (d.inactiveSegment + d.progressGap) * (visibleCount - 1)
        val clockWidth = (maxWidth / 2 - progressSpace / 2 - d.touch - d.progressGap)
            .coerceIn(0.dp, d.clockWidth)
        Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
            val label = gymString(R.string.back).removePrefix("‹ ")
            IconButton(onClick = back, modifier = Modifier.size(d.touch)) {
                Canvas(Modifier.size(d.icon).semantics { contentDescription = label }) {
                    val tip = Offset(size.width * .31f, center.y)
                    val stroke = 2.6.dp.toPx()
                    drawLine(d.text, Offset(size.width * .65f, size.height * .17f), tip, stroke, cap = StrokeCap.Round)
                    drawLine(d.text, tip, Offset(size.width * .65f, size.height * .83f), stroke, cap = StrokeCap.Round)
                }
            }
            val time = timeText()
            val timeSize = if (time.length > 5) d.longClockSize else d.clockSize
            Text(time, color = if (paused) d.muted else d.text, fontWeight = FontWeight.Bold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = timeSize, lineHeight = timeSize * 1.15f), modifier = Modifier.widthIn(max = clockWidth))
        }
        if (count > 0) {
            val first = (index - visibleCount / 2).coerceIn(0, count - visibleCount)
            val label = gymString(R.string.entry_exercise_progress, index + 1, count)
            Row(Modifier.align(Alignment.Center).widthIn(max = d.progressWidth).semantics { contentDescription = label },
                horizontalArrangement = Arrangement.spacedBy(d.progressGap)) {
                repeat(visibleCount) { offset ->
                    val selected = offset + first == index
                    Box(Modifier.width(if (selected) d.activeSegment else d.inactiveSegment).height(d.progressThickness)
                        .clip(CircleShape).background(if (selected) d.accent else d.muted))
                }
            }
        }
        Box(Modifier.align(Alignment.CenterEnd)) { FreeWorkoutMore(open = menu) }
    }
}

@Composable
internal fun EntrySection(
    label: String, expanded: Boolean, toggle: () -> Unit, icon: String, iconLabel: String,
    fontScale: Float = 1f, action: () -> Unit
) {
    val d = WorkoutEntryDesign
    Row(Modifier.fillMaxWidth().heightIn(min = d.sectionHeight), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = d.sectionHeight).clickable(onClick = toggle),
            verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(d.sectionChevron)) {
                val a = if (expanded) Offset(size.width * .28f, size.height * .40f)
                    else Offset(size.width * .40f, size.height * .28f)
                val middle = if (expanded) Offset(center.x, size.height * .62f)
                    else Offset(size.width * .62f, center.y)
                val b = if (expanded) Offset(size.width * .72f, size.height * .40f)
                    else Offset(size.width * .40f, size.height * .72f)
                drawLine(d.muted, a, middle, d.chevronStroke.toPx(), cap = StrokeCap.Round)
                drawLine(d.muted, middle, b, d.chevronStroke.toPx(), cap = StrokeCap.Round)
            }
            Text(label, Modifier.padding(start = d.headingGap), color = d.text, fontWeight = FontWeight.SemiBold,
                fontSize = if (fontScale == 1f) TextUnit.Unspecified else LocalTextStyle.current.fontSize * fontScale)
        }
        IconButton(onClick = action) {
            val description = Modifier.semantics { contentDescription = iconLabel }
            if (icon == "?") EntryMark("help", d.muted, description.size(d.icon))
            else EntryMark("note", d.accent, description.size(d.icon))
        }
    }
}

internal class EntryTimerActions(
    val canPlay: Boolean,
    val canAdjust: Boolean,
    val controlsLocked: Boolean,
    val step: Int,
    val adjust: (Int) -> Unit,
    val playPause: () -> Unit,
    val stop: () -> Unit
)

@Composable
internal fun EntryRestBar(
    display: State<RestTimerDisplay>, timerSetId: String?, expand: () -> Unit, actions: EntryTimerActions,
    trace: RestTimerTrace?, source: String,
    keypad: KeypadViewport, closeKeypad: () -> Unit,
) {
    val running by remember(display) { derivedStateOf { display.value.running } }
    val d = WorkoutEntryDesign
    val onExpand by rememberUpdatedState(expand)
    val onCloseKeypad by rememberUpdatedState(closeKeypad)
    SideEffect { trace?.mark("compact_ui_applied_$source") }
    Column(Modifier.traceRestDraw(trace, "compact", source).fillMaxWidth().heightIn(min = d.timerHeight)
        .clip(RoundedCornerShape(topStart = d.timerCorner, topEnd = d.timerCorner)).background(d.background)
        .pointerInput(keypad) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val onHandle = kotlin.math.abs(down.position.x - size.width / 2f) <= 32.dp.toPx() &&
                    down.position.y <= (d.timerPadding + 14.dp).toPx()
                var drag = 0f
                val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, overSlop ->
                    drag = overSlop
                    change.consume()
                } ?: return@awaitEachGesture
                val movesKeypad = drag > 0f && onHandle && keypad.visibility.targetState
                keypad.dragging = movesKeypad
                var dismissed = false
                try {
                    if (movesKeypad) keypad.dragOffset = drag
                    val released = verticalDrag(start.id) { change ->
                        drag += change.position.y - change.previousPosition.y
                        if (movesKeypad) keypad.dragOffset = drag.coerceAtLeast(0f)
                        change.consume()
                    }
                    if (released && movesKeypad && drag >= 56.dp.toPx()) {
                        dismissed = true
                        onCloseKeypad()
                    } else if (released && !movesKeypad && drag < -d.expandThreshold.toPx()) {
                        onExpand()
                    }
                } finally {
                    keypad.dragging = false
                    if (movesKeypad && !dismissed) keypad.dragOffset = 0f
                }
            }
        }.padding(horizontal = d.inset, vertical = d.timerPadding)) {
        EntryTimerHandle(Modifier.align(Alignment.CenterHorizontally))
        Text(gymString(R.string.rest_time), Modifier.clickable(onClick = expand),
            color = d.accent, style = MaterialTheme.typography.labelMedium)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val clockStyle = MaterialTheme.typography.headlineSmall.copy(
                fontSize = d.timerClock, lineHeight = d.timerClock * 1.2f, fontWeight = FontWeight.Bold)
            CompactRestClock(display, timerSetId, clockStyle, expand, Modifier.weight(1f))
            EntryTimerButtons(actions, running = running, expanded = false)
        }
    }
}

@Composable
private fun CompactRestClock(
    display: State<RestTimerDisplay>, timerSetId: String?, style: TextStyle,
    expand: () -> Unit, modifier: Modifier,
) {
    val remaining = display.value.seconds
    val unit = gymString(R.string.seconds)
    val ink = WorkoutEntryDesign.text
    Row(modifier.clickable(onClick = expand).clearAndSetSemantics {
        contentDescription = "$remaining $unit"
    }, verticalAlignment = Alignment.CenterVertically) {
        key(timerSetId) { RollingRestDigits(remaining, style, ink) }
        Text(unit, Modifier.padding(start = 5.dp), color = ink, style = style)
    }
}

@Composable
private fun EntryTimerHandle(modifier: Modifier = Modifier) {
    val d = WorkoutEntryDesign
    Box(modifier.width(d.timerHandleWidth).height(d.timerHandleHeight)
        .clip(CircleShape).background(d.accent))
}

@Composable
internal fun ExpandedEntryRestTimer(
    visible: Boolean, display: State<RestTimerDisplay>,
    wallDeadline: Long?, monotonicDeadline: Long?, timerSetId: String?,
    selectedPreset: Int?, actions: EntryTimerActions, trace: RestTimerTrace?, source: String,
    prOverlay: @Composable (Modifier) -> Unit, onWindowVisible: (Boolean) -> Unit,
    close: () -> Unit, settings: () -> Unit, preset: (Int?) -> Unit
) {
    val d = WorkoutEntryDesign
    val transition = androidx.compose.runtime.remember { MutableTransitionState(false) }
    transition.targetState = visible
    if (transition.currentState || transition.targetState) Dialog(onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val onVisibility by rememberUpdatedState(onWindowVisible)
        DisposableEffect(Unit) {
            onVisibility(true)
            onDispose { onVisibility(false) }
        }
        AnimatedVisibility(visibleState = transition, modifier = Modifier.fillMaxSize(),
            enter = scaleIn(tween(GymMotion.sheet), initialScale = .95f) + fadeIn(tween(GymMotion.sheet)),
            exit = scaleOut(tween(GymMotion.sheet), targetScale = .95f) + fadeOut(tween(GymMotion.sheet)),
        ) {
        val timer = display.value
        SideEffect { trace?.mark("expanded_ui_applied_$source") }
        Box(Modifier.traceRestDraw(trace, "expanded", source).fillMaxSize().background(d.background)) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = d.timerPadding),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(d.sheetGap).collapseTimerOnSwipe(close),
                    contentAlignment = Alignment.TopCenter) { EntryTimerHandle() }
                Row(Modifier.fillMaxWidth().padding(start = d.inset, end = d.headingGap).collapseTimerOnSwipe(close),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(gymString(R.string.rest_time), Modifier.weight(1f), color = d.text,
                        fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                    EntryTimerControl("settings", gymString(R.string.settings), false, true, false, action = settings)
                    EntryTimerControl("close", gymString(R.string.close), false, true, false, action = close)
                }
                Box(Modifier.padding(top = d.expandedRingTop).fillMaxWidth(d.ringWidthFraction)
                    .aspectRatio(1f).collapseTimerOnSwipe(close),
                    contentAlignment = Alignment.Center) {
                    val progress = rememberRestProgress(
                        timer.remainingMs, timer.budgetMs, wallDeadline, monotonicDeadline, timer.running, timerSetId,
                    )
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = size.width * d.ringStrokeFraction
                        val inset = Offset(stroke / 2, stroke / 2)
                        val ring = Size(size.width - stroke, size.height - stroke)
                        val style = Stroke(stroke, cap = StrokeCap.Round)
                        drawArc(d.cell, 0f, 360f, false, inset, ring, style = style)
                        val fraction = progress()
                        if (fraction > 0f) rotate(-90f) {
                            drawArc(Brush.sweepGradient(listOf(d.yellow, d.accent), center),
                                0f, 360f * fraction, false, inset, ring, style = style)
                        }
                    }
                    key(timerSetId) {
                        RollingRestDigits(timer.seconds, centerDigits = true, style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = d.ringClock, lineHeight = d.ringClock * 1.05f, fontWeight = FontWeight.SemiBold), ink = d.text)
                    }
                }
                Spacer(Modifier.height(d.expandedButtonsTop))
                EntryTimerButtons(actions, running = timer.running, expanded = true)
                Row(Modifier.fillMaxWidth().padding(top = d.presetTop).horizontalScroll(rememberScrollState())
                    .padding(horizontal = d.inset), horizontalArrangement = Arrangement.spacedBy(d.presetGap)) {
                    val choices = listOf<Int?>(null) + d.timerPresets
                    choices.forEach { value ->
                        val active = selectedPreset == (value ?: 0)
                        Box(Modifier.heightIn(min = d.presetHeight).clip(CircleShape)
                            .border(1.dp, if (active) d.accent else d.muted, CircleShape)
                            .selectable(active, enabled = actions.canAdjust && !actions.controlsLocked, role = Role.RadioButton) { preset(value) }
                            .padding(horizontal = d.actionIcon), contentAlignment = Alignment.Center) {
                            Text(if (value == null) gymString(R.string.entry_rest_clear_preset)
                                else "${value / 60}:${(value % 60).toString().padStart(2, '0')}",
                                color = if (actions.canAdjust) d.accent else d.muted, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            prOverlay(Modifier.align(Alignment.TopCenter))
        }
    }
}
}

@Composable
private fun rememberRestProgress(
    remainingMs: Long, budgetMs: Long, wallDeadline: Long?, monotonicDeadline: Long?, running: Boolean,
    timerSetId: String?,
): () -> Float {
    val owner = LocalLifecycleOwner.current
    val target = (remainingMs.toFloat() / budgetMs).coerceIn(0f, 1f)
    // A new set countdown starts from its own progress on the first draw.
    val displayed = remember(timerSetId) { mutableFloatStateOf(target) }
    val correction = remember(timerSetId) { Animatable(0f) }
    val wasRunning = remember(timerSetId) { mutableStateOf(running) }
    val waitingAtZero = !running && wallDeadline != null && remainingMs == 0L
    LaunchedEffect(owner, timerSetId, running, wallDeadline, monotonicDeadline, budgetMs, if (running) null else target) {
        val pausing = wasRunning.value && !running && wallDeadline == null && remainingMs > 0 && target < 1f
        wasRunning.value = running
        if (waitingAtZero) {
            displayed.floatValue = 0f
        } else if (!running || wallDeadline == null) {
            val motion = Animatable(displayed.floatValue)
            motion.animateTo(target, if (pausing) snap() else tween(GymMotion.clock)) { displayed.floatValue = value }
        } else owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            fun remaining(): Long = monotonicDeadline?.minus(SystemClock.elapsedRealtime())
                ?: (wallDeadline - System.currentTimeMillis())
            val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
            val initial = (remaining().toFloat() / budgetMs).coerceIn(0f, 1f)
            correction.snapTo(if (scale > 0f) displayed.floatValue - initial else 0f)
            val settle = launch { correction.animateTo(0f, tween(GymMotion.clock)) }
            try {
                while (true) {
                    val left = remaining()
                    displayed.floatValue = if (left <= 0L) 0f
                        else (left.toFloat() / budgetMs + correction.value).coerceIn(0f, 1f)
                    if (left <= 0L) break
                    if (scale > 0f) withFrameMillis { } else delay(minOf(left, 250L))
                }
            } finally {
                settle.cancel()
            }
        }
    }
    return { displayed.floatValue }
}

@Composable
private fun RollingRestDigits(seconds: Int, style: TextStyle, ink: Color, centerDigits: Boolean = false) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val digitWidth = with(density) {
        (0..9).maxOf { measurer.measure(it.toString(), style).size.width }.toDp()
    }
    val paddingSlots = 3 - seconds.toString().length
    Row(Modifier.offset(x = if (centerDigits) digitWidth * (-paddingSlots / 2f) else 0.dp)
        .clearAndSetSemantics { contentDescription = seconds.toString() }) {
        repeat(3) { place ->
            AnimatedContent(seconds, Modifier.width(digitWidth).clipToBounds(),
                contentAlignment = Alignment.Center, contentKey = { it.toString().padStart(3)[place] },
                transitionSpec = {
                    val sign = if (targetState > initialState) -1 else 1
                    (slideInVertically(tween(GymMotion.clock)) { sign * it } + fadeIn(tween(GymMotion.clock)))
                        .togetherWith(slideOutVertically(tween(GymMotion.clock)) { -sign * it } + fadeOut(tween(GymMotion.clock)))
                        .using(SizeTransform(clip = true))
                }, label = "Rest digit",
            ) { value ->
                Text(value.toString().padStart(3)[place].toString(), color = ink, style = style, maxLines = 1)
            }
        }
    }
}

private fun Modifier.collapseTimerOnSwipe(close: () -> Unit): Modifier = pointerInput(close) {
    var distance = 0f
    detectVerticalDragGestures(
        onDragStart = { distance = 0f },
        onVerticalDrag = { change, amount -> change.consume(); distance += amount },
        onDragEnd = { if (distance > WorkoutEntryDesign.expandThreshold.toPx()) close() }
    )
}

@Composable
private fun EntryTimerButtons(actions: EntryTimerActions, running: Boolean, expanded: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        EntryTimerControl("minus", gymString(R.string.entry_rest_decrease, actions.step), true, actions.canAdjust, expanded, interactive = !actions.controlsLocked) {
            actions.adjust(-actions.step)
        }
        EntryTimerControl("plus", gymString(R.string.entry_rest_increase, actions.step), true, actions.canAdjust, expanded, interactive = !actions.controlsLocked) {
            actions.adjust(actions.step)
        }
        EntryTimerControl(if (running) "pause" else "play",
            gymString(if (running) R.string.entry_rest_pause else R.string.entry_rest_play),
            false, actions.canPlay, expanded, interactive = !actions.controlsLocked, action = actions.playPause)
        EntryTimerControl("stop", gymString(R.string.entry_rest_stop), false, true, expanded,
            interactive = !actions.controlsLocked, action = actions.stop)
    }
}

@Composable
private fun EntryTimerControl(
    icon: String, label: String, circle: Boolean, enabled: Boolean, expanded: Boolean,
    interactive: Boolean = true, action: () -> Unit
) {
    val d = WorkoutEntryDesign
    Box(Modifier.width(if (expanded) d.expandedButtonWidth else d.timerButtonWidth)
        .heightIn(min = if (expanded) d.expandedDot + d.headingGap else d.touch)
        .motionClick(enabled && interactive, action)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        if (circle) Box(Modifier.size(if (expanded) d.expandedDot else d.timerDot)
            .background(if (enabled) d.accent else d.muted, CircleShape))
        EntryMark(icon, if (circle) Color.Black else if (!enabled || icon == "settings" || icon == "close") d.muted else d.text,
            Modifier.size(d.timerIcon))
    }
}

@Composable
internal fun EntryAction(label: String, mark: String, color: Color, enabled: Boolean, click: () -> Unit, modifier: Modifier = Modifier,
    fontSize: TextUnit = WorkoutEntryDesign.actionText,
) {
    val d = WorkoutEntryDesign
    val ink = if (enabled) color else d.muted
    Row(modifier.heightIn(min = d.actionHeight).motionClick(enabled, click),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        EntryMark(mark, ink, Modifier.size(d.actionIcon))
        Text(label, Modifier.padding(start = d.headingGap), color = ink,
            fontWeight = FontWeight.SemiBold, fontSize = fontSize)
    }
}

@Composable
internal fun EntryMark(mark: String, ink: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = WorkoutEntryDesign.timerIconStroke.toPx()
        fun point(x: Float, y: Float) = Offset(size.width * x, size.height * y)
        fun line(x: Float, y: Float, x2: Float, y2: Float) =
            drawLine(ink, point(x, y), point(x2, y2), stroke, cap = StrokeCap.Round)
        when (mark) {
            "warning" -> {
                line(.5f, .12f, .08f, .86f)
                line(.08f, .86f, .92f, .86f)
                line(.92f, .86f, .5f, .12f)
                line(.5f, .40f, .5f, .58f)
                drawCircle(ink, stroke / 2, point(.5f, .72f))
            }
            "plus", "minus" -> {
                line(.26f, .5f, .74f, .5f)
                if (mark == "plus") line(.5f, .26f, .5f, .74f)
            }
            "backspace" -> {
                line(.08f, .5f, .35f, .22f)
                line(.08f, .5f, .35f, .78f)
                line(.35f, .22f, .92f, .22f)
                line(.35f, .78f, .92f, .78f)
                line(.92f, .22f, .92f, .78f)
                line(.52f, .38f, .74f, .62f)
                line(.74f, .38f, .52f, .62f)
            }
            "more" -> for (x in listOf(.2f, .5f, .8f)) drawCircle(ink, size.width * .105f, point(x, .5f))
            "note" -> {
                drawRoundRect(ink, point(.08f, .08f), Size(size.width * .84f, size.height * .84f), CornerRadius(stroke))
                drawPath(Path().apply {
                    moveTo(size.width * .62f, size.height * .94f)
                    lineTo(size.width * .62f, size.height * .67f)
                    lineTo(size.width * .94f, size.height * .67f)
                    close()
                }, WorkoutEntryDesign.background)
            }
            "dumbbell" -> {
                line(.12f, .5f, .88f, .5f)
                for (x in listOf(.24f, .76f)) line(x, .25f, x, .75f)
                for (x in listOf(.36f, .64f)) line(x, .34f, x, .66f)
            }
            "hand" -> {
                drawRoundRect(ink, point(.29f, .43f), Size(size.width * .53f, size.height * .40f), CornerRadius(stroke))
                for (x in listOf(.34f, .48f, .62f, .76f)) line(x, .28f, x, .55f)
                line(.19f, .52f, .34f, .69f)
            }
            "rpe" -> {
                drawCircle(ink, size.width * .42f, style = Stroke(stroke * .7f))
                line(.36f, .71f, .36f, .30f)
                line(.36f, .30f, .63f, .30f)
                line(.63f, .30f, .63f, .50f)
                line(.63f, .50f, .36f, .50f)
                line(.45f, .50f, .66f, .71f)
            }
            "reorder" -> {
                for (height in listOf(.27f, .50f, .73f)) line(.15f, height, .85f, height)
            }
            "link" -> {
                rotate(-45f) {
                    val outline = Stroke(stroke, cap = StrokeCap.Round)
                    for (left in listOf(.08f, .51f)) {
                        drawRoundRect(ink, point(left, .34f), Size(size.width * .41f, size.height * .32f),
                            CornerRadius(size.height * .16f), style = outline)
                    }
                    line(.37f, .50f, .63f, .50f)
                }
            }
            "replace" -> {
                line(.15f, .34f, .85f, .34f); line(.68f, .17f, .85f, .34f); line(.85f, .34f, .68f, .51f)
                line(.85f, .69f, .15f, .69f); line(.15f, .69f, .32f, .52f); line(.15f, .69f, .32f, .86f)
            }
            "weight" -> {
                drawCircle(ink, size.width * .15f, point(.50f, .26f), style = Stroke(stroke * .65f))
                drawPath(Path().apply {
                    moveTo(size.width * .27f, size.height * .38f); lineTo(size.width * .73f, size.height * .38f)
                    lineTo(size.width * .92f, size.height * .86f); lineTo(size.width * .08f, size.height * .86f); close()
                }, ink)
            }
            "up" -> {
                line(.50f, .22f, .50f, .78f)
                line(.50f, .22f, .25f, .49f)
                line(.50f, .22f, .75f, .49f)
            }
            "reset" -> {
                val resetStroke = size.minDimension * .105f
                val tip = point(.172f, .412f)
                drawArc(ink, 195f, 300f, false, topLeft = point(.16f, .16f),
                    size = Size(size.width * .68f, size.height * .68f),
                    style = Stroke(resetStroke, cap = StrokeCap.Round))
                drawLine(ink, point(.172f, .20f), tip, resetStroke, StrokeCap.Round)
                drawLine(ink, tip, point(.385f, .412f), resetStroke, StrokeCap.Round)
            }
            "back", "next" -> {
                val from = if (mark == "back") .65f else .35f
                val to = 1f - from
                line(from, .20f, to, .5f); line(to, .5f, from, .8f)
            }
            "play" -> drawPath(playTriangle(size.width, size.height), ink)
            "pause" -> {
                for (x in listOf(.23f, .58f)) drawRoundRect(ink, point(x, .13f),
                    Size(size.width * .19f, size.height * .74f), CornerRadius(stroke * .4f))
            }
            "pencil" -> drawPath(Path().apply {
                fun vertex(x: Float, y: Float) = lineTo(size.width * x, size.height * y)
                moveTo(size.width * .12f, size.height * .88f)
                vertex(.18f, .63f)
                vertex(.65f, .16f)
                vertex(.84f, .35f)
                vertex(.37f, .82f)
                close()
                moveTo(size.width * .70f, size.height * .11f)
                vertex(.77f, .04f)
                vertex(.96f, .23f)
                vertex(.89f, .30f)
                close()
            }, ink)
            "copy" -> {
                val outline = Stroke(stroke * .75f)
                drawRoundRect(ink, point(.13f, .14f), Size(size.width * .55f, size.height * .59f),
                    CornerRadius(stroke), style = outline)
                drawRoundRect(WorkoutEntryDesign.background, point(.34f, .34f), Size(size.width * .53f, size.height * .54f),
                    CornerRadius(stroke))
                drawRoundRect(ink, point(.34f, .34f), Size(size.width * .53f, size.height * .54f),
                    CornerRadius(stroke), style = outline)
            }
            "trash" -> {
                drawPath(Path().apply {
                    moveTo(size.width * .2f, size.height * .35f)
                    lineTo(size.width * .8f, size.height * .35f)
                    lineTo(size.width * .73f, size.height * .88f)
                    quadraticTo(size.width * .5f, size.height * .93f, size.width * .27f, size.height * .88f)
                    close()
                }, ink)
                line(.17f, .27f, .83f, .27f)
                line(.39f, .17f, .61f, .17f)
            }
            "stop" -> drawRoundRect(ink, point(.11f, .11f), Size(size.width * .78f, size.height * .78f), CornerRadius(stroke))
            "close" -> {
                line(.25f, .25f, .75f, .75f)
                line(.25f, .75f, .75f, .25f)
            }
            "info", "help" -> {
                drawCircle(ink, size.width * .46f)
                val dark = WorkoutEntryDesign.background
                if (mark == "info") {
                    drawCircle(dark, size.width * .063f, point(.5f, .31f))
                    drawLine(dark, point(.5f, .47f), point(.5f, .7f), stroke * .68f, cap = StrokeCap.Round)
                } else {
                    drawArc(dark, 175f, 240f, false, point(.35f, .24f),
                        Size(size.width * .30f, size.height * .30f), style = Stroke(stroke * .6f, cap = StrokeCap.Round))
                    drawLine(dark, point(.57f, .50f), point(.50f, .60f), stroke * .6f, cap = StrokeCap.Round)
                    drawCircle(dark, size.width * .044f, point(.5f, .73f))
                }
            }
            "settings" -> {
                repeat(8) { tooth ->
                    rotate(tooth * 45f) { line(.5f, .15f, .5f, .27f) }
                }
                drawCircle(ink, size.width * .28f, style = Stroke(stroke * 1.6f))
            }
            "timer" -> {
                drawCircle(ink, size.width * .38f, point(.5f, .61f))
                line(.5f, .12f, .5f, .28f)
                line(.39f, .1f, .61f, .1f)
                line(.77f, .28f, .84f, .2f)
                drawLine(WorkoutEntryDesign.background, point(.5f, .45f), point(.5f, .64f),
                    stroke * .65f, cap = StrokeCap.Round)
            }
            "check", "doubleCheck" -> {
                line(.08f, .52f, .37f, .79f)
                line(.37f, .79f, .90f, .26f)
                if (mark == "doubleCheck") {
                    line(.15f, .27f, .37f, .49f)
                    line(.37f, .49f, .74f, .12f)
                }
            }
        }
    }
}
