package ru.zernyshko.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object PdfOcr {
    private const val TAG = "ZernyshkoOcr"

    /** Render one page to a bitmap using Android's built-in PdfRenderer. */
    fun renderPage(context: Context, file: File, pageIndex: Int, scale: Float = 2f): Bitmap {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                require(pageIndex in 0 until renderer.pageCount) { "page out of range" }
                renderer.openPage(pageIndex).use { page ->
                    val w = (page.width * scale).toInt()
                    val h = (page.height * scale).toInt()
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return bmp
                }
            }
        }
    }

    /** OCR one page. Uses ML Kit Latin model (works well for Russian in practice). */
    suspend fun ocrPage(context: Context, file: File, pageIndex: Int): String {
        val bmp = renderPage(context, file, pageIndex)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val image = InputImage.fromBitmap(bmp, 0)
            val result = suspendCancellableCoroutine<com.google.mlkit.vision.text.Text> { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }
            Log.d(TAG, "ocr page ${pageIndex + 1} → ${result.text.length} chars")
            return result.text
        } finally {
            bmp.recycle()
            recognizer.close()
        }
    }

    /** OCR every page; returns list indexed by page. */
    suspend fun ocrAll(context: Context, file: File, onProgress: (Int, Int) -> Unit = { _, _ -> }): List<String> {
        val total = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).pageCount
        }
        val out = mutableListOf<String>()
        for (i in 0 until total) {
            onProgress(i + 1, total)
            out += ocrPage(context, file, i)
        }
        return out
    }
}
