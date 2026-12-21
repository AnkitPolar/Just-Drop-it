package com.ankitpolar.pcdrop

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper

/** Keep the process hosting the transfer worker and receiver foregrounded.
 * All state changes are dispatched on the main thread. */
class TransferService : Service() {
    companion object {
        private const val CHANNEL = "file_transfers"
        private const val ID = 23
        private var instance: TransferService? = null
        private var running = false
        private var detail = "Preparing files…"
        private var percent: Int? = null

        fun begin(context: Context) {
            if (running) return
            detail = "Preparing files…"
            percent = null
            context.startForegroundService(Intent(context, TransferService::class.java))
            running = true
        }

        internal fun update(event: TransferUpdate) {
            if (!running || !event.running) return
            detail = event.detail
            percent = event.percent
            instance?.schedule()
        }

        fun end() {
            running = false
            instance?.stopSelf()
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var queued = false
    private fun schedule() {
        if (queued) return
        queued = true
        handler.postDelayed({
            queued = false
            if (running) startForeground(ID, notification())
        }, 450)
    }

    private fun notification(): Notification {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_swap)
            .setContentTitle("Just Drop it")
            .setContentText(detail)
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, percent ?: 0, percent == null)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        instance = this
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "File transfers", NotificationManager.IMPORTANCE_LOW))
        startForeground(ID, notification())
        if (!running) stopSelf(startId)
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?) = null
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        instance = null
        super.onDestroy()
    }
}
