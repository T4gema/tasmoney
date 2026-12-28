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
import app.budgetmensile.ui.ThemeMode
import app.budgetmensile.ui.isDark
import androidx.compose.runtime.remember
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.launch
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNotificationName
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationWillEnterForegroundNotification
import platform.UIKit.UIColor
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIView
import platform.UIKit.UIViewController
import platform.UIKit.systemBackgroundColor

private val repository by lazy { BudgetRepository(createDatabase(createIosDriver())) }
private val state by lazy { BudgetState(repository, IosPlatform()) }

@OptIn(ExperimentalComposeUiApi::class, ExperimentalForeignApi::class)
@Suppress("FunctionName", "unused") // Chiamata da Swift
fun MainViewController(): UIViewController {
    lateinit var controller: UIViewController
    controller = ComposeUIViewController {
        val scope = rememberCoroutineScope()
        val files = remember { IosFileActions(state, repository, scope) { controller } }
        // Il giorno, i dati e i prezzi possono essere cambiati mentre l'app era in secondo piano.
        DisposableEffect(Unit) {
            val center = NSNotificationCenter.defaultCenter
            fun on(event: NSNotificationName, action: () -> Unit) =
                center.addObserverForName(event, null, NSOperationQueue.mainQueue) { action() }
            // Copre gli importi mentre iOS fotografa la schermata per l'elenco delle app.
            var cover: UIView? = null
            val observers = listOf(
                on(UIApplicationDidBecomeActiveNotification) {
                    cover?.removeFromSuperview()
                    cover = null
                    state.refresh()
                    scope.launch { state.updateQuotes(now = false) }
                },
                on(UIApplicationDidEnterBackgroundNotification) {
                    state.left()
                    val window = controller.view.window
                    if (state.lockActive && window != null && cover == null) {
                        cover = UIView(window.bounds).apply { backgroundColor = UIColor.systemBackgroundColor }.also(window::addSubview)
                    }
                },
                on(UIApplicationWillEnterForegroundNotification) { state.returned() },
            )
            onDispose { observers.forEach(center::removeObserver) }
        }
        // Tastiera, finestre di sistema e barra di stato seguono il tema scelto nell'app.
        LaunchedEffect(state.themeMode) {
            controller.overrideUserInterfaceStyle = when (state.themeMode) {
                ThemeMode.System -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
                ThemeMode.Light -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
                ThemeMode.Dark -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
            }
        }
        BackHandler(enabled = state.canGoBack) { state.back() }
        BudgetTheme(isDark(state.themeMode), state.look) { App(state, files.actions) }
    }
    return controller
}
