package com.example.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.DownloadXApp
import com.example.MainActivity
import com.example.R
import com.example.util.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service (foregroundServiceType="dataSync") displaying active download
 * progress with Pause and Cancel actions. Handles missing POST_NOTIFICATIONS gracefully.
 */
class DownloadForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as DownloadXApp
        val coordinator = app.container.downloadCoordinator

        when (intent?.action) {
            ACTION_PAUSE_ALL -> {
                serviceScope.launch { coordinator.pauseAll() }
                return START_NOT_STICKY
            }
            ACTION_CANCEL_TASK -> {
                val id = intent.getStringExtra(EXTRA_TASK_ID)
                if (id != null) {
                    serviceScope.launch { coordinator.cancelTask(id) }
                }
                return START_NOT_STICKY
            }
            ACTION_PAUSE_TASK -> {
                val id = intent.getStringExtra(EXTRA_TASK_ID)
                if (id != null) {
                    serviceScope.launch { coordinator.pauseTask(id) }
                }
                return START_NOT_STICKY
            }
        }

        startForegroundCompat(buildNotification(title = "DownloadX", text = "Preparing download...", progress = null))

        if (observerJob == null) {
            observerJob = serviceScope.launch {
                coordinator.activeNotificationState.collectLatest { state ->
                    if (state == null) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        mgr.notify(NOTIFICATION_ID, buildNotification(state.title, state.subtitle, state.progressPercent, state.primaryTaskId))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(
        title: String,
        text: String,
        progress: Int?,
        primaryTaskId: String? = null
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DownloadForegroundService::class.java).apply {
                action = if (primaryTaskId != null) ACTION_PAUSE_TASK else ACTION_PAUSE_ALL
                if (primaryTaskId != null) putExtra(EXTRA_TASK_ID, primaryTaskId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.action_pause), pauseIntent)

        if (primaryTaskId != null) {
            val cancelIntent = PendingIntent.getService(
                this,
                2,
                Intent(this, DownloadForegroundService::class.java).apply {
                    action = ACTION_CANCEL_TASK
                    putExtra(EXTRA_TASK_ID, primaryTaskId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, getString(R.string.action_cancel), cancelIntent)
        }

        if (progress != null) {
            builder.setProgress(100, progress.coerceIn(0, 100), false)
        } else {
            builder.setProgress(100, 0, true)
        }
        return builder.build()
    }

    override fun onDestroy() {
        observerJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    data class NotificationState(
        val title: String,
        val subtitle: String,
        val progressPercent: Int?,
        val primaryTaskId: String?
    )

    companion object {
        const val CHANNEL_ID = "downloadx_active_transfers"
        const val COMPLETED_CHANNEL_ID = "downloadx_completed_transfers"
        const val NOTIFICATION_ID = 1001
        const val ACTION_PAUSE_ALL = "com.example.action.PAUSE_ALL"
        const val ACTION_PAUSE_TASK = "com.example.action.PAUSE_TASK"
        const val ACTION_CANCEL_TASK = "com.example.action.CANCEL_TASK"
        const val EXTRA_TASK_ID = "extra_task_id"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val activeChannel = NotificationChannel(
                    CHANNEL_ID,
                    "Active Downloads",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Ongoing DownloadX file transfers"
                }
                val doneChannel = NotificationChannel(
                    COMPLETED_CHANNEL_ID,
                    "Completed Downloads",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Notifications when downloads finish or fail"
                }
                mgr.createNotificationChannel(activeChannel)
                mgr.createNotificationChannel(doneChannel)
            }
        }

        fun postCompletedNotification(context: Context, taskId: String, fileName: String, sizeBytes: Long) {
            ensureChannel(context)
            runCatching {
                val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val openIntent = PendingIntent.getActivity(
                    context,
                    taskId.hashCode(),
                    Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val notification = NotificationCompat.Builder(context, COMPLETED_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_launcher_foreground)
                    .setContentTitle(fileName)
                    .setContentText("Download complete • ${Formatters.formatBytes(sizeBytes)}")
                    .setAutoCancel(true)
                    .setContentIntent(openIntent)
                    .build()
                mgr.notify(taskId.hashCode(), notification)
            }
        }

        fun startSafely(context: Context) {
            runCatching {
                val intent = Intent(context, DownloadForegroundService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }
    }
}
