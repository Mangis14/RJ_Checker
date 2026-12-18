package io.github.mangis14.rjchecker

import android.app.Application
import io.github.mangis14.rjchecker.watch.WatchScheduler

/**
 * Pri kazdom starte procesu sa skontroluju kanaly notifikacii a planovanie.
 *
 * Vynutene zastavenie appky (alebo setric baterie vyrobcu) zrusi budiky aj
 * ulohy WorkManagera - otvorenie appky ich tak vzdy obnovi.
 */
class RjSeatApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.ensureChannels(this)
        runCatching { WatchScheduler.ensure(this) }
    }
}
