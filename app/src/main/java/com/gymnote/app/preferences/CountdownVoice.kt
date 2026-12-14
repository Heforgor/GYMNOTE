package com.gymnote.app.preferences

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

internal enum class CountdownVoice(val key: String, val language: String, val words: List<String>) {
    Korean("ko", "ko", listOf("일", "이", "삼")),
    English("en", "en", listOf("One", "Two", "Three")),
    Japanese("ja", "ja", listOf("いち", "に", "さん")),
    Deep("deep", "", emptyList()),
    Silent("silent", "", emptyList());

    companion object {
        fun deepStart(value: String?) = value?.toIntOrNull()?.takeIf { it in listOf(3, 5, 10) } ?: 3

        fun from(value: String?, legacyEnabled: Boolean = true) =
            entries.firstOrNull { it.key == value } ?: if (legacyEnabled) Korean else Silent
    }
}

// 초기화가 늦으면 이미 지난 숫자는 건너뛰고, 각 음성은 다음 초 전에 중단한다.
internal suspend fun speakCountdown(
    context: Context, voice: CountdownVoice, gain: TimerPlaybackGain, deadline: Long?,
    attributes: AudioAttributes, beforeSpeech: suspend () -> Unit,
): Boolean {
    if (voice == CountdownVoice.Silent || voice == CountdownVoice.Deep) return true
    var engine: TextToSpeech? = null
    var enhancer: LoudnessEnhancer? = null
    try {
        val initialized = withTimeoutOrNull(3_000) {
            suspendCancellableCoroutine { result ->
                engine = TextToSpeech(context) { if (result.isActive) result.resume(it == TextToSpeech.SUCCESS) }
            }
        } == true
        val tts = engine ?: return false
        if (!initialized) return false
        val installed = tts.voices.orEmpty()
            .filter { it.locale.language == voice.language && !it.isNetworkConnectionRequired && "notInstalled" !in it.features }
        val selected = installed.firstOrNull { it.locale == Locale.getDefault() } ?: installed.firstOrNull()
        if (selected == null || tts.setVoice(selected) != TextToSpeech.SUCCESS) return false
        if (gain.volume <= 0f) return true
        tts.setAudioAttributes(attributes)
        val parameters = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, gain.volume) }
        if (gain.effectMillibels > 0) {
            val session = context.getSystemService(AudioManager::class.java)?.let { manager ->
                runCatching { manager.generateAudioSessionId() }.getOrDefault(0)
            } ?: 0
            enhancer = attachTimerEnhancer(session, gain.effectMillibels)
            if (enhancer != null) parameters.putInt(TextToSpeech.Engine.KEY_PARAM_SESSION_ID, session)
        }
        val end = deadline ?: (SystemClock.elapsedRealtime() + 3_000L)
        for (seconds in 3 downTo 1) {
            val at = end - seconds * 1_000L
            val now = SystemClock.elapsedRealtime()
            if (now > at + 240L) continue
            delay((at - now).coerceAtLeast(0))
            beforeSpeech()
            val budget = (at + 1_000L - SystemClock.elapsedRealtime()).coerceAtLeast(0)
            val played = withTimeoutOrNull(budget) {
                suspendCancellableCoroutine { result ->
                    val tag = "rest-$seconds"
                    tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) = Unit
                        override fun onDone(id: String?) { if (id == tag && result.isActive) result.resume(true) }
                        @Deprecated("Legacy callback")
                        override fun onError(id: String?) { if (id == tag && result.isActive) result.resume(false) }
                    })
                    if (tts.speak(voice.words[seconds - 1], TextToSpeech.QUEUE_FLUSH, parameters, tag) != TextToSpeech.SUCCESS &&
                        result.isActive) result.resume(false)
                }
            }
            tts.stop()
            if (played == false) return false
        }
        return true
    } finally {
        try {
            try { engine?.stop() } finally { engine?.shutdown() }
        } finally {
            enhancer.releaseTimerEnhancer()
        }
    }
}
