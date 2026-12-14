package com.gymnote.app.preferences

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RestVoiceTest {
    private val file = "voice-12345678-1234-1234-1234-123456789abc.m4a"

    @Test fun storedGainUsesTenPercentStepsAndMapsToAnAudioSessionGain() {
        assertEquals(100, voiceGainPercent(null))
        assertEquals(100, voiceGainPercent("invalid"))
        assertEquals(100, voiceGainPercent("99"))
        assertEquals(110, voiceGainPercent("110"))
        assertEquals(200, voiceGainPercent("500"))
        assertEquals(TimerPlaybackGain(1f, 0), timerPlaybackGain(1f, 100))
        assertEquals(TimerPlaybackGain(1f, 352), timerPlaybackGain(1f, 150))
        assertEquals(TimerPlaybackGain(1f, 602), timerPlaybackGain(1f, 200))
        assertEquals(TimerPlaybackGain(.7f, 0), timerPlaybackGain(.7f, 100))
        assertEquals(TimerPlaybackGain(.8f, 0), timerPlaybackGain(.4f, 200))
        assertEquals(TimerPlaybackGain(1f, 292), timerPlaybackGain(.7f, 200))
        assertEquals(TimerPlaybackGain(0f, 0), timerPlaybackGain(0f, 200))
        assertEquals(110, voiceGainPercent(105))
    }

    @Test fun registrationListsSavedVoiceWithoutChangingTheCurrentSelection() {
        val registered = registeredVoices(mapOf(
            "voice:$file" to "복싱 종료음.m4a",
            "voice:../original.mp3" to "invalid",
            "voice:${file.replace(".m4a", ".wav")}" to "",
            "endVoice" to "midnight",
        ))
        assertEquals(mapOf(file to "복싱 종료음.m4a"), registered)
        assertEquals("midnight", registeredEndOption("midnight", null))
        assertEquals(file, registeredEndOption(file, registered[file]))
        assertEquals("classic", registeredEndOption(file, null))
        assertEquals("silent", registeredEndOption("silent", null))
    }

    @Test fun successfulVoiceDoesNotPlayTheBellAndBrokenVoiceDoes() = runBlocking {
        var bells = 0
        playVoiceOrFallback({ true }) { bells++ }
        assertEquals(0, bells)
        playVoiceOrFallback({ false }) { bells++ }
        playVoiceOrFallback({ throw IOException("broken voice") }) { bells++ }
        assertEquals(2, bells)
        assertTrue(runCatching {
            playVoiceOrFallback({ throw CancellationException() }) { bells++ }
        }.exceptionOrNull() is CancellationException)
        assertEquals(2, bells)
    }
}
