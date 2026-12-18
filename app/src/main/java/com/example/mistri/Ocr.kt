package com.example.mistri

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/**
 * Reads printed text in a photo with Google ML Kit's on-device model (bundled in the app, Latin script).
 * The photo is not uploaded. ML Kit may send anonymous usage statistics to Google.
 * Calls [done] on the main thread with the text, or null if reading failed.
 */
fun readText(bitmap: Bitmap, done: (String?) -> Unit) {
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    runCatching { recognizer.process(InputImage.fromBitmap(bitmap, 0)) }
        .onFailure {
            recognizer.close()
            done(null)
        }
        .getOrNull()
        ?.addOnSuccessListener { done(it.text) }
        ?.addOnFailureListener { done(null) }
        ?.addOnCompleteListener { recognizer.close() }
}
