package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.prefs.UnitSystem
import com.example.domain.model.LiveTrackingState
import com.example.domain.model.TrackingStatus
import com.example.domain.util.Formatters

class TrackingNotificationHelper(private val context: Context) {
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        ensureChannels()
    }

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val trackingChannel = NotificationChannel(
                CHANNEL_TRACKING,
                context.getString(R.string.tracking_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.tracking_channel_desc)
                setShowBadge(false)
            }
            val alertsChannel = NotificationChannel(
                CHANNEL_ALERTS,
                context.getString(R.string.alerts_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.alerts_channel_desc)
            }
            notificationManager.createNotificationChannel(trackingChannel)
            notificationManager.createNotificationChannel(alertsChannel)
        }
    }

    fun buildTrackingNotification(state: LiveTrackingState, units: UnitSystem): Notification {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isPaused = state.status == TrackingStatus.PAUSED
        val toggleIntent = Intent(context, TrackingService::class.java).apply {
            action = if (isPaused) TrackingService.ACTION_RESUME else TrackingService.ACTION_PAUSE
        }
        val togglePending = PendingIntent.getService(
            context,
            1,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusLabel = when (state.status) {
            TrackingStatus.PAUSED -> "Paused"
            TrackingStatus.AUTO_PAUSED -> "Auto-Paused"
            else -> "Live"
        }
        val distance = Formatters.formatDistance(state.distanceMeters, units)
        val duration = Formatters.formatDuration(state.movingMillis)
        val pace = Formatters.formatPaceOrSpeed(state.averageSpeedMps, state.sport, units)

        val title = "${state.sport.label} · $statusLabel · $distance"
        val body = buildString {
            append("$duration · $pace")
            if (!state.nextCueText.isNullOrBlank()) {
                append(" · ${state.nextCueText}")
            }
        }

        // Redacted lock-screen version so detailed route/turn cues stay private on locked devices.
        val publicVersion = NotificationCompat.Builder(context, CHANNEL_TRACKING)
            .setSmallIcon(R.drawable.ic_stat_dhadak)
            .setContentTitle("Dhadak · ${state.sport.label} $statusLabel")
            .setContentText("Workout recording in progress")
            .setOngoing(true)
            .build()

        return NotificationCompat.Builder(context, CHANNEL_TRACKING)
            .setSmallIcon(R.drawable.ic_stat_dhadak)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setContentIntent(openPending)
            .addAction(
                0,
                context.getString(if (isPaused) R.string.action_resume else R.string.action_pause),
                togglePending
            )
            .build()
    }

    fun updateTrackingNotification(state: LiveTrackingState, units: UnitSystem) {
        notificationManager.notify(NOTIFICATION_ID_TRACKING, buildTrackingNotification(state, units))
    }

    /**
     * Concise alert posted to the mirrored alerts channel so fitness bands
     * and smartwatches show split summaries or next turn instructions without a companion watch app.
     */
    fun postSmartBandAlert(title: String, message: String) {
        val publicVersion = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_dhadak)
            .setContentTitle("Dhadak Workout Alert")
            .setContentText("Unlock device to view details")
            .build()

        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_dhadak)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setAutoCancel(true)
            .build()
        notificationManager.notify(NOTIFICATION_ID_BAND_ALERT, notification)
    }

    companion object {
        const val CHANNEL_TRACKING = "dhadak_tracking"
        const val CHANNEL_ALERTS = "dhadak_band_alerts"
        const val NOTIFICATION_ID_TRACKING = 1001
        const val NOTIFICATION_ID_BAND_ALERT = 1002
    }
}
