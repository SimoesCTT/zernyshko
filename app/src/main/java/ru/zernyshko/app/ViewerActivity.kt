package ru.zernyshko.app

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.github.barteksc.pdfviewer.PDFView
import java.io.File

class ViewerActivity : AppCompatActivity() {
    private var flashPage: Int = -1
    private var isFlashing: Boolean = false
    private val flashHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private val searchLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val page = result.data?.getIntExtra("page", 0) ?: 0
            val pdfView = findViewById<com.github.barteksc.pdfviewer.PDFView>(R.id.pdfView)
            pdfView.jumpTo(page, true)
            flashPage = page
            isFlashing = true
            pdfView.invalidate()
            flashHandler.removeCallbacksAndMessages(null)
            flashHandler.postDelayed({
                isFlashing = false
                pdfView.invalidate()
            }, 1500)
        }
    }


    private val TAG = "ZernyshkoViewer"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_viewer)

        val toolbar = findViewById<com.google.android.material.appbar.MaterialToolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.title = ""
        toolbar.setNavigationOnClickListener { finish() }

        val pdfView = findViewById<PDFView>(R.id.pdfView)
        val progress = findViewById<View>(R.id.progress)
        val path = intent.getStringExtra(EXTRA_PATH) ?: run { finish(); return }
        val file = File(path)
        if (!file.exists()) {
            Toast.makeText(this, "File missing", Toast.LENGTH_LONG).show()
            finish(); return
        }

        Log.d(TAG, "file=${file.absolutePath} size=${file.length()}")

        val txtPageCount = findViewById<android.widget.TextView>(R.id.txtPageCount)
        progress.visibility = View.VISIBLE
        pdfView.fromFile(file)
            .enableSwipe(true)
            .enableDoubletap(true)
            .onDraw { canvas, pageWidth, pageHeight, displayedPage ->
                if (isFlashing && displayedPage == flashPage) {
                    val paint = android.graphics.Paint().apply {
                        color = android.graphics.Color.parseColor("#CCFFEB3B")
                        style = android.graphics.Paint.Style.FILL
                    }
                    canvas.drawRect(0f, 0f, pageWidth, pageHeight, paint)
                }
            }
            .onLoad {
                val n = pdfView.pageCount
                Log.d(TAG, "loaded, pages=$n")
                txtPageCount.text = "$n pages"
                progress.visibility = View.GONE
            }
            .load()

        findViewById<View>(R.id.fabOps).setOnClickListener {
            startActivity(Intent(this, OpsActivity::class.java).putExtra(OpsActivity.EXTRA_PATH, path))
        }
        findViewById<View>(R.id.fabShare).setOnClickListener {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                this, "$packageName.fileprovider", file
            )
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(share, "Share PDF"))
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    private fun sharePdf(file: File) {
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                this, "$packageName.fileprovider", file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share PDF"))
        } catch (e: Exception) {
            android.widget.Toast.makeText(this, "Share failed: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreateOptionsMenu(menu: android.view.Menu): Boolean {
        menuInflater.inflate(R.menu.menu_viewer, menu)
        return true
    }

    override fun onOptionsItemSelected(item: android.view.MenuItem): Boolean {
        if (item.itemId == R.id.action_search) {
            val path = intent.getStringExtra(EXTRA_PATH) ?: return true
            searchLauncher.launch(Intent(this, SearchActivity::class.java)
                .putExtra(SearchActivity.EXTRA_PATH, path))
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    companion object { const val EXTRA_PATH = "extra_path" }
}
