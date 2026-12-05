package btc.overlay

import android.graphics.Bitmap
import btc.engine.Box
import btc.engine.ScreenText
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/** On-device text recognition (ML Kit, bundled model: the image never leaves the phone). */
object Ocr {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    /** [done] receives the words found, or null when recognition failed. Called on the main thread. */
    fun read(bitmap: Bitmap, done: (List<ScreenText>?) -> Unit) {
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { text ->
                val out = ArrayList<ScreenText>()
                for (block in text.textBlocks) for (line in block.lines) for (e in line.elements) {
                    val b = e.boundingBox ?: continue
                    out += ScreenText(e.text, Box(b.left, b.top, b.right, b.bottom))
                }
                done(out)
            }
            .addOnFailureListener { done(null) }
    }
}
