@file:OptIn(ExperimentalForeignApi::class)

package app.budgetmensile

import app.budgetmensile.ui.BudgetState
import app.budgetmensile.ui.FileActions
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.useContents
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.writeToURL
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIImage
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.Vision.VNImageRequestHandler
import platform.Vision.VNRecognizeTextRequest
import platform.Vision.VNRecognizedText
import platform.Vision.VNRecognizedTextObservation
import platform.darwin.NSObject

private const val MAX_BACKUP_BYTES = 20 * 1024 * 1024

/** File e foto passano sempre dalle finestre di sistema: l'app vede solo ciò che l'utente sceglie. */
class IosFileActions(
    private val state: BudgetState,
    private val repository: BudgetRepository,
    private val scope: CoroutineScope,
    private val screen: () -> UIViewController,
) {
    // iOS non conserva il riferimento a chi riceve la risposta.
    private var delegate: NSObject? = null

    val actions = FileActions(
        updateQuotes = { scope.launch { state.updateQuotes(now = true) } },
        exportCsv = { export("budget-${state.today}.csv", state.strings.csvDone) { repository.exportCsv(state.strings.csvHeader, state.money) } },
        saveBackup = { export("budget-backup-${state.today}.json", state.strings.backupDone) { repository.exportBackup().toJson() } },
        openBackup = {
            open { data ->
                if (data.length.toLong() > MAX_BACKUP_BYTES) state.message = state.strings.readFailed
                else state.readBackup(data.toByteArray().decodeToString())
            }
        },
        openSheet = {
            open { data ->
                scope.launch {
                    val sheets = withContext(Dispatchers.Default) {
                        try {
                            readXlsx(data.toByteArray())
                        } catch (_: UnreadableFile) {
                            null
                        }
                    }
                    if (sheets == null) state.message = state.strings.sheetEmpty else state.readSheet(sheets)
                }
            }
        },
        openStatement = {
            open { data ->
                if (data.length.toLong() > MAX_BACKUP_BYTES) state.message = state.strings.readFailed
                else scope.launch {
                    val tables = withContext(Dispatchers.Default) {
                        try {
                            data.toByteArray().let { if (isZip(it)) readXlsx(it) else listOf(readCsv(it)) }
                        } catch (_: UnreadableFile) {
                            null
                        }
                    }
                    state.readStatement(tables)
                }
            }
        },
        pickScreenshot = ::pickScreenshot,
        authenticate = { reason, onSuccess ->
            // Face ID, Touch ID o il codice: l'app sa solo se è andata bene.
            LAContext().evaluatePolicy(LAPolicyDeviceOwnerAuthentication, reason) { done, _ ->
                if (done) scope.launch(Dispatchers.Main) { onSuccess() }
            }
        },
    )

    private fun present(picker: UIViewController) = screen().presentViewController(picker, animated = true, completion = null)

    private inner class Documents(private val onCancel: () -> Unit = {}, private val onPick: (NSURL) -> Unit) :
        NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = onCancel()

        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
            (didPickDocumentsAtURLs.firstOrNull() as? NSURL)?.let(onPick)
        }
    }

    private fun open(onData: (NSData) -> Unit) {
        // Si accetta tutto e si controlla il contenuto, come su Android.
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeItem), asCopy = true)
        val documents = Documents { url ->
            val data = NSData.dataWithContentsOfURL(url)
            // È una copia temporanea fatta da iOS per l'app: non serve più.
            NSFileManager.defaultManager.removeItemAtURL(url, null)
            if (data == null) state.message = state.strings.readFailed else onData(data)
        }
        delegate = documents
        picker.delegate = documents
        present(picker)
    }

    private fun export(name: String, done: String, content: () -> String) {
        val file = NSURL.fileURLWithPath(NSTemporaryDirectory() + name)
        @Suppress("CAST_NEVER_SUCCEEDS")
        if (!(content() as NSString).writeToURL(file, atomically = true, encoding = NSUTF8StringEncoding, error = null)) {
            state.message = state.strings.writeFailed
            return
        }
        // Senza copia iOS sposta il file, e se si annulla lo si elimina: nulla resta nella cartella temporanea.
        val picker = UIDocumentPickerViewController(forExportingURLs = listOf(file), asCopy = false)
        val documents = Documents(onCancel = { NSFileManager.defaultManager.removeItemAtURL(file, null) }) { state.message = done }
        delegate = documents
        picker.delegate = documents
        present(picker)
    }

    private fun pickScreenshot() {
        val picker = PHPickerViewController(PHPickerConfiguration().apply { filter = PHPickerFilter.imagesFilter })
        val photos = object : NSObject(), PHPickerViewControllerDelegateProtocol {
            override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
                picker.dismissViewControllerAnimated(true, completion = null)
                val item = (didFinishPicking.firstOrNull() as? PHPickerResult)?.itemProvider ?: return
                item.loadDataRepresentationForTypeIdentifier("public.image") { data, _ ->
                    val boxes = data?.let(::readText)
                    scope.launch {
                        if (boxes == null) state.message = state.strings.readFailed else state.readScreenshot(boxes)
                    }
                }
            }
        }
        delegate = photos
        picker.delegate = photos
        present(picker)
    }
}

/** Il testo dell'immagine, letto dal telefono senza rete. Null se l'immagine non si apre. */
internal fun readText(data: NSData, onError: (String) -> Unit = {}): List<TextBox>? {
    val (width, height) = UIImage(data = data).size.useContents { width to height }
    if (width <= 0.0 || height <= 0.0) return null
    val request = VNRecognizeTextRequest()
    request.recognitionLanguages = listOf("it-IT", "en-US")
    // Correggerebbe i nomi dei negozi.
    request.usesLanguageCorrection = false
    val done = memScoped {
        val error = alloc<ObjCObjectVar<NSError?>>()
        VNImageRequestHandler(data, options = emptyMap<Any?, Any>()).performRequests(listOf(request), error.ptr)
            .also { if (!it) onError(error.value?.description ?: "Vision") }
    }
    if (!done) return null
    return request.results.orEmpty().mapNotNull { found ->
        val line = found as? VNRecognizedTextObservation ?: return@mapNotNull null
        val text = (line.topCandidates(1u).firstOrNull() as? VNRecognizedText)?.string ?: return@mapNotNull null
        // Vision misura da 0 a 1, partendo dal basso.
        line.boundingBox.useContents {
            TextBox(
                text,
                left = (origin.x * width).toInt(), top = ((1 - origin.y - size.height) * height).toInt(),
                right = ((origin.x + size.width) * width).toInt(), bottom = ((1 - origin.y) * height).toInt(),
            )
        }
    }
}
