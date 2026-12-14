package ru.zernyshko.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

object FileStore {

    fun cacheFileName(name: String): String {
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(48)
        return "${System.currentTimeMillis()}_$safe"
    }

    fun copyToCache(context: Context, uri: Uri): Pair<File, String> {
        val name = queryName(context, uri)
        val dest = File(context.cacheDir, cacheFileName(name))
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { input.copyTo(it) }
        } ?: throw IllegalStateException("Cannot open $uri")
        return dest to name
    }

    fun copyToAppFiles(context: Context, src: File, name: String): File {
        val dest = File(context.filesDir, name)
        src.inputStream().use { input -> dest.outputStream().use { input.copyTo(it) } }
        return dest
    }

    fun queryName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) return c.getString(idx)
        }
        return uri.lastPathSegment ?: "document.pdf"
    }
}
