package io.github.mangis14.rjchecker.watch

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.mangis14.rjchecker.Notifier
import io.github.mangis14.rjchecker.TripPrefs

/** Zazvonil budik - spoj je na rade, spusti kontrolu. */
class WatchAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WatchScheduler.checkNow(context)
    }
}

/**
 * Po restarte telefonu, update appky alebo zmene povolenia presnych budikov
 * treba budik nastavit znova - system ich v tych pripadoch zahodi.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WatchScheduler.ensure(context)
    }
}

/** Tlacidlo "Prestať sledovať" priamo v notifikacii - netreba otvarat appku. */
class StopWatchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val tripId = intent.getStringExtra(Notifier.EXTRA_TRIP_ID) ?: return
        TripPrefs(context).removeTrip(tripId)
        Notifier.cancelFor(context, tripId)
        WatchScheduler.ensure(context)
    }
}
