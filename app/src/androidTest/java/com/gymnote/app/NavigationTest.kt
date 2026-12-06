package com.gymnote.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.GymDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationTest {
    private val compose = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext,
        GymDatabase::class.java
    ).build()

    @get:Rule val rules = composeRoomRule(compose, db::close)

    @Test
    fun installedLauncherActivityStarts() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { assertEquals("com.heforgor.gymnote", it.packageName) }
        }
    }

    @Test
    fun appInfoShowsInstalledVersionAndOpensGitHubReleases() {
        var opened: String? = null
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides object : UriHandler {
                override fun openUri(uri: String) { opened = uri }
            }) { GymRoot(db) }
        }
        compose.onNodeWithTag("tab-3").performClick()
        compose.onNodeWithContentDescription("설정").performClick()
        compose.onNodeWithText("앱 정보").performScrollTo().performClick()
        awaitDisplayed(version)
        compose.onNodeWithText("GitHub 릴리스 열기").performClick()
        assertEquals("https://github.com/Heforgor/GYMNOTE/releases", opened)
    }

    @Test
    fun languageSelectionUpdatesNavigationAndPersists() {
        compose.setContent { GymRoot(db) }
        compose.onNodeWithTag("tab-3").performClick()
        compose.onNodeWithContentDescription("설정").performClick()
        compose.onNode(hasText("일반") and hasClickAction()).performClick()
        compose.onNodeWithText("언어").performClick()
        compose.onNodeWithText("English").performClick()
        compose.waitUntil(5_000) { runBlocking { db.dao().setting("language") } == "en" }
        awaitDisplayed("Language")
        repeat(2) { compose.onNodeWithContentDescription("Back").performClick() }
        awaitDisplayed("Exercises")
        compose.onNodeWithTag("tab-0").performClick()
        awaitDisplayed("My routines")
        awaitDisplayed("Free workout")
        compose.onNodeWithTag("tab-1").performClick()
        compose.onNode(hasText("Body") and hasClickAction()).performClick().assertIsSelected()
        compose.onNodeWithContentDescription("Graph").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("No measurements to display.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("tab-3").performClick()
        compose.onNodeWithText("Exercises").performClick()
        compose.onNode(hasText("Custom") and hasClickAction()).performScrollTo().assertIsDisplayed()
    }

    private fun awaitDisplayed(label: String) {
        val node = compose.onNodeWithText(label)
        compose.waitUntil(conditionDescription = "Visible label: $label", timeoutMillis = 8_000) { node.isDisplayed() }
        node.assertIsDisplayed()
    }

    @Test
    fun allTabsAndPersistentTheme() {
        compose.setContent { GymRoot(db) }
        compose.onNodeWithTag("tab-0").assertIsDisplayed().assertIsSelected()
        for (index in 0..3) {
            compose.onNodeWithTag("tab-$index").performClick().assertIsSelected()
        }
        compose.onNodeWithContentDescription("설정").performClick()
        compose.onNodeWithText("테마").performClick()
        compose.onNodeWithText("화면 테마").performClick()
        compose.onNodeWithText("라이트").performClick()
        compose.waitUntil(5_000) {
            runBlocking { db.dao().setting("theme") } == "light"
        }
        assertEquals("light", runBlocking { db.dao().setting("theme") })
        compose.onNodeWithContentDescription("뒤로").performClick()
        compose.onNodeWithContentDescription("뒤로").performClick()
        compose.onNodeWithTag("tab-3").assertIsSelected()
    }
}
