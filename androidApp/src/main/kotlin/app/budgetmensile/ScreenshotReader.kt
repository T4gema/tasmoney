package app.budgetmensile

import android.content.Context
import android.net.Uri
import app.budgetmensile.ui.BudgetState
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.IOException

/** Legge il testo dell'immagine sul telefono: il modello è dentro l'app e l'app non ha il permesso di usare internet. */
fun readScreenshot(context: Context, uri: Uri, state: BudgetState) {
    fun failed() { state.message = state.strings.readFailed }
    val image = try {
        InputImage.fromFilePath(context, uri)
    } catch (_: IOException) {
        return failed()
    } catch (_: SecurityException) {
        return failed()
    }
    val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    reader.process(image)
        .addOnSuccessListener { text ->
            state.readScreenshot(
                text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                    line.boundingBox?.let { TextBox(line.text, it.left, it.top, it.right, it.bottom) }
                },
            )
        }
        .addOnFailureListener { failed() }
        .addOnCompleteListener { reader.close() }
}
