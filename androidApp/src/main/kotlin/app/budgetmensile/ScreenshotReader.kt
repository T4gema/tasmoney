package app.budgetmensile

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import app.budgetmensile.ui.BudgetState
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val LANGUAGES = listOf("ita", "eng")
private const val MAX_PIXELS = 16_000_000

/** Sotto questa sicurezza, da 0 a 100, è quasi sempre il disegno di un'icona. */
private const val MIN_CONFIDENCE = 30f

/** Legge il testo dell'immagine sul telefono, con Tesseract: il modello è dentro l'app. */
suspend fun readScreenshot(context: Context, uri: Uri, state: BudgetState) {
    state.message = state.strings.readingScreenshot
    val boxes = withContext(Dispatchers.Default) {
        try {
            val image = open(context, uri) ?: throw IOException()
            read(context, image)
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }
    if (boxes == null) state.message = state.strings.readFailed else state.readScreenshot(boxes)
}

private fun open(context: Context, uri: Uri): Bitmap? {
    fun <T> stream(read: (java.io.InputStream) -> T): T = (context.contentResolver.openInputStream(uri) ?: throw IOException()).use(read)
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    stream { BitmapFactory.decodeStream(it, null, size) }
    if (size.outWidth <= 0 || size.outHeight <= 0) return null
    var sample = 1
    while (size.outWidth.toLong() / sample * (size.outHeight / sample) > MAX_PIXELS) sample *= 2
    return stream { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
}

private fun read(context: Context, image: Bitmap): List<TextBox> {
    val folder = context.noBackupFilesDir
    // Tesseract vuole i modelli in una cartella, non dentro l'app.
    LANGUAGES.forEach { language ->
        val name = "tessdata/$language.traineddata"
        val file = File(folder, name)
        val length = context.assets.open(name).use { it.available().toLong() }
        if (file.length() != length) {
            file.parentFile?.mkdirs()
            context.assets.open(name).use { from -> file.outputStream().use(from::copyTo) }
        }
    }
    val reader = TessBaseAPI()
    try {
        if (!reader.init(folder.path, LANGUAGES.joinToString("+"))) throw IOException("Tesseract")
        // Testo sparso: importi e nomi stanno ai lati opposti dello schermo.
        reader.pageSegMode = TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT
        reader.setImage(image)
        reader.getUTF8Text()
        val word = TessBaseAPI.PageIteratorLevel.RIL_WORD
        val found = reader.resultIterator ?: return emptyList()
        val words = mutableListOf<TextBox>()
        found.begin()
        do {
            val text = found.getUTF8Text(word)?.trim().orEmpty()
            val box = found.getBoundingRect(word)
            if (text.isNotEmpty() && found.confidence(word) >= MIN_CONFIDENCE) words += TextBox(text, box.left, box.top, box.right, box.bottom)
        } while (found.next(word))
        found.delete()
        return joinWords(words)
    } finally {
        reader.recycle()
    }
}
