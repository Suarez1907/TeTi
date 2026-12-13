package com.teti.iptv.worker

import android.Manifest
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
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.teti.iptv.MainActivity
import com.teti.iptv.R
import java.util.concurrent.TimeUnit

/** EPG hatırlatıcısı: program başlamadan [LEAD_MS] önce bildirim gösterir. */
class ReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val title = inputData.getString(KEY_TITLE) ?: return Result.success()
        val channel = inputData.getString(KEY_CHANNEL).orEmpty()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return Result.success()
        }
        ensureChannel(applicationContext)
        val open =
            PendingIntent.getActivity(
                applicationContext,
                0,
                Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val notification =
            NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(title)
                .setContentText("$channel • 5 dakika içinde başlıyor")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        runCatching { NotificationManagerCompat.from(applicationContext).notify(id.hashCode(), notification) }
        return Result.success()
    }

    companion object {
        private const val CHANNEL_ID = "epg_reminders"
        private const val KEY_TITLE = "title"
        private const val KEY_CHANNEL = "channel"
        const val LEAD_MS = 5 * 60 * 1000L

        fun schedule(
            context: Context,
            key: String,
            programTitle: String,
            channelName: String,
            startMs: Long,
        ) {
            val delay = (startMs - LEAD_MS - System.currentTimeMillis()).coerceAtLeast(0L)
            val request =
                OneTimeWorkRequestBuilder<ReminderWorker>()
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .setInputData(workDataOf(KEY_TITLE to programTitle, KEY_CHANNEL to channelName))
                    .addTag(TAG)
                    .build()
            WorkManager.getInstance(context).enqueueUniqueWork("reminder-$key", ExistingWorkPolicy.REPLACE, request)
        }

        const val TAG = "epg-reminder"

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Program hatırlatıcıları", NotificationManager.IMPORTANCE_DEFAULT))
            }
        }
    }
}
