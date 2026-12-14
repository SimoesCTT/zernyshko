package ru.zernyshko.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MergeActivity : AppCompatActivity() {

    private val TAG = "ZernyshkoMerge"
    private val scope = MainScope()
    private val files = mutableListOf<Pair<File, String>>()
    private lateinit var txtResult: TextView
    private lateinit var btnSave: Button
    private var lastResult: File? = null

    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        scope.launch {
            uris.forEach { uri ->
                try {
                    val (f, name) = withContext(Dispatchers.IO) { FileStore.copyToCache(this@MergeActivity, uri) }
                    files += f to name
                } catch (e: Exception) { Log.e(TAG, "add failed", e) }
            }
            renderList()
        }
    }

    private val createDoc = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val uri = res.data?.data ?: return@registerForActivityResult
            val f = lastResult ?: return@registerForActivityResult
            try {
                contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
                txtResult.text = "Saved to ${uri.lastPathSegment}"
            } catch (e: Exception) { txtResult.text = "Save failed: ${e.message}" }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_merge)
        PdfOps.init(this)
        txtResult = findViewById(R.id.txtMergeResult)
        btnSave = findViewById(R.id.btnSaveMerged)
        btnSave.isEnabled = false

        findViewById<Button>(R.id.btnAddPdf).setOnClickListener {
            picker.launch(arrayOf("application/pdf"))
        }
        findViewById<Button>(R.id.btnDoMerge).setOnClickListener { doMerge() }
        btnSave.setOnClickListener { doSave() }

        renderList()
    }

    private fun renderList() {
        val rv = findViewById<RecyclerView>(R.id.recyclerToMerge)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = MergeAdapter(files)
    }

    private fun doMerge() {
        if (files.size < 2) { txtResult.text = "Add at least 2 PDFs"; return }
        txtResult.text = "merging…"
        val out = "merged_${System.currentTimeMillis()}.pdf"
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    PdfOps.merge(this@MergeActivity, files.map { it.first }, out)
                }
                lastResult = result
                btnSave.isEnabled = true
                txtResult.text = "Merged → ${result.name} (${result.length()} bytes)"
            } catch (e: Exception) {
                txtResult.text = "Merge FAIL: ${e.message}"
            }
        }
    }

    private fun doSave() {
        val f = lastResult ?: return
        createDoc.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/pdf"
            putExtra(Intent.EXTRA_TITLE, f.name)
        })
    }
}
