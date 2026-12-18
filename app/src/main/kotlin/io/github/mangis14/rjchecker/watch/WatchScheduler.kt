package io.github.mangis14.rjchecker.watch

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import io.github.mangis14.rjchecker.TripPrefs
import io.github.mangis14.rjchecker.core.WatchSchedule
import io.github.mangis14.rjchecker.departureEpochMinutes
import io.github.mangis14.rjchecker.nowEpochMinutes
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Planovanie kontrol na pozadi.
 *
 * Dva nezavisle mechanizmy, lebo ani jeden sam nestaci:
 *
 *  - BUDIK (AlarmManager, "allow while idle") je hlavny. Prezije uspavanie
 *    telefonu (Doze) a zazvoni presne vtedy, ked je spoj na rade. Po kazdej
 *    kontrole sa nastavi dalsi.
 *  - WORKMANAGER s periodou 15 minut je zaloha - keby budik system zrusil
 *    (vynutene zastavenie appky, agresivny setric baterie vyrobcu).
 *
 * Samotna kontrola bezi vzdy ako WorkManager uloha, takze obe cesty koncia
 * v tom istom kode a zamok v [WatchChecker] zabrani dvojitej kontrole.
 */
object WatchScheduler {

    /**
     * Nove meno, lebo stara uloha "rjseat-watch" ma v databaze WorkManagera
     * zapisanu triedu workera z povodneho balika - po presune by sa uz nedala
     * vytvorit a s KEEP by tam rozbita ostala navzdy. Stara sa preto rusi.
     */
    const val PERIODIC_WORK = "rjseat-watch-v2"
    private const val LEGACY_PERIODIC_WORK = "rjseat-watch"

    /** UI sleduje stav tejto ulohy a po jej dobehnuti obnovi zoznam sledovanych. */
    const val NOW_WORK = "rjseat-check-now"

    /** Po neuspesnej kontrole (bez siete) skusit znova az po tejto dobe - setri bateriu. */
    private const val RETRY_MINUTES = 5L

    /** Budik nikdy blizsie ako toto - poistka proti zacykleniu. */
    private const val MIN_ALARM_DELAY_MS = 60_000L

    private val network = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    /** Zapne vsetko, co treba pre aktualne sledovane spoje; bez spojov vsetko vypne. */
    fun ensure(context: Context) {
        val app = context.applicationContext
        WorkManager.getInstance(app).cancelUniqueWork(LEGACY_PERIODIC_WORK)
        if (TripPrefs(app).trips().isEmpty()) {
            cancelAll(app)
            return
        }
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            // KEEP: otvorenie appky nesmie posuvat periodu - inak by sa pri
            // castom otvarani zalohova kontrola nikdy nedostala na rad
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<WatchWorker>(15, TimeUnit.MINUTES)
                .setConstraints(network)
                .build(),
        )
        scheduleNextAlarm(app)
    }

    /**
     * Kontrola hned - po zapnuti sledovania (potvrdenie, ze to bezi) a ked
     * zazvoni budik. Expedited = Android ju pusti aj v Doze a co najskor.
     */
    fun checkNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<WatchWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(network)
            .build()
        // KEEP: ked uz jedna kontrola caka alebo bezi, druha by nepriniesla nic -
        // na konci kazdej sa aj tak nastavi budik na najblizsi termin
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(NOW_WORK, ExistingWorkPolicy.KEEP, request)
    }

    fun cancelAll(context: Context) {
        val app = context.applicationContext
        WorkManager.getInstance(app).cancelUniqueWork(PERIODIC_WORK)
        WorkManager.getInstance(app).cancelUniqueWork(NOW_WORK)
        alarmManager(app).cancel(alarmIntent(app))
    }

    /**
     * Najblizsi termin kontroly zo vsetkych sledovanych spojov, v ms od epochy.
     * Null = nie je co kontrolovat.
     */
    fun nextAlarmAtMillis(context: Context): Long? {
        val prefs = TripPrefs(context)
        val now = nowEpochMinutes()
        val zone = ZoneId.systemDefault()
        val due = prefs.trips().mapNotNull { trip ->
            val status = prefs.status(trip.id)
            var d = WatchSchedule.nextDueMinutes(now, trip.departureEpochMinutes(), status.lastCheckMinutes, zone)
                ?: return@mapNotNull null
            // posledny pokus zlyhal (bez siete) - neskusat kazdu minutu
            val attempt = status.lastAttemptMinutes
            if (status.error != null && attempt != null) d = maxOf(d, attempt + RETRY_MINUTES)
            d
        }.minOrNull() ?: return null
        return maxOf(due * 60_000, System.currentTimeMillis() + MIN_ALARM_DELAY_MS)
    }

    fun scheduleNextAlarm(context: Context) {
        val app = context.applicationContext
        val manager = alarmManager(app)
        val pending = alarmIntent(app)
        val at = nextAlarmAtMillis(app)
        if (at == null) {
            manager.cancel(pending)
            return
        }
        if (canUseExactAlarms(app)) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        } else {
            // bez presnych budikov Android termin mierne posunie, ale aj tak zazvoni v Doze
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }

    fun canUseExactAlarms(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager(context).canScheduleExactAlarms()

    private fun alarmManager(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, WatchAlarmReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
