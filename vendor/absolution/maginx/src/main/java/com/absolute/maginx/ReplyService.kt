package com.absolute.maginx

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Keeps MAGIN X alive while it is writing a reply, so minimising the app (or locking the screen) no longer
 * cuts the answer off: a foreground "MAGIN X is replying…" notification plus a short CPU wake lock.
 * Stopped as soon as the reply is done; a "Reply ready" notification follows if the app is in the background.
 */
class ReplyService : Service() {
    private var lock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = note(this, "MAGIN X is replying…", intent?.getStringExtra(EXTRA_TITLE) ?: "Your answer keeps coming in the background.", true)
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID_WORK, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(ID_WORK, n)
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        if (wantStop) {
            finish()
            return START_NOT_STICKY
        }
        if (lock == null) {
            lock = runCatching {
                (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "maginx:reply").apply {
                    setReferenceCounted(false)
                    acquire(10 * 60_000L)
                }
            }.getOrNull()
        }
        return START_NOT_STICKY
    }

    /** Android 15+: the system's daily limit for this kind of service was reached. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        finish()
    }

    private fun finish() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        running = false
        lock?.let { if (it.isHeld) runCatching { it.release() } }
        lock = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "maginx_replies"
        private const val ID_WORK = 7101
        private const val ID_READY = 7102
        private const val EXTRA_TITLE = "title"

        @Volatile private var running = false
        @Volatile private var wantStop = false

        private fun channel(ctx: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "Replies", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows while MAGIN X finishes an answer in the background"
                    setShowBadge(false)
                })
            }
        }

        private fun note(ctx: Context, title: String, text: String, ongoing: Boolean): Notification {
            channel(ctx)
            val open = PendingIntent.getActivity(
                ctx, 0,
                Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            return NotificationCompat.Builder(ctx, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setOngoing(ongoing)
                .setAutoCancel(!ongoing)
                .setOnlyAlertOnce(true)
                .setPriority(if (ongoing) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_DEFAULT)
                .build()
        }

        fun start(ctx: Context, title: String) {
            wantStop = false
            runCatching {
                ContextCompat.startForegroundService(ctx, Intent(ctx, ReplyService::class.java).putExtra(EXTRA_TITLE, title))
            }
            runCatching { ctx.getSystemService(NotificationManager::class.java)?.cancel(ID_READY) }
        }

        /** Safe to call any time: if the service hasn't started yet it stops itself right after it does. */
        fun stop(ctx: Context) {
            wantStop = true
            if (running) runCatching { ctx.stopService(Intent(ctx, ReplyService::class.java)) }
        }

        /** "Reply ready" when the answer finished while MAGIN X was minimised. */
        fun ready(ctx: Context, preview: String) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            runCatching {
                ctx.getSystemService(NotificationManager::class.java)?.notify(
                    ID_READY, note(ctx, "Your reply is ready", preview.replace(Regex("[*_#`>]"), "").trim().take(160).ifBlank { "Tap to read it." }, false)
                )
            }
        }
    }
}
