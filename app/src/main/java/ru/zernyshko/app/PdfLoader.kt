package ru.zernyshko.app

import android.content.Context
import android.util.Log
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File

object PdfLoader {
    private const val TAG = "ZernyshkoPdfLoader"

    fun prepare(context: Context, src: File, password: String? = null): File? {
        Log.d(TAG, "prepare() src=${src.name} password=${if (password == null) "null" else "provided"}")
        return try {
            val doc = PDDocument.load(src, password)
            doc.use { d ->
                Log.d(TAG, "loaded: isEncrypted=${d.isEncrypted}")
                if (d.isEncrypted && password == null) {
                    return null
                }
                if (password != null) {
                    val out = File(context.cacheDir, "decrypted_${System.currentTimeMillis()}_${src.name}")
                    d.isAllSecurityToBeRemoved = true
                    d.save(out)
                    out
                } else {
                    src
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Encryption/Password exception for ${src.name}: ${e.localizedMessage}")
            null
        }
    }
}
