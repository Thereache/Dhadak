package com.omersusin.ruta.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.omersusin.ruta.MainActivity
import com.omersusin.ruta.R
import com.omersusin.ruta.RutaApp
import java.text.NumberFormat
import java.time.LocalDateTime
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Opt-in hourly nudge (P1-D): at each hour boundary, if the PREVIOUS
 * completed hour was under 250 steps (09:00–20:00 window) and the goal
 * isn't met yet, post one gentle notification. Reddit evidence is
 * polarized — loved when optional, hated when forced — so this is off
 * by default, cancelable in Settings, and never fires during a workout.
 */
object HourlyReminderScheduler {

    private const val REQUEST_CODE = 4242
    private const val MUTE_REQUEST_CODE = 4244
    const val ACTION_MUTE_REMINDER = "com.omersusin.ruta.action.MUTE_HOURLY_REMINDER"
    const val NOTIFICATION_ID = 4243
    const val CHANNEL_ID = "ruta_hourly_reminder"

    fun mutePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, HourlyReminderReceiver::class.java).apply {
            action = ACTION_MUTE_REMINDER
        }
        return PendingIntent.getBroadcast(
            context,
            MUTE_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun schedule(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val nextTrigger = Calendar.getInstance().apply {
            add(Calendar.HOUR_OF_DAY, 1)
            set(Calendar.MINUTE, 2)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        alarmManager.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            nextTrigger.timeInMillis,
            AlarmManager.INTERVAL_HOUR,
            pendingIntent(context),
        )
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(pendingIntent(context))
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, HourlyReminderReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

class HourlyReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (intent?.action == HourlyReminderScheduler.ACTION_MUTE_REMINDER) {
                    // Notification "Mute" action (RE adoption pack): turning
                    // the reminder off beats a settings hunt. The Settings
                    // switch reflects the same persisted flag.
                    val container = (context.applicationContext as RutaApp).container
                    container.settingsRepository.setHourlyReminderEnabled(false)
                    HourlyReminderScheduler.cancel(context)
                    NotificationManagerCompat.from(context)
                        .cancel(HourlyReminderScheduler.NOTIFICATION_ID)
                } else {
                    maybeNotify(context)
                }
            } catch (e: Exception) {
                // A missed nudge is never worth crashing over.
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun maybeNotify(context: Context) {
        val container = (context.applicationContext as RutaApp).container
        val settings = container.settingsRepository.settings.first()
        if (!settings.hourlyReminderEnabled || !settings.trackingEnabled) {
            HourlyReminderScheduler.cancel(context)
            return
        }
        if (StepService.liveState.value.isRecording) return

        val now = LocalDateTime.now()
        val previousHour = now.minusHours(1)
        if (previousHour.hour !in 9..20) return

        val epochDay = now.toLocalDate().toEpochDay()
        val days = container.stepRepository.getAllDaysOnce()
        val todaySteps = days.firstOrNull { it.epochDay == epochDay }?.steps ?: 0L
        if (todaySteps >= settings.goalSteps) return

        val hourSteps = container.stepRepository.getHourSteps(epochDay, previousHour.hour)
        if (hourSteps >= 250L) return

        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        notify(context, hourSteps, settings.goalSteps - todaySteps)
    }

    // POST_NOTIFICATIONS is checked in maybeNotify before this runs;
    // lint cannot trace the guard across the function boundary.
    @SuppressLint("MissingPermission")
    private fun notify(context: Context, lastHourSteps: Long, remaining: Long) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                HourlyReminderScheduler.CHANNEL_ID,
                context.getString(R.string.hourly_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
        val locale = context.resources.configuration.locales[0]
        val numberFormat = NumberFormat.getIntegerInstance(locale)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, HourlyReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ruta)
            .setContentTitle(
                context.getString(R.string.hourly_title, numberFormat.format(lastHourSteps)),
            )
            .setContentText(
                context.getString(R.string.hourly_body, numberFormat.format(remaining)),
            )
            .setContentIntent(pendingIntent)
            .addAction(
                R.drawable.ic_stat_ruta,
                context.getString(R.string.hourly_mute),
                HourlyReminderScheduler.mutePendingIntent(context),
            )
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context)
            .notify(HourlyReminderScheduler.NOTIFICATION_ID, notification)
    }
}
