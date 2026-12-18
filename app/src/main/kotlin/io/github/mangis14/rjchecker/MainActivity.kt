package io.github.mangis14.rjchecker

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import io.github.mangis14.rjchecker.ui.AppRoot
import io.github.mangis14.rjchecker.ui.RjSeatTheme
import io.github.mangis14.rjchecker.ui.openSettings

class MainActivity : ComponentActivity() {

    private val vm: SeatViewModel by viewModels()

    /** Po odmietnuti otvorit nastavenia - len ked o to pouzivatel vyslovene poziadal. */
    private var openSettingsOnDeny = false

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.refreshHealth()
        // system dialog uz nemusi zobrazit (dvakrat odmietnute) - vtedy jedine nastavenia
        if (openSettingsOnDeny && !Notifier.notificationsEnabled(this)) {
            openSettings(SystemHealth.notificationSettings(this))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // pri otoceni obrazovky sa ten isty intent nesmie spracovat znova
        if (savedInstanceState == null) handleNotificationIntent(intent)
        setContent {
            RjSeatTheme {
                val state by vm.state.collectAsState()
                AppRoot(state, vm, ::requestNotifications)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // pouzivatel sa mohol vratit z nastaveni - stav povoleni sa mohol zmenit
        vm.refreshHealth()
        vm.refreshWatched()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        val tripId = intent?.getStringExtra(Notifier.EXTRA_TRIP_ID) ?: return
        intent.removeExtra(Notifier.EXTRA_TRIP_ID)
        vm.openWatched(tripId)
    }

    private fun requestNotifications(fromSettings: Boolean) {
        openSettingsOnDeny = fromSettings
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !Notifier.permissionGranted(this)) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (fromSettings) {
            // povolenie je, ale notifikacie su vypnute v nastaveniach appky
            openSettings(SystemHealth.notificationSettings(this))
        }
    }
}
