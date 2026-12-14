package ru.zernyshko.app

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class SearchActivity : AppCompatActivity() {
    private val scope = MainScope()
    private lateinit var src: File
    private lateinit var etQuery: EditText
    private lateinit var resultsContainer: LinearLayout
    private lateinit var txtStatus: TextView
    private var debounceJob: kotlinx.coroutines.Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PdfOps.init(this)
        try {
            Class.forName("com.tom_roush.pdfbox.pdmodel.font.encoding.GlyphList", true, classLoader)
        } catch (_: Throwable) { }
        val path = intent.getStringExtra(EXTRA_PATH) ?: run { finish(); return }
        src = File(path)

        // Build UI programmatically — no XML layout needed
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }

        val title = TextView(this).apply {
            text = getString(R.string.search_title)
            textSize = 20f
            setPadding(0, 0, 0, 16)
        }
        root.addView(title)

        etQuery = EditText(this).apply {
            hint = getString(R.string.search_hint)
            setSingleLine(true)
        }
        root.addView(etQuery)

        txtStatus = TextView(this).apply {
            setPadding(0, 8, 0, 8)
            textSize = 12f
            alpha = 0.7f
        }
        root.addView(txtStatus)

        resultsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scroll = ScrollView(this).apply {
            addView(resultsContainer, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        setContentView(root)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.search_title)

        etQuery.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim() ?: ""
                debounceJob?.cancel()
                if (q.length < 2) {
                    resultsContainer.removeAllViews()
                    txtStatus.text = ""
                    return
                }
                debounceJob = scope.launch {
                    kotlinx.coroutines.delay(300)
                    doSearch(q)
                }
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
    }

    private suspend fun doSearch(query: String) {
        txtStatus.text = getString(R.string.search_searching)
        resultsContainer.removeAllViews()
        val hits = withContext(Dispatchers.IO) { PdfOps.search(src, query) }
        txtStatus.text = if (hits.isEmpty()) getString(R.string.search_no_results)
            else getString(R.string.search_results_count, hits.size)

        for (hit in hits) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(12, 12, 12, 12)
                setBackgroundColor(0x10000000)
                isClickable = true
                isFocusable = true
            }
            val pageLabel = TextView(this).apply {
                text = getString(R.string.search_page_label, hit.pageIndex + 1)
                textSize = 13f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(0xFF1565C0.toInt())
            }
            val snippet = TextView(this).apply {
                text = hit.snippet
                textSize = 13f
            }
            row.addView(pageLabel)
            row.addView(snippet)
            row.setOnClickListener {
                setResult(RESULT_OK, intent.apply { putExtra("page", hit.pageIndex) })
                finish()
            }
            resultsContainer.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 6 })
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    companion object {
        const val EXTRA_PATH = "extra_path"
        const val REQ_CODE = 4201
    }
}
