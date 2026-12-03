package com.gymnote.app.training

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import androidx.room.withTransaction
import com.gymnote.app.MainActivity
import com.gymnote.app.R
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.data.Workout
import com.gymnote.app.data.deviceBootCount
import com.gymnote.app.data.elapsed
import com.gymnote.app.data.restRemaining
import com.gymnote.app.preferences.RestAudio
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal object SessionNotifications {
    private const val SESSION_CHANNEL = "workout-progress"
    private const val REST_CHANNEL = "rest-complete-custom"
    private const val WORKOUT_NOTICE = 330
    private const val REST_NOTICE = 331
    private const val ALARM_REQUEST = 332
    private const val MARKER = "_lastRestNotice"

    private fun alarm(context: Context, token: String?): PendingIntent = PendingIntent.getBroadcast(
        context, ALARM_REQUEST, Intent(context, RestReceiver::class.java).putExtra("rest", token),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun notifications(context: Context) = context.getSystemService(NotificationManager::class.java)
    private fun allowed(context: Context) = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun initialize(context: Context) {
        notifications(context).createNotificationChannels(listOf(
            NotificationChannel(SESSION_CHANNEL, "운동 진행 상태", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(REST_CHANNEL, "휴식 종료", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
            }
        ))
    }

    fun token(row: Workout?): String? = row?.timerEndsAt?.let { "${row.id}:${row.timerSetId}:$it" }

    fun sync(context: Context, row: Workout?, showProgress: Boolean) {
        initialize(context)
        val manager = notifications(context)
        val alarms = context.getSystemService(AlarmManager::class.java)
        val mono = SystemClock.elapsedRealtime()
        val wall = System.currentTimeMillis()
        val boot = deviceBootCount(context)
        val pending = alarm(context, token(row))
        alarms.cancel(pending)
        val rest = row?.restRemaining(wall, mono, boot)
        if (row?.status == "ACTIVE" && row.timerEndsAt != null && rest != null && rest > 0) {
            val deadline = mono + rest
            val scheduled = if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
                runCatching { alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, pending) }
                    .isSuccess
            } else false
            if (!scheduled) alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, pending)
        }
        if (row == null || row.status !in listOf("ACTIVE", "PAUSED") || !allowed(context) || !showProgress) {
            manager.cancel(WORKOUT_NOTICE)
            if (row == null) manager.cancel(REST_NOTICE)
            return
        }
        val notification = NotificationCompat.Builder(context, SESSION_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(row.title)
            .setContentText(if (row.status == "PAUSED") "일시정지" else "운동 중")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setWhen(wall - row.elapsed(wall, mono, boot))
            .setUsesChronometer(row.status == "ACTIVE")
            .setContentIntent(openApp(context))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        manager.notify(WORKOUT_NOTICE, notification)
    }

    suspend fun ring(context: Context, db: GymDatabase, token: String, inApp: Boolean = false) {
        if (!inApp && !allowed(context)) return
        val ready = db.withTransaction {
            val dao = db.dao()
            val row = dao.active()
            val remaining = row?.restRemaining(System.currentTimeMillis(), SystemClock.elapsedRealtime(), deviceBootCount(context))
            if (token(row) != token || remaining == null || remaining !in -60_000..0 ||
                dao.setting(MARKER) == token) return@withTransaction false
            dao.save(Setting(MARKER, token))
            true
        }
        if (ready) {
            initialize(context)
            if (allowed(context)) notifications(context).notify(REST_NOTICE, NotificationCompat.Builder(context, REST_CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("휴식 종료")
                .setContentText("다음 세트를 시작할 수 있습니다.")
                .setContentIntent(openApp(context))
                .setAutoCancel(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .build())
            val dao = db.dao()
            if (dao.setting("timerVibration") != "false" &&
                notifications(context).currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
            ) vibrateEnd(context)
            if (dao.setting("timerEndSound") != "false") {
                try {
                    RestAudio.play(context, dao.setting("endVoice") ?: "beep",
                        dao.setting("voiceVolume")?.toFloatOrNull()?.coerceIn(0f, 1f) ?: .7f,
                        dao.setting("duckAudio") != "false", countdown = null)
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: RuntimeException) { return }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrateEnd(context: Context) {
        context.getSystemService(Vibrator::class.java)
            .vibrate(VibrationEffect.createWaveform(longArrayOf(0, 160, 130, 160), -1))
    }

    private fun openApp(context: Context) = PendingIntent.getActivity(context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

class RestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = GymDatabase.open(context)
                if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
                    SessionNotifications.sync(context, db.dao().active(), db.dao().setting("sessionNotice") != "false")
                } else intent.getStringExtra("rest")?.let { SessionNotifications.ring(context, db, it) }
            } finally {
                pending.finish()
            }
        }
    }
}
