package com.gymnote.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.GymDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationTest {
    @get:Rule val compose = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext,
        GymDatabase::class.java
    ).build()

    @After fun closeDatabase() = db.close()

    @Test
    fun installedLauncherActivityStarts() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { assertEquals("com.gymnote.app", it.packageName) }
        }
    }

    @Test
    fun languageSelectionUpdatesNavigationAndPersists() {
        compose.setContent { GymRoot(db) }
        compose.onNodeWithTag("tab-4").performClick()
        compose.onNodeWithText("설정").performClick()
        compose.onNodeWithText("일반").performClick()
        compose.onNodeWithText("언어").performClick()
        compose.onNodeWithText("English").performClick()
        compose.waitUntil(5_000) { runBlocking { db.dao().setting("language") } == "en" }
        compose.onNodeWithText("Language").assertIsDisplayed()
        repeat(2) { compose.onNodeWithText("‹ Back").performClick() }
        compose.onNodeWithText("Exercises").assertIsDisplayed()
        compose.onNodeWithTag("tab-0").performClick()
        compose.onNodeWithText("My routines").assertIsDisplayed()
        compose.onNodeWithText("ϟ Free workout").assertIsDisplayed()
    }

    @Test
    fun allTabsAndPersistentTheme() {
        compose.setContent { GymRoot(db) }
        compose.onNodeWithText("GYMNOTE").assertIsDisplayed()
        for (index in 0..4) {
            compose.onNodeWithTag("tab-$index").performClick().assertIsSelected()
        }
        compose.onNodeWithText("설정").performClick()
        compose.onNodeWithText("테마").performClick()
        compose.onNodeWithText("화면 테마").performClick()
        compose.onNodeWithText("라이트").performClick()
        compose.waitUntil(5_000) {
            runBlocking { db.dao().setting("theme") } == "light"
        }
        assertEquals("light", runBlocking { db.dao().setting("theme") })
        compose.onNodeWithText("‹ 뒤로").performClick()
        compose.onNodeWithText("‹ 뒤로").performClick()
        compose.onNodeWithTag("tab-4").assertIsSelected()
    }
}
