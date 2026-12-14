package ru.zernyshko.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class OpsActivity : AppCompatActivity() {

    private val scope = MainScope()
    private lateinit var txtResult: TextView
    private lateinit var txtHistory: TextView
    private lateinit var btnSave: Button
    private lateinit var btnUndo: Button
    private lateinit var btnOpen: Button
    private lateinit var session: PdfSession

    private val createDoc = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val uri = res.data?.data ?: return@registerForActivityResult
            val f = session.current
            try {
                contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
                txtResult.text = "Saved → ${uri.lastPathSegment}"
            } catch (e: Exception) { txtResult.text = "Save failed: ${e.message}" }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ops)
        PdfOps.init(this)

        val path = intent.getStringExtra(EXTRA_PATH) ?: run { finish(); return }
        session = PdfSession(this, File(path))

        txtResult = findViewById(R.id.txtResult)
        txtHistory = findViewById(R.id.txtHistory)
        btnSave = findViewById(R.id.btnSave)
        btnUndo = findViewById(R.id.btnUndo)
        btnOpen = findViewById(R.id.btnOpenResult)

        findViewById<TextView>(R.id.txtTitle).text = "Operations — ${session.original.name}"
        refreshUi()

        btnUndo.setOnClickListener { session.undo(); refreshUi() }
        btnOpen.setOnClickListener { openCurrent() }
        btnSave.setOnClickListener { saveCurrent() }

        findViewById<Button>(R.id.btnSplitAll).setOnClickListener {
            android.app.AlertDialog.Builder(this)
                .setTitle("Split")
                .setItems(arrayOf("Save all pages as ZIP", "Extract individual pages…")) { _, which ->
                    when (which) {
                        0 -> runSplitZip()
                        1 -> showExtractDialog()
                    }
                }
                .show()
        }
        findViewById<Button>(R.id.btnRotate90).setOnClickListener {
            run("rotate90") { src -> PdfOps.rotate(this, src, null, 90, "rotated90_${System.currentTimeMillis()}.pdf") }
        }
        findViewById<Button>(R.id.btnRotate180).setOnClickListener {
            run("rotate180") { src -> PdfOps.rotate(this, src, null, 180, "rotated180_${System.currentTimeMillis()}.pdf") }
        }
        findViewById<Button>(R.id.btnExtract).setOnClickListener { showExtractDialog() }
        findViewById<Button>(R.id.btnDelete).setOnClickListener {
            val total = com.tom_roush.pdfbox.pdmodel.PDDocument.load(session.current).use { it.numberOfPages }
            val input = android.widget.EditText(this).apply {
                hint = "e.g. 2 or 1,3,5"
                setText("1")
            }
            android.app.AlertDialog.Builder(this)
                .setTitle("Delete pages (total: $total)")
                .setView(input)
                .setPositiveButton("Delete") { _, _ ->
                    val pages = parsePageRange(input.text.toString(), total)
                    if (pages.isEmpty()) {
                        txtResult.text = "Invalid page range"
                        return@setPositiveButton
                    }
                    run("delete") { src ->
                        PdfOps.deletePages(this, src, pages, "deleted_${System.currentTimeMillis()}.pdf")
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
        findViewById<Button>(R.id.btnAnnotate).setOnClickListener {
            startActivity(Intent(this, AnnotateActivity::class.java)
                .putExtra(AnnotateActivity.EXTRA_PATH, session.current.absolutePath))
        }
        findViewById<Button>(R.id.btnOcr).setOnClickListener {
            startActivity(Intent(this, OcrActivity::class.java).putExtra(OcrActivity.EXTRA_PATH, session.current.absolutePath))
        }
        findViewById<Button>(R.id.btnExportJpg).setOnClickListener {
            val total = com.tom_roush.pdfbox.pdmodel.PDDocument.load(session.current).use { it.numberOfPages }
            val input = android.widget.EditText(this).apply {
                hint = getString(R.string.page_hint, total)
                setText("1")
            }
            android.app.AlertDialog.Builder(this)
                .setTitle(getString(R.string.export_jpg_title))
                .setView(input)
                .setPositiveButton(getString(R.string.export_jpg_button)) { _, _ ->
                    val pageNum = input.text.toString().trim().toIntOrNull()?.coerceIn(1, total) ?: 1
                    runExportJpg(pageNum - 1)
                }
                .setNegativeButton(getString(R.string.cancel), null)
                .show()
        }
        findViewById<Button>(R.id.btnCompress).setOnClickListener {
            run("compress") { src -> PdfOps.compress(this, src, "compressed_${System.currentTimeMillis()}.pdf") }
        }
    }


    private fun runSplitZip() {
        txtResult.text = "creating ZIP…"
        scope.launch {
            try {
                val zip = withContext(Dispatchers.IO) {
                    PdfOps.splitToZip(this@OpsActivity, session.current, "split_${System.currentTimeMillis()}.zip")
                }
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/zip"
                    putExtra(Intent.EXTRA_TITLE, zip.name)
                }
                zipToSave = zip
                createZip.launch(intent)
            } catch (e: Exception) {
                txtResult.text = "split FAIL: ${e.message}"
            }
        }
    }

    private fun showExtractDialog() {
        val total = com.tom_roush.pdfbox.pdmodel.PDDocument.load(session.current).use { it.numberOfPages }
        val input = android.widget.EditText(this).apply {
            hint = "e.g. 1,3,5-7"
            setText("1")
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Extract pages (total: $total)")
            .setView(input)
            .setPositiveButton("Extract") { _, _ ->
                val pages = parsePageRange(input.text.toString(), total)
                if (pages.isEmpty()) {
                    txtResult.text = "Invalid page range"
                    return@setPositiveButton
                }
                run("extract") { src ->
                    PdfOps.extractPages(this, src, pages, "extracted_${System.currentTimeMillis()}.pdf")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun parsePageRange(s: String, max: Int): List<Int> {
        val out = mutableListOf<Int>()
        s.split(",", " ").forEach { part ->
            val t = part.trim()
            if (t.isEmpty()) return@forEach
            if (t.contains("-")) {
                val (a, b) = t.split("-").mapNotNull { it.toIntOrNull() }
                    .let { if (it.size == 2) it[0] to it[1] else null } ?: return@forEach
                for (i in a..b) if (i in 1..max) out += i
            } else {
                t.toIntOrNull()?.let { if (it in 1..max) out += it }
            }
        }
        return out.distinct().sorted()
    }

    private var zipToSave: File? = null
    private val createZip = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK) {
            val uri = res.data?.data ?: return@registerForActivityResult
            val f = zipToSave ?: return@registerForActivityResult
            try {
                contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
                txtResult.text = "ZIP saved → ${uri.lastPathSegment}"
            } catch (e: Exception) {
                txtResult.text = "ZIP save failed: ${e.message}"
            }
        }
    }


    private var jpgToSave: File? = null
    private val createJpg = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK) {
            val uri = res.data?.data ?: return@registerForActivityResult
            val f = jpgToSave ?: return@registerForActivityResult
            try {
                contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
                txtResult.text = getString(R.string.export_jpg_saved, uri.lastPathSegment)
            } catch (e: Exception) {
                txtResult.text = getString(R.string.export_jpg_failed, e.message ?: "")
            }
        }
    }

    private fun runExportJpg(pageIndex: Int) {
        txtResult.text = getString(R.string.export_jpg_working)
        scope.launch {
            try {
                val jpg = withContext(Dispatchers.IO) {
                    PdfOps.exportPageToJpg(this@OpsActivity, session.current, pageIndex)
                }
                jpgToSave = jpg
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_TITLE, jpg.name)
                }
                createJpg.launch(intent)
            } catch (e: Exception) {
                txtResult.text = getString(R.string.export_jpg_failed, e.message ?: "")
            }
        }
    }


    private fun run(label: String, block: (File) -> File) {
        txtResult.text = "$label: working…"
        btnSave.isEnabled = false; btnUndo.isEnabled = false; btnOpen.isEnabled = false
        scope.launch {
            try {
                val before = session.current.length()
                val out = withContext(Dispatchers.IO) {
                    session.apply(label, "step_${System.currentTimeMillis()}.pdf", block)
                }
                val delta = if (label.contains("compress"))
                    "  [${before} → ${out.length()} B]"
                else ""
                txtResult.text = "$label OK → ${out.name}$delta"
                refreshUi()
            } catch (e: Exception) {
                txtResult.text = "$label FAIL: ${e.message}"
                refreshUi()
            }
        }
    }

    private fun refreshUi() {
        btnUndo.isEnabled = session.canUndo()
        btnSave.isEnabled = session.changed()
        btnOpen.isEnabled = session.changed()
        txtHistory.text = if (session.history().isEmpty()) "No changes yet"
            else "History: " + session.history().joinToString(" → ")
        findViewById<TextView>(R.id.txtTitle).text =
            "Operations — ${session.original.name}  (current: ${session.current.length()} B)"
    }

    private fun openCurrent() {
        startActivity(Intent(this, ViewerActivity::class.java)
            .putExtra(ViewerActivity.EXTRA_PATH, session.current.absolutePath))
    }

    private fun saveCurrent() {
        val f = session.current
        val baseName = session.original.nameWithoutExtension
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/pdf"
            putExtra(Intent.EXTRA_TITLE, "${baseName}_${session.history().lastOrNull()?.replace(' ', '_') ?: "edited"}.pdf")
        }
        createDoc.launch(intent)
    }

    companion object { const val EXTRA_PATH = "extra_path" }
}
