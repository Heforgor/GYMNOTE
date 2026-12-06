package com.gymnote.app

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gymnote.app.data.ExerciseMediaError
import com.gymnote.app.data.ExerciseMediaImport
import com.gymnote.app.data.ExerciseMediaStore
import com.gymnote.app.data.InvalidExerciseMedia
import com.gymnote.app.training.ExerciseVisualPreview
import com.gymnote.app.ui.GymTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class ExerciseVisualFlowTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val root by lazy { Files.createTempDirectory(context.cacheDir.toPath(), "demo-media-test").toFile() }
    private val jpg by lazy { fixture("test-still.jpg") }
    private val gif by lazy { fixture("test-motion.gif") }

    @After fun clean() {
        root.deleteRecursively()
    }

    @Test
    fun exactZipIdPersistsAndRendersGifOffline() {
        val importStarted = SystemClock.elapsedRealtime()
        val asset = runBlocking {
            val store = ExerciseMediaStore(context, root)
            val result = store.importZip {
                archive(
                    "catalog-snapshot/images/0043-qXTaZnJ.jpg" to jpg,
                    "catalog-snapshot/videos/0043-qXTaZnJ.gif" to gif,
                    "catalog-snapshot/images/0294-wrong.jpg" to jpg
                )
            }
            assertEquals(ExerciseMediaImport(1, 1, 1), result)
            val reopened = ExerciseMediaStore(context, root)
            reopened.load()
            val entry = reopened.assets.value.getValue("exercises-dataset:0043")
            assertEquals(1, reopened.assets.value.size)
            assertArrayEquals(jpg, entry.image!!.readBytes())
            assertArrayEquals(gif, entry.thumbnail!!.readBytes())
            assertFalse(root.walk().any { it.extension == "zip" })
            entry
        }
        val importMs = SystemClock.elapsedRealtime() - importStarted

        val startStill = SystemClock.elapsedRealtime()
        compose.setContent {
            GymTheme(emptyMap()) {
                Column { ExerciseVisualPreview(asset, "exercises-dataset:0043", "Fixture") }
            }
        }
        val still = compose.onNodeWithTag("exercise-still", useUnmergedTree = true)
        compose.waitUntil(8_000) { still.isDisplayed() }
        val stillMs = SystemClock.elapsedRealtime() - startStill
        val startGif = SystemClock.elapsedRealtime()
        compose.onNodeWithTag("exercise-preview").performClick()
        val animated = compose.onNodeWithTag("exercise-gif", useUnmergedTree = true)
        compose.waitUntil(8_000) { animated.isDisplayed() }
        val gifMs = SystemClock.elapsedRealtime() - startGif
        val first = sample(animated)
        compose.waitUntil(5_000) { sample(animated) != first }
        compose.onNodeWithTag("exercise-preview").performClick()
        animated.assertDoesNotExist()
        Log.i("GymnotePerf", "fixture_zip_import_ms=$importMs fixture_still_flow_ms=$stillMs fixture_gif_start_ms=$gifMs")
    }

    @Test
    fun invalidImportKeepsPriorMediaAndPartialImportPreservesOtherFiles() = runBlocking {
        val store = ExerciseMediaStore(context, root)
        store.importZip { archive("images/0043-qXTaZnJ.jpg" to jpg, "videos/0043-qXTaZnJ.gif" to gif) }
        val initial = store.assets.value
        val wrong = runCatching {
            store.importZip {
                archive("images/0294-NbVPDMW.jpg" to jpg, "videos/0043-qXTaZnJ.gif" to jpg)
            }
        }.exceptionOrNull()
        assertEquals(ExerciseMediaError.INVALID, (wrong as? InvalidExerciseMedia)?.reason)
        assertEquals(initial, store.assets.value)
        val duplicate = runCatching {
            store.importZip {
                archive("first/images/0294-NbVPDMW.jpg" to jpg, "second/images/0294-NbVPDMW.jpg" to jpg)
            }
        }.exceptionOrNull()
        assertEquals(ExerciseMediaError.INVALID, (duplicate as? InvalidExerciseMedia)?.reason)
        val traversal = runCatching {
            store.importZip { archive("images/0294-NbVPDMW.jpg" to jpg, "../../images/0043-qXTaZnJ.jpg" to jpg) }
        }.exceptionOrNull()
        assertEquals(ExerciseMediaError.INVALID, (traversal as? InvalidExerciseMedia)?.reason)
        assertEquals(initial, store.assets.value)
        val noMatch = runCatching {
            store.importZip { archive("images/0043-unrecognized.jpg" to jpg) }
        }.exceptionOrNull()
        assertEquals(ExerciseMediaError.EMPTY, (noMatch as? InvalidExerciseMedia)?.reason)
        val reopened = ExerciseMediaStore(context, root)
        reopened.load()
        assertEquals(initial, reopened.assets.value)
        assertEquals(ExerciseMediaImport(1, 0, 1), reopened.importZip {
            archive("images/0294-NbVPDMW.jpg" to jpg)
        })
        assertEquals(initial.getValue("exercises-dataset:0043"), reopened.assets.value.getValue("exercises-dataset:0043"))
        assertNotNull(reopened.assets.value.getValue("exercises-dataset:0294").image)
    }

    private fun fixture(name: String) = instrumentation.context.assets.open("exercise-media/$name").use { it.readBytes() }

    private fun archive(vararg files: Pair<String, ByteArray>): ByteArrayInputStream {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((name, contents) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(contents)
                zip.closeEntry()
            }
        }
        return ByteArrayInputStream(bytes.toByteArray())
    }

    @OptIn(ExperimentalTestApi::class)
    private fun sample(node: SemanticsNodeInteraction): List<Int> {
        val pixels = node.captureToImage().toPixelMap()
        return (2..8).flatMap { x ->
            (2..8).map { y -> pixels[pixels.width * x / 10, pixels.height * y / 10].hashCode() }
        }
    }
}
