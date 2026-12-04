package com.gymnote.app

import androidx.compose.ui.test.junit4.ComposeTestRule
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain

internal fun composeRoomRule(compose: ComposeTestRule, close: () -> Unit): RuleChain {
    val room = object : ExternalResource() {
        override fun after() = close()
    }
    // The activity and its Room collectors must be disposed before closing the test database.
    return RuleChain.outerRule(room).around(compose)
}
