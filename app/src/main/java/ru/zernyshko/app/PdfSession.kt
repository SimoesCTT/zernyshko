package ru.zernyshko.app

import android.content.Context
import java.io.File

data class SessionStep(val label: String, val file: File)

class PdfSession(
    private val context: Context,
    originalFile: File
) {
    private val steps = mutableListOf<SessionStep>()
    var current: File = originalFile
        private set

    val original: File = originalFile

    fun apply(label: String, outName: String, block: (File) -> File): File {
        val out = block(current)
        steps += SessionStep(label, out)
        current = out
        return out
    }

    fun canUndo(): Boolean = steps.isNotEmpty()

    fun undo(): File {
        if (steps.isNotEmpty()) steps.removeAt(steps.lastIndex)
        current = if (steps.isEmpty()) original else steps.last().file
        return current
    }

    fun history(): List<String> = steps.map { it.label }

    fun changed(): Boolean = steps.isNotEmpty()
}
