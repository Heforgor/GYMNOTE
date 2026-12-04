package com.gymnote.app.ui

import androidx.annotation.StringRes
import android.content.res.Resources
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.gymnote.app.MainActivity
import com.gymnote.app.R

internal enum class DeviceNotice(private val channel: String, @StringRes private val title: Int, private val id: Int) {
    GOAL("goals", R.string.notice_goal, 340),
    LOCAL_BACKUP("backup_local", R.string.notice_local_backup, 350),
    DRIVE_BACKUP("backup_drive", R.string.drive_backup, 351),
    BODY_REMINDER("body_reminder", R.string.notice_body, 352);

    fun post(context: Context, resources: Resources, message: String): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return false
        val label = resources.getString(title)
        manager.createNotificationChannel(NotificationChannel(channel, label, NotificationManager.IMPORTANCE_DEFAULT))
        if (manager.getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        val open = PendingIntent.getActivity(context, id,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(label)
            .setContentText(message)
            .setContentIntent(open)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .build()
        return try {
            manager.notify(id, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
