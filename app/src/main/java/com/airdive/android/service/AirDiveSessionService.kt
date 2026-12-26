package com.airdive.android.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import com.airdive.android.AirDiveApplication
import com.airdive.android.MainActivity
import com.airdive.android.R
import com.airdive.android.capture.MediaProjectionHolder

class AirDiveSessionService : LifecycleService() {

    private val orchestrator: AgentOrchestrator
        get() = (application as AirDiveApplication).orchestrator

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> {
                MediaProjectionHolder.stop()
                orchestrator.hideOverlays()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START_PROJECTION -> {
                startForegroundWithAppropriateTypes(includeProjection = true)
                val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
                val bounds = wm.currentWindowMetrics.bounds
                val dpi = resources.displayMetrics.densityDpi.coerceAtLeast(DisplayMetrics.DENSITY_MEDIUM)
                MediaProjectionHolder.startIfConsented(this, bounds.width(), bounds.height(), dpi)
                orchestrator.showOverlays()
            }

            else -> {
                startForegroundWithAppropriateTypes(includeProjection = MediaProjectionHolder.isActive.value)
                orchestrator.showOverlays()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        MediaProjectionHolder.stop()
        orchestrator.hideOverlays()
        super.onDestroy()
    }

    private fun startForegroundWithAppropriateTypes(includeProjection: Boolean) {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            var types = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            if (includeProjection && (MediaProjectionHolder.hasPendingConsent() || MediaProjectionHolder.isActive.value)) {
                types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            }
            startForeground(NOTIFICATION_ID, notification, types)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, AirDiveSessionService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_airdive_mark)
            .setContentTitle("AirDive Copilot Active")
            .setContentText("Floating HUD and click-through ink overlay are ready.")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop HUD", stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "AirDive Active Session",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps the floating Skydive-style HUD and ink overlay running."
        }
        mgr.createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_START = "com.airdive.android.START_HUD"
        const val ACTION_STOP = "com.airdive.android.STOP_HUD"
        const val ACTION_START_PROJECTION = "com.airdive.android.START_PROJECTION"

        private const val CHANNEL_ID = "airdive_session_channel"
        private const val NOTIFICATION_ID = 4201
    }
}
