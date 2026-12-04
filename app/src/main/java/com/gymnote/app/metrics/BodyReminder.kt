package com.gymnote.app.metrics

import com.gymnote.app.ui.gymResources
import com.gymnote.app.R
import android.content.Context
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.ui.DeviceNotice
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.util.concurrent.TimeUnit

internal const val BODY_REMINDER = "bodyReminder"
internal const val BODY_REMINDER_INTERVAL = "bodyReminderDays"
internal const val BODY_REMINDER_ENABLED_ON = "_device:bodyReminderEnabledOn"
private const val LAST_REMINDER = "_device:bodyReminderLastNotice"
private const val WORK_NAME = "gymnote-body-reminder"

internal fun reminderInterval(raw: String?) = raw?.toIntOrNull()?.takeIf { it in 1..30 } ?: 7

internal fun reminderDue(today: LocalDate, enabledOn: LocalDate, lastNotice: LocalDate?, lastMeasurement: LocalDate?, interval: Int): Boolean {
    val latest = listOfNotNull(enabledOn, lastNotice, lastMeasurement).filter { it <= today }.maxOrNull() ?: today
    return latest.plusDays(interval.toLong()) <= today
}

internal suspend fun observeBodyReminder(context: Context, db: GymDatabase) {
    val work = WorkManager.getInstance(context)
    db.dao().settings().map { rows -> rows.any { it.key == BODY_REMINDER && it.value == "true" } }
        .distinctUntilChanged().collect { enabled ->
            if (enabled) {
                val request = PeriodicWorkRequestBuilder<BodyReminderWorker>(1, TimeUnit.DAYS).build()
                work.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
            } else work.cancelUniqueWork(WORK_NAME)
        }
}

class BodyReminderWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val db = GymDatabase.open(applicationContext)
        val dao = db.dao()
        val today = LocalDate.now()
        db.withTransaction {
            if (dao.setting(BODY_REMINDER) != "true") return@withTransaction
            val enabledOn = dateOrNull(dao.setting(BODY_REMINDER_ENABLED_ON).orEmpty())
            if (enabledOn == null || enabledOn > today) {
                dao.save(Setting(BODY_REMINDER_ENABLED_ON, today.toString()))
                return@withTransaction
            }
            val lastRecord = dao.latestBody(today.toString()).first()?.date?.let(::dateOrNull)
            val lastNotice = dao.setting(LAST_REMINDER)?.let(::dateOrNull)
            val interval = reminderInterval(dao.setting(BODY_REMINDER_INTERVAL))
            if (reminderDue(today, enabledOn, lastNotice, lastRecord, interval)) {
                val resources = gymResources(applicationContext, dao.setting("language"))
                if (DeviceNotice.BODY_REMINDER.post(applicationContext, resources, resources.getString(R.string.notice_body_prompt))) {
                    dao.save(Setting(LAST_REMINDER, today.toString()))
                }
            }
        }
        return Result.success()
    }
}
