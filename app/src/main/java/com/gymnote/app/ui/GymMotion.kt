package com.gymnote.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import kotlin.math.roundToInt

// Compose의 시간 배율을 그대로 사용해 시스템의 애니메이션 끄기 설정을 따른다.
internal object GymMotion {
    const val tab = 225
    const val detail = 300
    const val press = 145
    const val sheet = 325
    const val popup = 250
    const val expand = 275
    const val pulse = 220
    const val sets = 275
    const val graph = 400
    const val keypad = 275
    const val clock = 325

    fun pulseIn(start: Float = .82f): EnterTransition = scaleIn(
        initialScale = start,
        animationSpec = keyframes {
            durationMillis = pulse
            start at 0
            1.04f at 110
            1f at pulse
        },
    )
}

@Composable
internal fun <T> ScreenMotion(
    screen: T, modifier: Modifier = Modifier, direction: (T, T) -> Int,
    content: @Composable (T) -> Unit,
) {
    AnimatedContent(screen, modifier.clipToBounds(), transitionSpec = {
        val sign = direction(initialState, targetState)
        val duration = if (sign == 0) GymMotion.tab else GymMotion.detail
        val enter = fadeIn(tween(duration))
        val exit = fadeOut(tween(duration))
        ContentTransform(
            if (sign == 0) enter else enter + slideInHorizontally(tween(duration)) { (it * .24f * sign).roundToInt() },
            if (sign == 0) exit else exit + slideOutHorizontally(tween(duration)) { (-it * .24f * sign).roundToInt() },
            targetContentZIndex = 1f,
            sizeTransform = null,
        )
    }, label = "Gymnote screen") { target -> content(target) }
}

@Composable
internal fun Modifier.pressScale(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .96f else 1f, tween(GymMotion.press), label = "Press")
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

@Composable
internal fun <T> GraphMotion(data: T, draw: @Composable (T) -> Unit) {
    Crossfade(data, animationSpec = tween(GymMotion.graph), label = "Statistics chart") { draw(it) }
}

@Composable
internal fun Modifier.fadeOnChange(value: Any?, duration: Int): Modifier {
    val animatedAlpha = remember { Animatable(1f) }
    val prior = remember { arrayOf(value) }
    LaunchedEffect(value) {
        if (prior[0] != value) {
            prior[0] = value
            animatedAlpha.snapTo(.72f)
            animatedAlpha.animateTo(1f, tween(duration))
        }
    }
    return graphicsLayer { alpha = animatedAlpha.value }
}

@Composable
internal fun Modifier.motionClick(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    return pressScale(source).clickable(
        interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick,
    )
}
