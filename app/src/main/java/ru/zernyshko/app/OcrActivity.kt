package ru.zernyshko.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class OcrActivity : AppCompatActivity() {
    private val scope = MainScope()
    private lateinit var src: File
    private lateinit var txtStatus: TextView
    private lateinit var txtResult: TextView
    private var lastText: String = ""

    private val createTxt = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val uri = res.data?.data ?: return@registerForActivityResult
            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(lastText.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ocr)

        val path = intent.getStringExtra(EXTRA_PATH) ?: run { finish(); return }
        src = File(path)
        txtStatus = findViewById(R.id.txtOcrStatus)
        txtResult = findViewById(R.id.txtOcrResult)
        findViewById<TextView>(R.id.txtOcrTitle).text = "OCR — ${src.name}"

        findViewById<Button>(R.id.btnOcrCurrent).setOnClickListener {
            runOcr(all = false)
        }
        findViewById<Button>(R.id.btnOcrAll).setOnClickListener {
            runOcr(all = true)
        }
        findViewById<Button>(R.id.btnOcrCopy).setOnClickListener {
            if (lastText.isEmpty()) return@setOnClickListener
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("ocr", lastText))
            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnOcrSave).setOnClickListener {
            if (lastText.isEmpty()) return@setOnClickListener
            createTxt.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "text/plain"
                putExtra(Intent.EXTRA_TITLE, src.nameWithoutExtension + ".txt")
            })
        }
    }

    private fun runOcr(all: Boolean) {
        txtStatus.text = "running…"
        txtResult.text = ""
        scope.launch {
            try {
                if (all) {
                    val pages = withContext(Dispatchers.IO) {
                        PdfOcr.ocrAll(this@OcrActivity, src) { i, n ->
                            runOnUiThread { txtStatus.text = "page $i / $n" }
                        }
                    }
                    val combined = pages.mapIndexed { i, t -> "===== Page ${i + 1} =====\n$t" }.joinToString("\n\n")
                    lastText = combined
                    txtResult.text = combined
                    txtStatus.text = "done — ${pages.size} pages, ${combined.length} chars"
                } else {
                    val text = withContext(Dispatchers.IO) { PdfOcr.ocrPage(this@OcrActivity, src, 0) }
                    lastText = text
                    txtResult.text = text
                    txtStatus.text = "done — ${text.length} chars"
                }
            } catch (e: Exception) {
                txtStatus.text = "FAIL: ${e.message}"
            }
        }
    }

    companion object { const val EXTRA_PATH = "extra_path" }
}
