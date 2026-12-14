package com.gymnote.app.training

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.deviceBootCount
import com.gymnote.app.data.restRemaining
import com.gymnote.app.preferences.CountdownVoice
import com.gymnote.app.preferences.RestAudio
import com.gymnote.app.preferences.VOICE_GAIN_SETTING
import com.gymnote.app.preferences.voiceGainPercent
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy

class WorkoutSessionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        SessionNotifications.prepareChannel(this, null)
        startForeground(SessionNotifications.WORKOUT_NOTICE, SessionNotifications.progress(this, null, null, emptyMap()))
        val db = GymDatabase.open(applicationContext)
        val dao = db.dao()
        val boot = deviceBootCount(this)
        scope.launch {
            combine(dao.activeWorkout(), dao.sessionProgress(), dao.settings()) { workout, progress, settings ->
                Triple(workout, progress, settings.associate { it.key to it.value })
            }.collectLatest { (workout, progress, settings) ->
                if (workout?.status !in listOf("ACTIVE", "PAUSED")) {
                    SessionNotifications.clearRestNotice(this@WorkoutSessionService)
                    stopSelf()
                    return@collectLatest
                }
                val active = requireNotNull(workout)
                SessionNotifications.prepareChannel(this@WorkoutSessionService, settings["language"])
                val detailed = settings["sessionNotice"] != "false"
                do {
                    SessionNotifications.publish(this@WorkoutSessionService,
                        SessionNotifications.progress(this@WorkoutSessionService, active, progress, settings))
                    val remaining = active.restRemaining(System.currentTimeMillis(), SystemClock.elapsedRealtime(), boot)
                    if (!detailed || active.timerEndsAt == null || remaining == null || remaining <= 0L) break
                    delay((remaining % 1_000L).takeIf { it > 0 } ?: 1_000L)
                } while (true)
            }
        }
        scope.launch {
            var restJob: Job? = null
            var completing: String? = null
            dao.activeWorkout().distinctUntilChangedBy(SessionNotifications::token).collect { workout ->
                val token = SessionNotifications.token(workout)
                if (token == null && completing != null) {
                    // 종료음을 재생하기 전에 DB의 휴식 마감 시각을 비운다.
                    completing = null
                    SessionNotifications.scheduleFallback(this@WorkoutSessionService, null)
                    return@collect
                }
                restJob?.cancelAndJoin()
                SessionNotifications.scheduleFallback(this@WorkoutSessionService, workout)
                if (token == null || workout?.status != "ACTIVE") return@collect
                val remaining = workout.restRemaining(System.currentTimeMillis(), SystemClock.elapsedRealtime(), boot)
                    ?: return@collect
                val deadline = SystemClock.elapsedRealtime() + remaining
                restJob = scope.launch {
                    // 화면이 꺼져도 마지막 3초 음성과 종료 시점을 놓치지 않도록 휴식 중에만 유지한다.
                    val lock = getSystemService(PowerManager::class.java)
                        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gymnote:rest")
                    lock.acquire((remaining + 12_000L).coerceIn(12_000L, 612_000L))
                    try {
                        val voice = launch voice@{
                            if (remaining < 760L) return@voice
                            try {
                                val volume = dao.setting("voiceVolume")?.toFloatOrNull()?.coerceIn(0f, 1f) ?: .7f
                                val language = CountdownVoice.from(dao.setting("countVoice"), dao.setting("count3") != "false")
                                val duck = dao.setting("duckAudio") != "false"
                                val gain = voiceGainPercent(dao.setting(VOICE_GAIN_SETTING))
                                if (language == CountdownVoice.Deep) {
                                    RestAudio.deepCountdown(this@WorkoutSessionService,
                                        CountdownVoice.deepStart(dao.setting("deepCountStart")), volume, duck, deadline, gain)
                                } else RestAudio.countdown(this@WorkoutSessionService, language, volume, duck, deadline, gain)
                            } catch (cancel: CancellationException) { throw cancel }
                            catch (_: RuntimeException) { /* The deadline and end sound still run. */ }
                        }
                        delay((deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                        voice.cancelAndJoin()
                        completing = token
                        SessionNotifications.ring(this@WorkoutSessionService, db, token)
                    } finally {
                        if (lock.isHeld) lock.release()
                    }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        scope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        internal fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, WorkoutSessionService::class.java))
            } catch (_: IllegalStateException) {
                // A later foreground resume can retry when Android blocks a background launch.
            }
        }
    }
}
