package app.budgetmensile.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withResumed
import app.budgetmensile.Mood

/** Azioni che aprono una finestra di sistema, diversa su ogni piattaforma. */
class FileActions(
    val updateQuotes: () -> Unit = {},
    val exportCsv: () -> Unit = {},
    val saveBackup: () -> Unit = {},
    val openBackup: () -> Unit = {},
    val addWidget: () -> Unit = {},
    val openNotificationAccess: () -> Unit = {},
    val pickScreenshot: () -> Unit = {},
    val openSheet: () -> Unit = {},
    /** L'estratto conto della banca, in CSV o .xlsx. */
    val openStatement: () -> Unit = {},
    /** Impronta, volto o codice del telefono, con il motivo da mostrare. Chiama solo se riesce. */
    val authenticate: (reason: String, onSuccess: () -> Unit) -> Unit = { _, _ -> },
)

@Composable
fun App(state: BudgetState, files: FileActions) =
    CompositionLocalProvider(LocalStrings provides state.strings, LocalMoney provides state.shownMoney) {
        // Bloccata, la schermata non esiste proprio: nulla da intravedere né da leggere con altre app.
        val saved = rememberSaveableStateHolder()
        when {
            state.locked -> LockScreen(state, files)
            state.guidePage != null -> Guide(state, files)
            else -> saved.SaveableStateProvider("app") { Content(state, files) }
        }
        if (state.explainNotifications && !state.locked) {
            Confirm(t.readNotifications, t.readNotificationsText, t.goOn, { state.explainNotifications = false }) {
                state.explainNotifications = false
                files.openNotificationAccess()
            }
        }
    }

@Composable
private fun LockScreen(state: BudgetState, files: FileActions) = Surface(Modifier.fillMaxSize()) {
    val reason = t.unlock
    fun ask() = files.authenticate(reason, state::unlock)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state.returns) { lifecycle.withResumed { ask() } }
    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        if (state.mascot) Mascot(Mood.Asleep, Modifier.size(180.dp), hiding = false)
        else Icon(Icons.Default.Lock, null, Modifier.size(64.dp))
        Text(t.appLocked, Modifier.padding(vertical = 24.dp), style = MaterialTheme.typography.titleLarge)
        Button(onClick = ::ask) { Text(t.unlock) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Content(state: BudgetState, files: FileActions) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            state.message = null
        }
    }
    val screen = state.screen
    val detail = (screen as? Screen.Detail)?.let { s -> state.closed.find { it.period.id == s.periodId } }
    val account = (screen as? Screen.Account)?.let { s -> state.accounts.find { it.id == s.id } }
    // Conto appena eliminato.
    if (screen is Screen.Account && account == null) LaunchedEffect(screen) { state.screen = Screen.Accounts }
    val position = (screen as? Screen.Holding)?.let { s -> state.positions.find { it.id == s.id } }
    if (screen is Screen.Holding && position == null) LaunchedEffect(screen) { state.screen = Screen.Worth }
    val tab = screen == Screen.Worth || screen == Screen.Home || screen == Screen.Accounts || screen == Screen.History
    var addButton by remember { mutableStateOf(Rect.Zero) }
    // Tornando dall'elenco delle app si ritrova il punto in cui si era.
    val settingsScroll = key(screen == Screen.Settings || screen == Screen.PaymentApps) { rememberScrollState() }
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        text = when (screen) {
                            Screen.Home -> t.home
                            Screen.Accounts -> t.accounts
                            is Screen.Account -> account?.name.orEmpty()
                            Screen.Worth -> t.worth
                            is Screen.Holding -> position?.name.orEmpty()
                            Screen.Charts -> t.charts
                            Screen.History -> t.history
                            Screen.Bills -> t.bills
                            Screen.Expenses -> t.expenses
                            Screen.Inbox -> t.inbox
                            is Screen.Detail -> detail?.let { t.period(it.period) }.orEmpty()
                            Screen.Settings -> t.settings
                            Screen.PaymentApps -> t.paymentApps
                        },
                    )
                },
                navigationIcon = {
                    if (tab) InboxButton(state)
                    else IconButton(onClick = state::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t.back) }
                },
                actions = {
                    if (position != null) {
                        IconButton(onClick = { state.sheet = Sheet.EditHolding(position) }) {
                            Icon(Icons.Default.Edit, t.editHolding)
                        }
                    }
                    if (account != null) {
                        IconButton(onClick = { state.sheet = Sheet.EditAccount(account) }) {
                            Icon(Icons.Default.Edit, t.editAccount)
                        }
                    }
                    if (screen != Screen.Settings && screen != Screen.PaymentApps) {
                        EyeButton(state)
                        IconButton(onClick = { state.visit(Screen.Settings) }) { Icon(Icons.Default.Settings, t.settings) }
                    }
                },
            )
        },
        bottomBar = { if (tab) Tabs(state) },
        floatingActionButton = {
            val bills = screen == Screen.Bills
            if (bills || (screen == Screen.Home || screen == Screen.Expenses) && state.open != null) {
                ExtendedFloatingActionButton(
                    elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
                    onClick = { if (bills) state.sheet = Sheet.NewBill else state.adding = true },
                    modifier = Modifier.onGloballyPositioned { addButton = it.boundsInRoot() }.alpha(if (state.adding) 0f else 1f),
                    icon = { Icon(Icons.Default.Add, if (bills) t.newBill else t.addExpense) },
                    text = { Text(if (bills) t.newBill else t.expense) },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 640.dp)) {
                when (screen) {
                    Screen.Home -> HomeScreen(state)
                    Screen.Accounts -> AccountsScreen(state)
                    is Screen.Account -> account?.let { AccountScreen(it, state, files) }
                    Screen.Worth -> WorthScreen(state, files)
                    is Screen.Holding -> position?.let { HoldingScreen(it, state) }
                    Screen.Charts -> ChartsScreen(state)
                    Screen.History -> HistoryScreen(state)
                    is Screen.Detail -> detail?.let { DetailScreen(it, state) }
                    Screen.Bills -> BillsScreen(state)
                    Screen.Expenses -> ExpensesScreen(state)
                    Screen.Inbox -> InboxScreen(state)
                    Screen.Settings -> SettingsScreen(state, files, settingsScroll)
                    Screen.PaymentApps -> PaymentAppsScreen(state)
                }
            }
        }
    }
    if (state.adding) AddMenu(state, files, addButton)
    state.sheet?.let { BudgetSheet(it, state, files) }
    state.pendingRestore?.let { backup ->
        Confirm(
            t.restoreTitle, t.restoreText(backup.periods.size, backup.expenses.size), t.replace,
            { state.pendingRestore = null }, state::confirmRestore,
        )
    }
    // Anche quando si aggiunge uno strumento o si riaccendono i prezzi automatici.
    LaunchedEffect(state.quotedIsins) { state.updateQuotes(now = false) }
    // Solo con la schermata davanti agli occhi: in secondo piano l'app non scarica nulla.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (screen == Screen.Worth || screen is Screen.Holding) LaunchedEffect(lifecycle, state.quotedIsins) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { state.followPrices() }
    }
    state.pendingSheet?.let { (_, result) ->
        Confirm(t.sheetTitle, t.sheetText(result), t.importAction, { state.pendingSheet = null }, state::confirmSheet)
    }
}

@Composable
internal fun Confirm(title: String, text: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    modifier = Modifier.dialogBorder(),
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = { TextButton(onClick = onConfirm) { Text(action) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(t.cancel) } },
)

/** L'occhiolino: chiuso, gli importi già inseriti non si leggono. */
@Composable
internal fun EyeButton(state: BudgetState, modifier: Modifier = Modifier) = EyeButton(state.hideAmounts, modifier, state::toggleAmounts)

@Composable
internal fun EyeButton(hidden: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) = IconButton(onClick, modifier) {
    Icon(if (hidden) EyeClosedIcon else EyeIcon, if (hidden) t.showAmounts else t.hideAmounts)
}

/** La busta dei pagamenti da confermare, con quanti sono. */
@Composable
private fun InboxButton(state: BudgetState) {
    val count = state.pending.size
    IconButton(onClick = { state.visit(Screen.Inbox) }) {
        BadgedBox(badge = { if (count > 0) Badge(Modifier.clearAndSetSemantics { }) { Text(if (count > 99) "99+" else "$count") } }) {
            Icon(Icons.Default.Email, if (count > 0) t.inboxCount(count) else t.inbox)
        }
    }
}

@Composable
private fun Tabs(state: BudgetState) = Column {
    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
    NavigationBar {
        listOf(
            Triple(Screen.Home, t.home, Icons.Default.Home),
            Triple(Screen.Accounts, t.accounts, BankIcon),
            Triple(Screen.Worth, t.worth, ChartIcon),
            Triple(Screen.History, t.history, Icons.AutoMirrored.Filled.List),
        ).forEach { (screen, label, icon) ->
            NavigationBarItem(
                selected = state.screen == screen,
                onClick = { state.screen = screen },
                icon = { Icon(icon, null) },
                label = { Text(label) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                    indicatorColor = MaterialTheme.colorScheme.primary,
                ),
            )
        }
    }
}

internal fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
    .addPath(addPathNodes(path), fill = SolidColor(Color.Black)).build()

private val EyeIcon = icon(
    "Eye",
    "M12 4.5C7 4.5 2.73 7.61 1 12c1.73 4.39 6 7.5 11 7.5s9.27-3.11 11-7.5c-1.73-4.39-6-7.5-11-7.5zM12 17c-2.76 0-5-2.24-5-5s2.24-5 " +
        "5-5 5 2.24 5 5-2.24 5-5 5zM12 9c-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3-1.34-3-3-3z",
)
private val EyeClosedIcon = icon(
    "EyeClosed",
    "M12 7c2.76 0 5 2.24 5 5 0 .65-.13 1.26-.36 1.83l2.92 2.92c1.51-1.26 2.7-2.89 3.43-4.75-1.73-4.39-6-7.5-11-7.5-1.4 0-2.74.25-3.98.7" +
        "l2.16 2.16C10.74 7.13 11.35 7 12 7zM2 4.27l2.28 2.28.46.46C3.08 8.3 1.78 10.02 1 12c1.73 4.39 6 7.5 11 7.5 1.55 0 3.03-.3 " +
        "4.38-.84l.42.42L19.73 22 21 20.73 3.27 3 2 4.27zM7.53 9.8l1.55 1.55c-.05.21-.08.43-.08.65 0 1.66 1.34 3 3 3 .22 0 .44-.03 " +
        ".65-.08l1.55 1.55c-.67.33-1.41.53-2.2.53-2.76 0-5-2.24-5-5 0-.79.2-1.53.53-2.2zM11.84 9.02l3.15 3.15.02-.16c0-1.66-1.34-3-3-3l-.17.01z",
)
private val ChartIcon = icon("Chart", "M3 13h4v8H3zM10 8h4v13h-4zM17 3h4v18h-4z")
private val BankIcon = icon(
    "Bank",
    "M12 2 2 7v3h20V7zM4 12h3v6H4zM10.500 12h3v6h-3zM17 12h3v6h-3zM2 20h20v2H2z",
)

/** Su fondo nero i dialoghi non avrebbero contorno. */
@Composable
private fun Modifier.dialogBorder() =
    border(1.5.dp, MaterialTheme.colorScheme.onSurface, MaterialTheme.shapes.extraLarge)

/** Una voce che si accende e si spegne toccandola ovunque. */
@Composable
internal fun SwitchItem(
    title: String, hint: String?, checked: Boolean, enabled: Boolean = true, transparent: Boolean = false, onChange: (Boolean) -> Unit,
) = ListItem(
    supportingContent = hint?.let { { Text(it) } },
    trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
    colors = if (transparent) ListItemDefaults.colors(containerColor = Color.Transparent) else ListItemDefaults.colors(),
    modifier = Modifier.toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
) { Text(title) }

@Composable
internal fun LockSwitch(state: BudgetState, files: FileActions, transparent: Boolean = false) {
    val reason = t.appLock
    // Anche per toglierlo: un telefono lasciato aperto non deve bastare.
    SwitchItem(t.appLock, if (state.canLock) t.appLockHint else t.appLockMissing, state.lockActive, state.canLock, transparent) { on ->
        files.authenticate(reason) { state.enableLock(on) }
    }
}

@Composable
private fun SettingsScreen(state: BudgetState, files: FileActions, scroll: ScrollState) {
    var undoing by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
        Action(t.guide, t.guideHint) { state.guidePage = 0 }
        SwitchItem(t.mascot, t.mascotHint, state.mascot, onChange = state::enableMascot)
        SwitchItem(t.planTips, t.planTipsHint, state.planTips, onChange = state::enablePlanTips)
        Choice(t.theme, ThemeMode.entries, state.themeMode, { t.theme(it) }, state::chooseTheme)
        Choice(t.look, Look.entries, state.look, { t.look(it) }, state::chooseLook)
        var choosing by rememberSaveable { mutableStateOf(false) }
        Action(t.currency, state.currency) { choosing = true }
        if (choosing) CurrencyDialog(state) { choosing = false }
        if (state.canAddWidget) Action(t.addWidget, t.addWidgetHint, files.addWidget)
        HorizontalDivider()
        SwitchItem(t.autoQuotes, t.autoQuotesHint, state.autoQuotes, onChange = state::enableAutoQuotes)
        if (state.autoQuotes) SwitchItem(t.onlyWifi, t.onlyWifiHint, state.quotesOnlyOnWifi, onChange = state::enableOnlyWifi)
        HorizontalDivider()
        LockSwitch(state, files)
        if (state.canReadNotifications || state.sources.isNotEmpty()) HorizontalDivider()
        PaymentSettings(state)
        HorizontalDivider()
        Action(t.exportCsv, t.exportCsvHint, files.exportCsv)
        Action(t.importStatement, t.importStatementHint) {
            state.statementAccount = null
            files.openStatement()
        }
        Action(t.importSheet, t.importSheetHint, files.openSheet)
        if (state.canUndoImport) Action(t.undoImport, t.undoImportHint) { undoing = true }
        if (undoing) Confirm(t.undoImport + "?", t.undoImportText, t.undoImport, { undoing = false }) {
            undoing = false
            state.undoImport()
        }
        Action(t.saveBackup, t.saveBackupHint, files.saveBackup)
        Action(t.restoreBackup, t.restoreBackupHint, files.openBackup)
        HorizontalDivider()
        Text(
            t.privacy + "\n\n" + t.credits,
            Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val links = LocalUriHandler.current
        Action(t.sourceCode, PROJECT_URL) { links.openUri("https://$PROJECT_URL") }
    }
}

/** I termini della licenza chiedono di mantenerlo nelle versioni modificate. */
private const val PROJECT_URL = "github.com/T4gema/tasmoney"

@Composable
private fun <T> Choice(title: String, options: List<T>, selected: T, label: @Composable (T) -> String, onPick: (T) -> Unit) =
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { FilterChip(it == selected, onClick = { onPick(it) }, label = { Text(label(it)) }) }
        }
    }

@Composable
private fun PaymentSettings(state: BudgetState) {
    if (state.canReadNotifications) {
        SwitchItem(t.readNotifications, t.readNotificationsHint, state.readsNotifications, onChange = state::enableNotifications)
    }
    if (state.canReadNotifications || state.sources.isNotEmpty()) {
        val fresh = state.newSources.size
        ListItem(
            supportingContent = {
                Text(
                    when {
                        state.sources.isEmpty() -> t.noApps
                        fresh > 0 -> t.newApps(fresh)
                        else -> t.appsRead(state.sources.count { !it.blocked }, state.sources.size)
                    },
                )
            },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (fresh > 0) Badge(Modifier.clearAndSetSemantics { }) { Text("$fresh") }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                }
            },
            modifier = Modifier.clickable(role = Role.Button, onClick = state::openPaymentApps),
        ) { Text(t.knownApps) }
    }
}

/** Le app da cui sono arrivati pagamenti, con un interruttore ciascuna. */
@Composable
private fun PaymentAppsScreen(state: BudgetState) = LazyColumn(Modifier.fillMaxSize()) {
    item {
        Text(
            if (state.sources.isEmpty()) t.noAppsHint else t.appsHint,
            Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    items(state.sources, key = { it.id }) { source ->
        SwitchItem(source.name, state.accountName(source.account_id), !source.blocked) { state.block(source.id, !it) }
    }
}

@Composable
private fun Action(title: String, detail: String, onClick: () -> Unit) = ListItem(
    supportingContent = { Text(detail) },
    modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
) { Text(title) }

@Composable
private fun CurrencyDialog(state: BudgetState, close: () -> Unit) = AlertDialog(
    modifier = Modifier.dialogBorder(),
    onDismissRequest = close,
    title = { Text(t.currency) },
    text = {
        Column {
            if (state.open != null) Text(t.currencyNote)
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(state.selectableCurrencies(), key = { it.code }) { option ->
                    ListItem(
                        supportingContent = { Text(option.name) },
                        trailingContent = { if (option.code == state.currency) Icon(Icons.Default.Check, null) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.selectable(option.code == state.currency, role = Role.RadioButton) {
                            state.chooseCurrency(option.code)
                            close()
                        },
                    ) { Text(option.code) }
                }
            }
        }
    },
    confirmButton = { TextButton(onClick = close) { Text(t.cancel) } },
)
