package io.github.mangis14.rjchecker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.mangis14.rjchecker.core.AlertKind
import io.github.mangis14.rjchecker.core.WatchAlert
import io.github.mangis14.rjchecker.core.WatchedTrip
import io.github.mangis14.rjchecker.watch.StopWatchReceiver

/**
 * Notifikacie appky.
 *
 * Tri kanaly s roznou dolezitostou. Uvolnene miesto a vyluka idu cez kanal
 * s VYSOKOU dolezitostou - Android ich ukaze ako vyskakovacie (heads-up) so
 * zvukom. Povodny kanal mal len beznu dolezitost, takze upozornenie len ticho
 * pribudlo v liste a lahko sa prehliadlo. Dolezitost kanala sa po vytvoreni
 * neda zmenit, preto maju nove kanaly nove ID a stary sa zmaze.
 */
object Notifier {

    /** Uvolnene miesta a vyluky - vyskakovacie so zvukom. */
    const val CHANNEL_ALERTS = "alerts-v2"

    /** Cena a potvrdenie zapnutia - bez vyskakovania. */
    const val CHANNEL_INFO = "info-v2"

    /** Bezaca kontrola na Androide 8-11 (foreground sluzba) - neviditelna. */
    const val CHANNEL_SERVICE = "service-v2"

    private const val LEGACY_CHANNEL = "seat-changes"

    const val EXTRA_TRIP_ID = "rjseat.tripId"

    private const val GROUP = "rjseat.watch"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.deleteNotificationChannel(LEGACY_CHANNEL)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, "Uvoľnené miesta a výluky", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Keď sa vedľa teba alebo v sledovanej triede uvoľní miesto, alebo pribudne výluka."
                enableVibration(true)
                enableLights(true)
                lightColor = Color.YELLOW
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_INFO, "Ceny a potvrdenia", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Pokles ceny, akciová cena a potvrdenie, že sledovanie beží."
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_SERVICE, "Kontrola na pozadí", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Krátko viditeľné počas kontroly na starších Androidoch."
                setShowBadge(false)
            },
        )
    }

    fun channelFor(kind: AlertKind): String = when (kind) {
        AlertKind.SEATS, AlertKind.NOTICE -> CHANNEL_ALERTS
        AlertKind.PRICE, AlertKind.STARTED -> CHANNEL_INFO
    }

    /** Ma appka povolenie notifikacie zobrazit? */
    fun permissionGranted(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun notificationsEnabled(context: Context): Boolean =
        permissionGranted(context) && NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Vyskakuje kanal s upozorneniami? Pouzivatel mu mohol v nastaveniach znizit dolezitost. */
    fun alertsPopUp(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        val channel = context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(CHANNEL_ALERTS) ?: return true      // vytvori sa pri prvom pouziti
        return channel.importance >= NotificationManager.IMPORTANCE_HIGH
    }

    /** Stabilne ID: kazdy spoj a druh spravy ma vlastne, aby sa navzajom neprepisovali. */
    fun notificationId(tripId: String, kind: AlertKind): Int = (tripId + "#" + kind.name).hashCode()

    private fun openIntent(context: Context, tripId: String?, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            tripId?.let { putExtra(EXTRA_TRIP_ID, it) }
        }
        return PendingIntent.getActivity(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Zobrazi upozornenie zo sledovania. Bez povolenia ticho nic. */
    fun post(context: Context, trip: WatchedTrip, alert: WatchAlert) {
        ensureChannels(context)
        if (!notificationsEnabled(context)) return
        val id = notificationId(trip.id, alert.kind)
        val stop = PendingIntent.getBroadcast(
            context, id,
            Intent(context, StopWatchReceiver::class.java).putExtra(EXTRA_TRIP_ID, trip.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val urgent = channelFor(alert.kind) == CHANNEL_ALERTS
        val notification = NotificationCompat.Builder(context, channelFor(alert.kind))
            .setSmallIcon(R.drawable.ic_stat_seat)
            .setColor(0xFFE0B800.toInt())
            .setContentTitle(alert.title)
            .setContentText(alert.text)
            .setSubText("${trip.departure} ${trip.fromName} → ${trip.toName}")
            .setStyle(NotificationCompat.BigTextStyle().bigText(alert.text))
            .setContentIntent(openIntent(context, trip.id, id))
            .addAction(0, "Prestať sledovať", stop)
            .setAutoCancel(true)
            .setGroup(GROUP)
            .setCategory(if (urgent) NotificationCompat.CATEGORY_EVENT else NotificationCompat.CATEGORY_STATUS)
            // pre Android 7 a starsi, kde dolezitost urcuje priorita, nie kanal
            .setPriority(if (urgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setDefaults(if (urgent) NotificationCompat.DEFAULT_ALL else 0)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .build()
        @Suppress("MissingPermission")          // overene v notificationsEnabled
        NotificationManagerCompat.from(context).notify(id, notification)
    }

    /** Skusobna notifikacia - overi povolenie, kanal aj vyskakovanie naraz. */
    fun postTest(context: Context): Boolean {
        ensureChannels(context)
        if (!notificationsEnabled(context)) return false
        val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_seat)
            .setColor(0xFFE0B800.toInt())
            .setContentTitle("Notifikácie fungujú")
            .setContentText("Takto ti dám vedieť, keď sa uvoľní miesto.")
            .setContentIntent(openIntent(context, null, TEST_ID))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(TEST_ID, notification)
        return true
    }

    /** Zrusi vsetky notifikacie daneho spoja - po zruseni sledovania. */
    fun cancelFor(context: Context, tripId: String) {
        val manager = NotificationManagerCompat.from(context)
        AlertKind.entries.forEach { manager.cancel(notificationId(tripId, it)) }
    }

    private const val TEST_ID = 4242
}
