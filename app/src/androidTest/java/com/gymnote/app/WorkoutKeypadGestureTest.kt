package com.gymnote.app

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gymnote.app.training.WorkoutKeypad
import com.gymnote.app.ui.GymTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class WorkoutKeypadGestureTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun aTapStepsOnceAndHoldingRepeats() {
        val current = AtomicInteger()
        compose.setContent {
            GymTheme(emptyMap()) {
                WorkoutKeypad(weight = true, options = mapOf("haptics" to "false"),
                    increment = { current.addAndGet(it.toInt()) })
            }
        }
        val increase = compose.onNodeWithContentDescription("1 늘리기")
        increase.performClick()
        assertEquals(1, current.get())
        increase.performTouchInput { down(center) }
        try {
            compose.waitUntil(2500) { current.get() >= 3 }
        } finally {
            increase.performTouchInput { up() }
        }
    }

    @Test
    fun englishKeypadExposesActionsToAccessibility() {
        val current = AtomicInteger()
        compose.setContent {
            GymTheme(mapOf("language" to "en")) {
                WorkoutKeypad(weight = true, options = mapOf("haptics" to "false"),
                    increment = { current.addAndGet(it.toInt()) },
                    move = { current.addAndGet(it * 10) })
            }
        }

        compose.onNodeWithContentDescription("Increase by 1").performClick()
        compose.onNodeWithContentDescription("Next field").performClick()
        assertEquals(11, current.get())
    }
}
