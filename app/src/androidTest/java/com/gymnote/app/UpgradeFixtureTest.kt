package com.gymnote.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.GymDatabase
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpgradeFixtureTest {
    @Test
    fun inPlaceUpgradePreservesOlderRoomDataAndPrivateFile() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyUpgrade") == "true")
        val installed = InstrumentationRegistry.getInstrumentation().targetContext
        val dao = GymDatabase.open(installed).dao()
        assertEquals("light", dao.setting("theme"))
        assertEquals("업데이트 테스트", dao.workout("upgrade-fixture")?.title)
        assertEquals("kept-on-upgrade", File(installed.filesDir, "upgrade-fixture").readText())
    }
}
