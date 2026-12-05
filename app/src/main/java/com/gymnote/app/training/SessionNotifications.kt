package com.gymnote.app.training

import com.gymnote.app.ui.gymResources
import android.Manifest
import android.app.AlarmManager
import android.app.Notification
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
import com.gymnote.app.data.REST_BUDGET
import com.gymnote.app.data.REST_NOTICE_MARKER
import com.gymnote.app.data.SessionProgress
import com.gymnote.app.data.restBudget
import com.gymnote.app.data.restReady
import com.gymnote.app.data.restRemaining
import com.gymnote.app.preferences.RestAudio
import com.gymnote.app.preferences.CountdownVoice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal object SessionNotifications {
    private const val SESSION_CHANNEL = "workout-progress"
    const val WORKOUT_NOTICE = 330
    private const val REST_NOTICE = 331
    private const val ALARM_REQUEST = 332
    const val OPEN_WORKOUT = "com.heforgor.gymnote.OPEN_WORKOUT"

    private fun alarm(context: Context, token: String?): PendingIntent = PendingIntent.getBroadcast(
        context, ALARM_REQUEST, Intent(context, RestReceiver::class.java).putExtra("rest", token),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun notifications(context: Context) = context.getSystemService(NotificationManager::class.java)
    private fun allowed(context: Context) = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun prepareChannel(context: Context, language: String?) {
        notifications(context).createNotificationChannel(NotificationChannel(
            SESSION_CHANNEL, gymResources(context, language).getString(R.string.session_status), NotificationManager.IMPORTANCE_LOW,
        ))
    }

    fun token(row: Workout?): String? = row?.timerEndsAt?.let { "${row.id}:${row.timerSetId}:$it" }

    fun scheduleFallback(context: Context, row: Workout?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val mono = SystemClock.elapsedRealtime()
        val wall = System.currentTimeMillis()
        val boot = deviceBootCount(context)
        val pending = alarm(context, token(row))
        alarms.cancel(pending)
        val rest = row?.restRemaining(wall, mono, boot)
        if (row?.status == "ACTIVE" && row.timerEndsAt != null && rest != null && rest > 0) {
            val deadline = mono + rest + 2_000L
            val scheduled = if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
                runCatching { alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, pending) }
                    .isSuccess
            } else false
            if (!scheduled) alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, pending)
        }
    }

    fun progress(context: Context, row: Workout?, part: SessionProgress?, options: Map<String, String>): Notification {
        val language = options["language"]
        val resources = gymResources(context, language)
        val title = resources.getString(if (row?.status == "PAUSED") R.string.notice_paused else R.string.notice_training)
        val builder = NotificationCompat.Builder(context, SESSION_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setColor(0xFFA3FF12.toInt())
            .setContentIntent(openApp(context))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        if (row == null || options["sessionNotice"] == "false") return builder.build()
        val remaining = row.restRemaining(System.currentTimeMillis(), SystemClock.elapsedRealtime(), deviceBootCount(context))
        val seconds = ((remaining?.coerceAtLeast(0) ?: 0) + 999) / 1000
        val active = row.timerEndsAt != null && seconds > 0
        val titleText = part?.let {
            if (language == "en") it.nameEn.ifBlank { it.nameKo } else it.nameKo.ifBlank { it.nameEn }
        } ?: row.title
        val sets = part?.let { resources.getString(R.string.session_sets, it.completed, it.total) }
        val timer = when {
            active -> resources.getString(R.string.session_rest_running, seconds)
            row.timerEndsAt != null || restReady(row, options[REST_NOTICE_MARKER]) -> resources.getString(R.string.session_rest_ready)
            remaining != null -> resources.getString(R.string.session_rest_paused, seconds)
            else -> resources.getString(R.string.session_rest_idle)
        }
        val line = listOfNotNull(sets, timer).joinToString(" · ")
        builder.setContentTitle(titleText).setSubText(title).setContentText(line)
        if (active || remaining != null && row.timerEndsAt == null) {
            val budget = maxOf(restBudget(row, options[REST_BUDGET]) ?: 0L, remaining ?: 0L, 1L)
            builder.setProgress(1000, ((remaining ?: 0L).coerceAtLeast(0) * 1000L / budget).toInt(), false)
        }
        return builder.build()
    }

    fun publish(context: Context, notification: Notification) {
        if (allowed(context)) notifications(context).notify(WORKOUT_NOTICE, notification)
    }

    fun clearRestNotice(context: Context) = notifications(context).cancel(REST_NOTICE)

    suspend fun ring(context: Context, db: GymDatabase, token: String) {
        val ready = db.withTransaction {
            val dao = db.dao()
            val row = dao.active() ?: return@withTransaction false
            val remaining = row.restRemaining(System.currentTimeMillis(), SystemClock.elapsedRealtime(), deviceBootCount(context))
            if (row.status != "ACTIVE" || token(row) != token || remaining == null || remaining > 0) return@withTransaction false
            dao.save(row.copy(timerEndsAt = null, timerMonotonicMs = null, timerRemainingMs = null, resumeRest = false))
            dao.save(Setting(REST_NOTICE_MARKER, token))
            remaining >= -60_000L
        }
        if (ready) {
            val dao = db.dao()
            if (dao.setting("timerVibration") != "false" &&
                notifications(context).currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
            ) vibrateEnd(context)
            val deep = CountdownVoice.from(dao.setting("countVoice"), dao.setting("count3") != "false") == CountdownVoice.Deep
            if (deep || dao.setting("timerEndSound") != "false") {
                try {
                    val volume = dao.setting("voiceVolume")?.toFloatOrNull()?.coerceIn(0f, 1f) ?: .7f
                    val duck = dao.setting("duckAudio") != "false"
                    if (deep) RestAudio.deepZero(context, volume, duck)
                    else RestAudio.play(context, RestAudio.endOption(dao.setting("endVoice")), volume, duck)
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
        Intent(context, MainActivity::class.java).setAction(OPEN_WORKOUT)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

class RestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = GymDatabase.open(context)
                if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
                    val dao = db.dao()
                    val row = dao.active()
                    val token = SessionNotifications.token(row)
                    if (token != null) {
                        SessionNotifications.ring(context, db, token)
                        SessionNotifications.scheduleFallback(context, dao.active())
                    }
                } else intent.getStringExtra("rest")?.let { SessionNotifications.ring(context, db, it) }
            } finally {
                pending.finish()
            }
        }
    }
}
