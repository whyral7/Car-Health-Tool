package com.carhealth.obd.drive

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.carhealth.obd.MainActivity
import com.carhealth.obd.R
import com.carhealth.obd.health.Issue

object Notifier {
    const val DRIVE_ID = 1
    private const val REMINDER_ID = 2
    private const val DRIVE = "drive"
    private const val ALERTS = "alerts"
    private const val REMINDERS = "reminders"

    fun createChannels(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(
            NotificationChannel(DRIVE, "Watching your car", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(ALERTS, "Problems while driving", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(REMINDERS, "Service and paper reminders", NotificationManager.IMPORTANCE_DEFAULT),
        ))
    }

    fun drive(context: Context, title: String, text: String): Notification {
        val disconnect = PendingIntent.getService(context, 1,
            Intent(context, DriveService::class.java).setAction(DriveService.ACTION_DISCONNECT), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(context, DRIVE)
            .setSmallIcon(R.drawable.ic_scan).setContentTitle(title).setContentText(text)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open(context))
            .addAction(0, "Disconnect", disconnect).build()
    }

    fun alert(context: Context, issue: Issue) = post(context, issue.id.hashCode(),
        NotificationCompat.Builder(context, ALERTS).setSmallIcon(R.drawable.ic_warning)
            .setContentTitle(issue.title).setContentText(issue.action)
            .setStyle(NotificationCompat.BigTextStyle().bigText(issue.action))
            .setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true).setContentIntent(open(context)).build())

    fun reminders(context: Context, lines: List<String>) = post(context, REMINDER_ID,
        NotificationCompat.Builder(context, REMINDERS).setSmallIcon(R.drawable.ic_wrench)
            .setContentTitle(if (lines.size == 1) lines.first() else "${lines.size} things are due for your car")
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setAutoCancel(true).setContentIntent(open(context)).build())

    private fun open(context: Context) = PendingIntent.getActivity(context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)

    @SuppressLint("MissingPermission")
    private fun post(context: Context, id: Int, notification: Notification) {
        val allowed = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (allowed) NotificationManagerCompat.from(context).notify(id, notification)
    }
}
