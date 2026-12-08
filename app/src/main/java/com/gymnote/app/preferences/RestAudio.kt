package com.gymnote.app.preferences

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.SystemClock
import kotlinx.coroutines.delay
import com.gymnote.app.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

private val voiceAssetPattern = Regex("voice-[0-9a-f-]{36}\\.(mp3|wav|m4a)")
internal fun isVoiceAssetName(file: String): Boolean = voiceAssetPattern.matches(file)

private val endSounds = linkedMapOf(
    "classic" to R.raw.rest_classic_bell,
    "midnight" to R.raw.rest_midnight_bell,
    "double_boxing" to R.raw.rest_double_boxing_bell,
)

private fun endOption(value: String?) =
    value?.takeIf { it == "silent" || it in endSounds || isVoiceAssetName(it) } ?: "classic"

internal fun registeredEndOption(value: String?, registration: String?): String =
    if (value != null && isVoiceAssetName(value) && registration.isNullOrBlank()) "classic" else endOption(value)

internal suspend fun playVoiceOrFallback(voice: suspend () -> Boolean, fallback: suspend () -> Unit) {
    val played = try {
        voice()
    } catch (cancel: kotlinx.coroutines.CancellationException) {
        throw cancel
    } catch (_: java.io.IOException) {
        false
    } catch (_: RuntimeException) {
        false
    }
    if (!played) fallback()
}

internal object RestAudio {
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    private val playback = Any()
    private var activePreview: Job? = null
    private var alerts = 0

    suspend fun preview(play: suspend () -> Unit) = coroutineScope {
        val job = coroutineContext.job
        val accepted = synchronized(playback) {
            if (alerts != 0 || activePreview != null) false
            else { activePreview = job; true }
        }
        if (!accepted) return@coroutineScope
        try { play() }
        finally {
            synchronized(playback) { if (activePreview === job) activePreview = null }
        }
    }

    // 실제 휴식 알림은 미리 듣기의 재생과 오디오 포커스가 정리된 뒤 시작한다.
    private suspend fun beginAlert() {
        val preview = synchronized(playback) { alerts++; activePreview }
        try { preview?.cancelAndJoin() }
        catch (failure: kotlinx.coroutines.CancellationException) { endAlert(); throw failure }
    }

    private fun endAlert() {
        synchronized(playback) { alerts-- }
    }

    fun asset(context: Context, file: String): File? =
        file.takeIf(::isVoiceAssetName)?.let { File(File(context.filesDir, "attachments"), it) }


    suspend fun play(context: Context, option: String, volume: Float, duck: Boolean, preview: Boolean = false) {
        if (option == "silent" || volume <= 0f) return

        val manager = context.getSystemService(AudioManager::class.java)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).build()
        if (!preview) beginAlert()
        var focused = false
        try {
            focused = duck && manager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            playEnding(context, option, volume, 30_000L, if (preview) null else 30_000L)
        } finally {
            try { if (focused) manager.abandonAudioFocusRequest(focus) }
            finally { if (!preview) endAlert() }
        }
    }

    suspend fun countdown(context: Context, voice: CountdownVoice, volume: Float, duck: Boolean, deadline: Long? = null): Boolean {
        if (voice == CountdownVoice.Silent || volume <= 0f) return true
        val manager = context.getSystemService(AudioManager::class.java)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).build()

        var speechStarted = false
        var focused = false
        return try {
            speakCountdown(context, voice, volume, deadline, attributes) {
                if (!speechStarted) {
                    if (deadline != null) beginAlert()
                    speechStarted = true
                    focused = duck && manager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                }
            }
        } finally {
            try { if (focused) manager.abandonAudioFocusRequest(focus) }
            finally { if (speechStarted && deadline != null) endAlert() }
        }
    }

    suspend fun deepCountdown(
        context: Context, start: Int, volume: Float, duck: Boolean, deadline: Long? = null,
    ) {
        if (volume <= 0f) return
        val end = deadline ?: SystemClock.elapsedRealtime() + start * 1_000L
        val manager = context.getSystemService(AudioManager::class.java)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes).build()
        var started = false
        var focused = false
        val last = if (deadline == null) 0 else 1
        try {
            for (seconds in start downTo last) {
                val at = end - seconds * 1_000L
                if (SystemClock.elapsedRealtime() > at + 220L) continue
                delay((at - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                if (!started) {
                    if (deadline != null) beginAlert()
                    started = true
                    focused = duck && manager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                }
                val budget = (at + 1_000L - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                if (seconds == 0) playRaw(context, deepDigits[0], volume, 3_000L)
                else withTimeoutOrNull(budget) { playRaw(context, deepDigits[seconds], volume, null) }
            }
        } finally {
            try { if (focused) manager.abandonAudioFocusRequest(focus) }
            finally { if (started && deadline != null) endAlert() }
        }
    }

    suspend fun deepFinish(context: Context, option: String, volume: Float, duck: Boolean) {
        if (volume <= 0f) return
        val manager = context.getSystemService(AudioManager::class.java)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes).build()
        beginAlert()
        var focused = false
        try {
            focused = duck && manager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            val zeroCompleted = playRaw(context, deepDigits[0], volume, 3_000L)
            if (zeroCompleted) playEnding(context, option, volume, 8_000L, 30_000L)
        } finally {
            try { if (focused) manager.abandonAudioFocusRequest(focus) }
            finally { endAlert() }
        }
    }

    private suspend fun playEnding(context: Context, option: String, volume: Float, bellTimeout: Long, voiceTimeout: Long?) {
        val selected = endOption(option)
        if (selected == "silent") return
        playVoiceOrFallback(voice = {
            val voice = asset(context, selected)?.takeIf { it.isFile } ?: return@playVoiceOrFallback false
            if (voiceTimeout == null) media(volume, null) { it.setDataSource(voice.absolutePath) }
            else withTimeoutOrNull(voiceTimeout) {
                media(volume, null) { it.setDataSource(voice.absolutePath) }
            } ?: true // A clip reaching the alert limit must not be followed by a second sound.
        }, fallback = {
            playRaw(context, endSounds[selected] ?: endSounds.getValue("classic"), volume, bellTimeout)
        })
    }

    // 원본 파형에서 숫자 사이의 무음 경계를 찾아 분리한 클립. 인덱스가 숫자와 같다.
    private val deepDigits = intArrayOf(
        R.raw.rest_deep_0, R.raw.rest_deep_1, R.raw.rest_deep_2, R.raw.rest_deep_3, R.raw.rest_deep_4,
        R.raw.rest_deep_5, R.raw.rest_deep_6, R.raw.rest_deep_7, R.raw.rest_deep_8, R.raw.rest_deep_9, R.raw.rest_deep_10,
    )

    private suspend fun playRaw(context: Context, resource: Int, volume: Float, timeout: Long?) =
        media(volume, timeout) { player ->
            context.resources.openRawResourceFd(resource).use { fd ->
                player.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
            }
        }

    private suspend fun media(volume: Float, timeout: Long?, configure: (MediaPlayer) -> Unit): Boolean {
        val player = MediaPlayer()
        try {
            player.setAudioAttributes(attributes)
            configure(player)
            player.setVolume(volume, volume)
            return if (timeout == null) awaitPlayback(player)
            else withTimeoutOrNull(timeout) { awaitPlayback(player) } ?: false
        } finally { player.release() }
    }

    private suspend fun awaitPlayback(player: MediaPlayer): Boolean = suspendCancellableCoroutine { result ->
        player.setOnPreparedListener { prepared ->
            if (result.isActive) {
                try { prepared.start() }
                catch (_: IllegalStateException) { result.resume(false) }
            }
        }
        player.setOnCompletionListener { if (result.isActive) result.resume(true) }
        player.setOnErrorListener { _, _, _ ->
            if (result.isActive) result.resume(false)
            true
        }
        player.prepareAsync()
    }

}
