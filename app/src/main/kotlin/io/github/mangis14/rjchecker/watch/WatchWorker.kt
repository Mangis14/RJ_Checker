package io.github.mangis14.rjchecker.watch

import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import io.github.mangis14.rjchecker.Notifier
import io.github.mangis14.rjchecker.R

/**
 * Kontrola sledovanych spojov - spusta ju budik aj zalozny periodicky WorkManager.
 *
 * Vysledok je vzdy success: opakovanie po chybe riadi budik (o par minut),
 * retry WorkManagera by len pridal dalsie, zbytocne prebudenia.
 */
class WatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        WatchChecker.runOnce(applicationContext)
        return Result.success()
    }

    /**
     * Rychla (expedited) kontrola bezi na Androide 8-11 ako foreground sluzba a
     * ta musi mat notifikaciu. Kanal ma minimalnu dolezitost - nevyskakuje.
     * Od Androidu 12 sa toto nevola.
     */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        Notifier.ensureChannels(applicationContext)
        val notification = NotificationCompat.Builder(applicationContext, Notifier.CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_seat)
            .setContentTitle("Kontrolujem sledované spoje")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .build()
        return ForegroundInfo(FOREGROUND_ID, notification)
    }

    private companion object {
        const val FOREGROUND_ID = 7001
    }
}
