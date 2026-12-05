package com.gymnote.app

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.Exercise
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.GymRepository
import com.gymnote.app.data.Setting
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FreeWorkoutStartDeviceTest {
    @Test
    fun startRequiresConfirmationAndReturnsToOverview() {
        val device = InstrumentationRegistry.getInstrumentation()
        val automation = device.uiAutomation
        val db = Room.inMemoryDatabaseBuilder(device.targetContext, GymDatabase::class.java).build()
        fun find(node: AccessibilityNodeInfo?, label: String): Rect? {
            if (node == null) return null
            if (node.isVisibleToUser && (node.text?.toString() == label || node.contentDescription?.toString() == label)) {
                return Rect().also(node::getBoundsInScreen)
            }
            return (0 until node.childCount).firstNotNullOfOrNull { find(node.getChild(it), label) }
        }
        fun await(label: String): Rect {
            val deadline = SystemClock.uptimeMillis() + 8_000L
            do {
                find(automation.rootInActiveWindow, label)?.let { return it }
                SystemClock.sleep(100)
            } while (SystemClock.uptimeMillis() < deadline)
            error("Missing on screen: $label")
        }
        fun tap(label: String) {
            val bounds = await(label)
            val result = automation.executeShellCommand("input tap ${bounds.centerX()} ${bounds.centerY()}")
            android.os.ParcelFileDescriptor.AutoCloseInputStream(result).use { it.readBytes() }
        }

        try {
            runBlocking {
                db.dao().save(Setting("notificationPermissionAsked", "true"))
                val exercise = Exercise(nameKo = "시작 흐름 확인 운동", primaryMuscle = "등", custom = true)
                db.dao().save(exercise)
                val repo = GymRepository(db)
                repo.addExercises(repo.createDraft("시작 검증"), listOf(exercise.id))
            }
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity -> activity.setContent { GymRoot(db) } }
                tap("시작 검증   작성 중   이어하기")
                tap("시작")
                await("운동을 시작하시겠습니까?")
                assertNull(runBlocking { db.dao().active()?.startedAt })
                tap("취소")
                await("시작")
                assertEquals("DRAFT", runBlocking { db.dao().active()?.status })
                tap("시작")
                tap("확인")
                await("세트 1 중량 (kg)")
                assertNotNull(runBlocking { db.dao().active()?.startedAt })
                assertEquals("ACTIVE", runBlocking { db.dao().active()?.status })
                tap("뒤로")
                await("운동 완료")
            }
        } finally {
            db.close()
        }
    }
}
