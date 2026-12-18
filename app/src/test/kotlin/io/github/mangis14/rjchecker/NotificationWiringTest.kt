package io.github.mangis14.rjchecker

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import io.github.mangis14.rjchecker.core.AlertKind
import io.github.mangis14.rjchecker.core.WatchAlert
import io.github.mangis14.rjchecker.core.WatchedTrip
import io.github.mangis14.rjchecker.watch.BootReceiver
import io.github.mangis14.rjchecker.watch.StopWatchReceiver
import io.github.mangis14.rjchecker.watch.WatchAlarmReceiver
import io.github.mangis14.rjchecker.watch.WatchScheduler
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/**
 * Android cast notifikacii - presne to, co predtym nefungovalo: ci upozornenie
 * ide cez vyskakovaci kanal, ci sa nastavi budik, ktory prezije uspavanie, a
 * ci funguje tlacidlo v notifikacii.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NotificationWiringTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val nm get() = context.getSystemService(NotificationManager::class.java)

    private fun trip(daysAhead: Long = 3) = WatchedTrip(
        date = LocalDate.now().plusDays(daysAhead).toString(),
        fromId = 372825000, toId = 1763018007, fromName = "Praha - hl.n.", toName = "Košice - žst.",
        routeId = "8551447269", departure = "21:45", coach = 0, seat = 0, seatClass = "C1",
    )

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @Test
    fun `uvolnene miesto ide cez kanal s vysokou dolezitostou - vyskoci`() {
        Notifier.ensureChannels(context)
        val alerts = nm.getNotificationChannel(Notifier.CHANNEL_ALERTS)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, alerts.importance)
        assertNull("stary tichy kanal sa ma zmazat", nm.getNotificationChannel("seat-changes"))
        assertEquals(Notifier.CHANNEL_ALERTS, Notifier.channelFor(AlertKind.SEATS))
        assertEquals(Notifier.CHANNEL_ALERTS, Notifier.channelFor(AlertKind.NOTICE))
    }

    @Test
    fun `upozornenie sa zobrazi s textom, akciou a otvorenim spoja`() {
        val t = trip()
        Notifier.post(context, t, WatchAlert(AlertKind.SEATS, "Relax je znova v predaji", "vozeň 5, miesto 32"))

        val shown = shadowOf(nm).allNotifications
        assertEquals(1, shown.size)
        val n = shown.single()
        assertEquals(Notifier.CHANNEL_ALERTS, n.channelId)
        assertEquals("Relax je znova v predaji", n.extras.getString("android.title"))
        assertEquals("Prestať sledovať", n.actions.single().title)
        assertEquals(R.drawable.ic_stat_seat, n.smallIcon.resId)

        val open = shadowOf(n.contentIntent).savedIntent
        assertEquals(t.id, open.getStringExtra(Notifier.EXTRA_TRIP_ID))
    }

    @Test
    fun `rozne druhy sprav sa navzajom neprepisu`() {
        val t = trip()
        Notifier.post(context, t, WatchAlert(AlertKind.SEATS, "a", "a"))
        Notifier.post(context, t, WatchAlert(AlertKind.NOTICE, "b", "b"))
        Notifier.post(context, t, WatchAlert(AlertKind.SEATS, "c", "c"))     // nahradi prvu
        assertEquals(2, shadowOf(nm).allNotifications.size)
    }

    @Test
    fun `bez povolenia sa nic nezobrazi a diagnostika to prizna`() {
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Notifier.post(context, trip(), WatchAlert(AlertKind.SEATS, "x", "y"))
        assertTrue(shadowOf(nm).allNotifications.isEmpty())
        assertFalse(SystemHealth.read(context).permission)
        assertTrue(SystemHealth.read(context).critical)
        assertFalse("skusobna notifikacia ma ohlasit neuspech", Notifier.postTest(context))
    }

    @Test
    fun `sledovanie nastavi budik, ktory zazvoni aj v uspatom telefone`() {
        TripPrefs(context).addTrip(trip())
        WatchScheduler.ensure(context)

        val alarm = checkNotNull(shadowOf(context.getSystemService(AlarmManager::class.java)).peekNextScheduledAlarm()) { "budik chyba" }
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.type)
        assertTrue("budik musi byt allow-while-idle, inak ho Doze odlozi", alarm.isAllowWhileIdle)
        // prva kontrola este nebola - budik ide hned (o minutu, poistka proti zacykleniu)
        assertTrue(alarm.triggerAtTime - System.currentTimeMillis() <= 61_000)
        assertEquals(
            WatchAlarmReceiver::class.java.name,
            shadowOf(alarm.operation).savedIntent.component?.className,
        )
    }

    @Test
    fun `sledovanie zapne aj zaloznu periodicku kontrolu`() {
        TripPrefs(context).addTrip(trip())
        WatchScheduler.ensure(context)
        val infos = WorkManager.getInstance(context).getWorkInfosForUniqueWork(WatchScheduler.PERIODIC_WORK).get()
        assertEquals(1, infos.size)
        assertEquals(WorkInfo.State.ENQUEUED, infos.single().state)
    }

    @Test
    fun `stara periodicka uloha z predoslej verzie sa po update zrusi`() {
        // v 0.2.x bezala pod menom "rjseat-watch" s workerom v inom baliku
        val wm = WorkManager.getInstance(context)
        wm.enqueueUniquePeriodicWork(
            "rjseat-watch",
            androidx.work.ExistingPeriodicWorkPolicy.KEEP,
            androidx.work.PeriodicWorkRequestBuilder<io.github.mangis14.rjchecker.watch.WatchWorker>(
                15, java.util.concurrent.TimeUnit.MINUTES,
            ).build(),
        ).result.get()
        TripPrefs(context).addTrip(trip())
        WatchScheduler.ensure(context)
        assertTrue(wm.getWorkInfosForUniqueWork("rjseat-watch").get().all { it.state == WorkInfo.State.CANCELLED })
        assertEquals(1, wm.getWorkInfosForUniqueWork(WatchScheduler.PERIODIC_WORK).get().size)
    }

    @Test
    fun `po zruseni posledneho sledovania sa budik aj kontrola vypnu`() {
        val t = trip()
        TripPrefs(context).addTrip(t)
        WatchScheduler.ensure(context)
        StopWatchReceiver().onReceive(context, Intent().putExtra(Notifier.EXTRA_TRIP_ID, t.id))

        assertTrue(TripPrefs(context).trips().isEmpty())
        assertNull(shadowOf(context.getSystemService(AlarmManager::class.java)).peekNextScheduledAlarm())
        val infos = WorkManager.getInstance(context).getWorkInfosForUniqueWork(WatchScheduler.PERIODIC_WORK).get()
        assertTrue(infos.all { it.state == WorkInfo.State.CANCELLED })
    }

    @Test
    fun `po restarte telefonu sa budik nastavi znova`() {
        TripPrefs(context).addTrip(trip())
        BootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNotNull(shadowOf(context.getSystemService(AlarmManager::class.java)).peekNextScheduledAlarm())
    }

    @Test
    fun `po neuspesnej kontrole sa neskusa kazdu minutu`() {
        val t = trip()
        val prefs = TripPrefs(context)
        prefs.addTrip(t)
        prefs.recordFailure(t.id, "Bez pripojenia")
        val at = checkNotNull(WatchScheduler.nextAlarmAtMillis(context)) { "termin chyba" }
        assertTrue("po chybe aspon 4 minuty pauza", at - System.currentTimeMillis() >= 4 * 60_000)
    }

    @Test
    fun `po uspesnej kontrole vzdialeneho spoja ide dalsia o pol hodiny`() {
        val t = trip(daysAhead = 5)
        val prefs = TripPrefs(context)
        prefs.addTrip(t)
        prefs.recordSuccess(t.id, "12 voľných")
        val at = checkNotNull(WatchScheduler.nextAlarmAtMillis(context)) { "termin chyba" }
        val minutes = (at - System.currentTimeMillis()) / 60_000
        // 30 min, alebo rano o 7:00, ked kontrola padne do tichych hodin
        assertTrue("dalsia kontrola o $minutes min", minutes in 28..(10 * 60))
    }
}
