package coredevices.coreapp.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.navigation.NavController
import androidx.navigation.compose.rememberNavController
import co.touchlab.kermit.Logger
import coredevices.coreapp.ui.navigation.AppNavHost
import coredevices.ring.ui.screens.settings.DefaultDestinationPromptHost
import coredevices.ui.dismissKeyboardOnTapOutside
import org.jetbrains.compose.ui.tooling.preview.Preview
import theme.AppTheme

@Composable
@Preview
fun App() {
    val navHostController = rememberNavController()
    DisposableEffect(navHostController) {
        val listener = NavController.OnDestinationChangedListener { controller, destination, arguments ->
            val route = destination.route
            Logger.d("Nav: Destination Changed to route='$route'")
        }
        navHostController.addOnDestinationChangedListener(listener)
        onDispose {
            navHostController.removeOnDestinationChangedListener(listener)
        }
    }
    AppTheme {
        val startDestination = JotRoutes.Home
        Box(Modifier.fillMaxSize().dismissKeyboardOnTapOutside()) {
            AppNavHost(navHostController, startDestination)
            SttModelUpdatePrompt()
            DefaultDestinationPromptHost()
        }
    }
}