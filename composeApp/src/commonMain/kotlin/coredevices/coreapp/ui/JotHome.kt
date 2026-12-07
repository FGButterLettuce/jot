package coredevices.coreapp.ui

import CoreNav
import CoreRoute
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import coredevices.pebble.ui.TopBarParams
import coredevices.ring.ui.screens.IndexScreen
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

object JotRoutes {
    /** The app's only top-level screen: the Index feed. */
    @Serializable
    data object Home : CoreRoute
}

/**
 * Root screen for Jot. Hosts the Index feed directly, with no watch chrome or bottom nav.
 * Index renders its own header, so the top-bar hooks only need to exist, not draw anything.
 */
@Composable
fun JotHome(coreNav: CoreNav) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val topBarParams = remember {
        TopBarParams(
            searchAvailable = {},
            actions = {},
            title = {},
            overrideGoBack = MutableSharedFlow(),
            showSnackbar = { message -> scope.launch { snackbarHostState.showSnackbar(message) } },
            scrollToTop = MutableSharedFlow(),
        )
    }
    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) {
        Box(Modifier.fillMaxSize()) {
            IndexScreen(coreNav, topBarParams)
        }
    }
}
