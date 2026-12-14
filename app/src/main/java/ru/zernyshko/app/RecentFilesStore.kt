package ru.zernyshko.app

import android.content.Context

data class RecentFile(val path: String, val name: String)

class RecentFilesStore(context: Context) {
    private val prefs = context.getSharedPreferences("recent", Context.MODE_PRIVATE)

    fun add(path: String, name: String) {
        val existing = list().filterNot { it.path == path }
        val updated = (listOf(RecentFile(path, name)) + existing).take(20)
        prefs.edit().putString("list", serialize(updated)).apply()
    }

    fun remove(path: String) {
        val updated = list().filterNot { it.path == path }
        prefs.edit().putString("list", serialize(updated)).apply()
    }

    fun list(): List<RecentFile> {
        val raw = prefs.getString("list", null) ?: return emptyList()
        return raw.split("\n").filter { it.isNotBlank() }.mapNotNull {
            val parts = it.split("\t", limit = 2)
            if (parts.size == 2) RecentFile(parts[0], parts[1]) else null
        }
    }

    private fun serialize(files: List<RecentFile>) =
        files.joinToString("\n") { "${it.path}\t${it.name}" }
}
