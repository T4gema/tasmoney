package app.budgetmensile

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.lifecycleScope
import app.budgetmensile.ui.App
import app.budgetmensile.ui.BudgetTheme
import app.budgetmensile.ui.FileActions
import app.budgetmensile.ui.Screen
import app.budgetmensile.ui.isDark
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val app get() = application as BudgetApp
    private val state get() = app.state

    // Il contenuto si genera dopo la scelta del file: regge anche se Android chiude l'app nel frattempo.
    private val csvTarget = registerForActivityResult(CreateDocument("text/csv")) { uri ->
        write(uri, state.strings.csvDone) { app.repository.exportCsv(state.strings.csvHeader, state.money) }
    }
    private val backupTarget = registerForActivityResult(CreateDocument("application/json")) { uri ->
        write(uri, state.strings.backupDone) { app.repository.exportBackup().toJson() }
    }
    private val backupSource = registerForActivityResult(OpenDocument()) { uri -> read(uri) }
    private val sheetSource = registerForActivityResult(OpenDocument()) { uri -> readSheet(uri) }
    private val statementSource = registerForActivityResult(OpenDocument()) { uri -> readStatement(uri) }
    private val screenshotSource = registerForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) lifecycleScope.launch { readScreenshot(applicationContext, uri, state) }
    }
    private var onUnlocked: () -> Unit = {}
    private val olderLock = registerForActivityResult(StartActivityForResult()) {
        asking = false
        if (it.resultCode == RESULT_OK) onUnlocked()
    }
    /** Prima di Android 10 la richiesta è un'altra schermata: tornarne non è un ritorno nell'app, o ripartirebbe all'infinito. */
    private var asking = false
    // Senza il permesso di avvisare, i pagamenti si trovano comunque nell'app.
    private val alertPermission = registerForActivityResult(RequestPermission()) { openListenerSettings() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val files = FileActions(
            updateQuotes = { lifecycleScope.launch { state.updateQuotes(now = true) } },
            exportCsv = { csvTarget.launch("budget-${state.today}.csv") },
            saveBackup = { backupTarget.launch("budget-backup-${state.today}.json") },
            // Alcuni gestori di file non riconoscono il tipo JSON: si accetta tutto e si controlla il contenuto.
            openBackup = { backupSource.launch(arrayOf("*/*")) },
            addWidget = {
                AppWidgetManager.getInstance(this)
                    .requestPinAppWidget(ComponentName(this, BudgetWidget::class.java), null, null)
            },
            openNotificationAccess = {
                if (Build.VERSION.SDK_INT >= 33 && !state.readsNotifications) {
                    alertPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    openListenerSettings()
                }
            },
            // Alcuni gestori di file non riconoscono il tipo .xlsx: si accetta tutto e si controlla il contenuto.
            openSheet = { sheetSource.launch(arrayOf("*/*")) },
            openStatement = { statementSource.launch(arrayOf("*/*")) },
            authenticate = { reason, onSuccess ->
                onUnlocked = onSuccess
                authenticate(reason, { asking = true; olderLock.launch(it) }, onSuccess)
            },
            pickScreenshot = { screenshotSource.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
        )
        if (savedInstanceState == null) handle(intent)
        setContent {
            BackHandler(enabled = state.canGoBack) { state.back() }
            val dark = isDark(state.themeMode)
            // Le icone di sistema seguono il tema scelto nell'app, non quello del telefono.
            LaunchedEffect(dark) {
                val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(bars, bars)
            }
            LaunchedEffect(state.lockActive) { hideFromRecents(state.lockActive) }
            BudgetTheme(dark, state.look) { App(state, files) }
        }
    }

    override fun onStart() {
        super.onStart()
        if (!asking) state.returned()
    }

    // Non in onStop, che può arrivare diversi secondi dopo.
    override fun onPause() {
        super.onPause()
        state.left()
    }

    override fun onResume() {
        super.onResume()
        state.refresh()
        BudgetWidget.refresh(this)
        PaymentAlert.clear(this)
        lifecycleScope.launch { state.updateQuotes(now = false) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        when (intent.action) {
            ACTION_ADD -> state.startExpense()
            ACTION_INBOX -> {
                state.sheet = null
                state.visit(Screen.Inbox)
            }
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                // Solo contenuti condivisi da altre app, mai file privati di questa.
                if (uri?.scheme == "content") lifecycleScope.launch { readScreenshot(applicationContext, uri, state) }
            }
        }
    }

    /** La pagina di questa app, se il telefono la prevede; altrimenti l'elenco. */
    private fun openListenerSettings() {
        val list = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        val detail = if (Build.VERSION.SDK_INT >= 30) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                ComponentName(this, PaymentListener::class.java).flattenToString(),
            )
        } else {
            list
        }
        try {
            startActivity(detail)
        } catch (_: ActivityNotFoundException) {
            startActivity(list)
        }
    }

    private fun write(uri: Uri?, done: String, content: () -> String) {
        if (uri == null) return
        lifecycleScope.launch {
            state.message = try {
                withContext(Dispatchers.IO) {
                    val out = contentResolver.openOutputStream(uri, "wt") ?: throw IOException()
                    out.use { it.write(content().toByteArray()) }
                }
                done
            } catch (_: IOException) {
                state.strings.writeFailed
            } catch (_: SecurityException) {
                state.strings.writeFailed
            }
        }
    }

    private fun read(uri: Uri?) {
        if (uri == null) return
        lifecycleScope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    val input = contentResolver.openInputStream(uri) ?: throw IOException()
                    input.use { String(it.readLimited(MAX_BACKUP_BYTES)) }
                }
                state.readBackup(text)
            } catch (_: IOException) {
                state.message = state.strings.readFailed
            } catch (_: SecurityException) {
                state.message = state.strings.readFailed
            }
        }
    }

    private fun readSheet(uri: Uri?) {
        if (uri == null) return
        lifecycleScope.launch {
            try {
                val sheets = withContext(Dispatchers.IO) {
                    readXlsx(contentResolver.openInputStream(uri) ?: throw IOException())
                }
                state.readSheet(sheets)
            } catch (_: IOException) {
                state.message = state.strings.sheetEmpty
            } catch (_: SecurityException) {
                state.message = state.strings.readFailed
            }
        }
    }

    private fun readStatement(uri: Uri?) {
        if (uri == null) return
        lifecycleScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) {
                    (contentResolver.openInputStream(uri) ?: throw IOException()).use { it.readLimited(MAX_BACKUP_BYTES) }
                }
                val tables = withContext(Dispatchers.Default) {
                    try {
                        if (isZip(bytes)) readXlsx(bytes.inputStream()) else listOf(readCsv(bytes))
                    } catch (_: IOException) {
                        null
                    } catch (_: UnreadableFile) {
                        null
                    }
                }
                state.readStatement(tables)
            } catch (_: IOException) {
                state.message = state.strings.readFailed
            } catch (_: SecurityException) {
                state.message = state.strings.readFailed
            }
        }
    }

    /** Evita di caricare in memoria un file enorme scelto per sbaglio. */
    private fun java.io.InputStream.readLimited(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = read(buffer)
            if (n < 0) return out.toByteArray()
            out.write(buffer, 0, n)
            if (out.size() > max) throw IOException("File troppo grande")
        }
    }

    companion object {
        private const val MAX_BACKUP_BYTES = 20 * 1024 * 1024
        private const val ACTION_ADD = "app.budgetmensile.ADD_EXPENSE"

        private const val ACTION_INBOX = "app.budgetmensile.INBOX"

        fun inbox(context: Context): Intent = intent(context, add = false).setAction(ACTION_INBOX)

        fun intent(context: Context, add: Boolean): Intent = Intent(context, MainActivity::class.java)
            .setAction(if (add) ACTION_ADD else Intent.ACTION_MAIN)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
