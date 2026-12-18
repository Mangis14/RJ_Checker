package io.github.mangis14.rjchecker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Koren UI: vyber obrazovky podla kroku, spolocne dialogy a spravy dole.
 *
 * @param requestNotificationPermission `true` = pouzivatel klepol na "Opraviť"
 *   a pri odmietnuti sa maju otvorit nastavenia; `false` = ziadost po zapnuti
 *   sledovania, odmietnutie sa len ukaze v banneri
 */
@Composable
fun AppRoot(state: UiState, actions: UiActions, requestNotificationPermission: (fromSettings: Boolean) -> Unit) {
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.snack) {
        val message = state.snack ?: return@LaunchedEffect
        actions.dismissSnack()
        snackbar.showSnackbar(message)
    }
    LaunchedEffect(state.askNotificationPermission) {
        if (state.askNotificationPermission) {
            actions.notificationPermissionAsked()
            requestNotificationPermission(false)
        }
    }

    // systemove "spat" vracia o krok; na uvodnej obrazovke zavrie appku
    BackHandler(enabled = state.step != Step.HOME) { actions.back() }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AnimatedContent(
            targetState = state.step,
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                val dir = if (forward) 1 else -1
                (slideInHorizontally(tween(220)) { it / 6 * dir } + fadeIn(tween(220)))
                    .togetherWith(slideOutHorizontally(tween(180)) { -it / 6 * dir } + fadeOut(tween(160)))
            },
            label = "screen",
        ) { step ->
            when (step) {
                Step.HOME -> HomeScreen(state, actions)
                Step.TRAINS -> TrainsScreen(state, actions)
                Step.SEATS -> SeatsScreen(state, actions)
                Step.RESULT -> ResultScreen(state, actions)
                Step.CLASS -> ClassScreen(state, actions)
                Step.SETTINGS -> SettingsScreen(state, actions) { requestNotificationPermission(true) }
            }
        }

        // chyba na uvodnej obrazovke (napr. stanice sa nenacitali) - ostatne ju ukazuju samy
        if (state.step == Step.HOME && state.error != null) {
            Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(ScreenPadding)) {
                ErrorBanner(state.error, actions)
            }
        }

        SnackbarHost(
            snackbar,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp),
        ) { data ->
            Snackbar(
                containerColor = RjInk,
                contentColor = androidx.compose.ui.graphics.Color.White,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.padding(horizontal = ScreenPadding),
            ) { Text(data.visuals.message) }
        }
    }

    ClassInfoDialog(state, actions)
}
