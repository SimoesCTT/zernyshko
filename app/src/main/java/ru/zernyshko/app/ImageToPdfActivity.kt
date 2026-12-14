package ru.zernyshko.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ImageToPdfActivity : AppCompatActivity() {
    private val scope = MainScope()
    private val images = mutableListOf<Uri>()
    private lateinit var statusText: TextView
    private lateinit var listContainer: LinearLayout
    private lateinit var btnCreate: Button
    private var pdfToSave: File? = null

    private val picker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { images += it }
        refreshList()
    }

    private val createPdf = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK) {
            val uri = res.data?.data ?: return@registerForActivityResult
            val f = pdfToSave ?: return@registerForActivityResult
            try {
                contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
                Toast.makeText(this, R.string.toast_saved, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, getString(R.string.toast_save_failed, e.message), Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PdfOps.init(this)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.image_to_pdf_title)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }

        val addBtn = Button(this).apply {
            text = getString(R.string.image_to_pdf_add)
            setOnClickListener { picker.launch(arrayOf("image/*")) }
        }
        root.addView(addBtn)

        statusText = TextView(this).apply {
            setPadding(0, 16, 0, 8)
            textSize = 13f
        }
        root.addView(statusText)

        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scroll = ScrollView(this).apply {
            addView(listContainer)
        }
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        btnCreate = Button(this).apply {
            text = getString(R.string.image_to_pdf_create)
            isEnabled = false
            setOnClickListener { createPdfNow() }
        }
        root.addView(btnCreate)

        setContentView(root)
        refreshList()
    }

    private fun refreshList() {
        statusText.text = getString(R.string.image_to_pdf_count, images.size)
        btnCreate.isEnabled = images.size > 0
        listContainer.removeAllViews()
        images.forEachIndexed { index, uri ->
            val row = TextView(this).apply {
                text = "${index + 1}. ${uri.lastPathSegment ?: "image"}"
                textSize = 13f
                setPadding(8, 8, 8, 8)
            }
            listContainer.addView(row)
        }
    }

    private fun createPdfNow() {
        if (images.isEmpty()) return
        Toast.makeText(this, R.string.image_to_pdf_working, Toast.LENGTH_SHORT).show()
        scope.launch {
            try {
                val f = withContext(Dispatchers.IO) {
                    PdfOps.imagesToPdf(this@ImageToPdfActivity, images, "images_${System.currentTimeMillis()}.pdf")
                }
                pdfToSave = f
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_TITLE, f.name)
                }
                createPdf.launch(intent)
            } catch (e: Exception) {
                Toast.makeText(this@ImageToPdfActivity, getString(R.string.image_to_pdf_failed, e.message), Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }
}
