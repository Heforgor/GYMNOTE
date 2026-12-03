package com.gymnote.app.preferences

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

internal object RestAudio {
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    fun asset(context: Context, file: String): File? {
        if (!file.matches(Regex("voice-[0-9a-f-]{36}\\.(mp3|wav|m4a)"))) return null
        return File(File(context.filesDir, "attachments"), file)
    }

    suspend fun play(context: Context, option: String, volume: Float, duck: Boolean, countdown: Int?, preview: Boolean = false) {
        if (option == "silent" || volume <= 0f) return
        val mode = context.getSystemService(NotificationManager::class.java).currentInterruptionFilter
        if (!preview && mode != NotificationManager.INTERRUPTION_FILTER_ALL && mode != NotificationManager.INTERRUPTION_FILTER_UNKNOWN) return
        val manager = context.getSystemService(AudioManager::class.java)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).build()
        val focused = duck && manager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        try {
            when (option) {
                "spoken" -> {
                    val audio = File.createTempFile("rest-voice-", ".wav", context.cacheDir)
                    try {
                        val spoken = withTimeoutOrNull(2_000) {
                            synthesize(context, countdown?.let { "${it}초" } ?: "휴식이 끝났습니다", audio)
                        } == true
                        if (spoken) media(audio, volume) else tone("beep", volume)
                    } finally { audio.delete() }
                }
                "beep", "bell", "whistle" -> tone(option, volume)
                else -> {
                    val file = asset(context, option)
                    if (file?.isFile == true) media(file, volume) else tone("beep", volume)
                }
            }
        } finally {
            if (focused) manager.abandonAudioFocusRequest(focus)
        }
    }

    private suspend fun media(file: File, volume: Float) {
        val player = MediaPlayer()
        try {
            player.setAudioAttributes(attributes)
            player.setDataSource(file.absolutePath)
            player.setVolume(volume, volume)
            withTimeoutOrNull(4_000) {
                suspendCancellableCoroutine { result ->
                    player.setOnPreparedListener { it.start() }
                    player.setOnCompletionListener { if (result.isActive) result.resume(Unit) }
                    player.setOnErrorListener { _, _, _ ->
                        if (result.isActive) result.resume(Unit)
                        true
                    }
                    player.prepareAsync()
                }
            }
        } finally { player.release() }
    }

    private suspend fun tone(kind: String, volume: Float) {
        val rate = 22_050
        val duration = when (kind) { "bell" -> 0.5; "whistle" -> .26; else -> .16 }
        val samples = ShortArray((rate * duration).toInt()) { index ->
            val t = index.toDouble() / rate
            val wave = when (kind) {
                "bell" -> (sin(2 * PI * 630 * t) + .5 * sin(2 * PI * 1180 * t) + .25 * sin(2 * PI * 1930 * t)) * exp(-7 * t) / 1.75
                "whistle" -> sin(2 * PI * (1800 * t + 700 * t * t)) * exp(-3 * t)
                else -> sin(2 * PI * 960 * t) * exp(-15 * t)
            }
            (wave * volume * 24_000).toInt().toShort()
        }
        val track = AudioTrack.Builder().setAudioAttributes(attributes).setAudioFormat(
            AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
        ).setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(samples.size * 2).build()
        try {
            track.write(samples, 0, samples.size)
            track.play()
            delay((duration * 1000).toLong() + 50)
        } finally { track.release() }
    }
}
