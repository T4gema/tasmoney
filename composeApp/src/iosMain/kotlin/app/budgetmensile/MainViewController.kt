package app.budgetmensile

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.window.ComposeUIViewController
import app.budgetmensile.ui.App
import app.budgetmensile.ui.BudgetState
import app.budgetmensile.ui.BudgetTheme
import app.budgetmensile.ui.Screen
import app.budgetmensile.ui.ThemeMode
import app.budgetmensile.ui.isDark
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIViewController

private val repository by lazy { BudgetRepository(createDatabase(createIosDriver())) }
private val state by lazy { BudgetState(repository, IosPlatform()) }

@OptIn(ExperimentalComposeUiApi::class)
@Suppress("FunctionName", "unused") // Chiamata da Swift
fun MainViewController(): UIViewController {
    lateinit var controller: UIViewController
    controller = ComposeUIViewController {
        val scope = rememberCoroutineScope()
        val files = remember { IosFileActions(state, repository, scope) { controller } }
        // Il giorno, i dati e i prezzi possono essere cambiati mentre l'app era in secondo piano.
        DisposableEffect(Unit) {
            val observer = NSNotificationCenter.defaultCenter.addObserverForName(
                UIApplicationDidBecomeActiveNotification, null, NSOperationQueue.mainQueue,
            ) {
                state.refresh()
                scope.launch { state.updateQuotes(now = false) }
            }
            onDispose { NSNotificationCenter.defaultCenter.removeObserver(observer) }
        }
        // Tastiera, finestre di sistema e barra di stato seguono il tema scelto nell'app.
        LaunchedEffect(state.themeMode) {
            controller.overrideUserInterfaceStyle = when (state.themeMode) {
                ThemeMode.System -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
                ThemeMode.Light -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
                ThemeMode.Dark -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
            }
        }
        BackHandler(enabled = state.screen != Screen.Home) { state.back() }
        BudgetTheme(isDark(state.themeMode), state.look) { App(state, files.actions) }
    }
    return controller
}
