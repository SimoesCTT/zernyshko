package ru.zernyshko.app

import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.text.InputType
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AnnotateActivity : AppCompatActivity() {
    private val scope = MainScope()
    private lateinit var src: File
    private lateinit var workingFile: File
    private lateinit var pageList: RecyclerView
    private lateinit var layoutManager: LinearLayoutManager
    private lateinit var txtPageIndicator: Button
    private lateinit var btnPrevPage: Button
    private lateinit var btnNextPage: Button
    private lateinit var adapter: PageAdapter
    private var totalPages = 1
    private var currentPage = 0
    private var currentTool: ToolMode = ToolMode.NONE
    private val bitmaps = mutableListOf<Bitmap?>()
    private val aspects = mutableListOf<Float>()
    private val pageSizes = mutableListOf<Pair<Float, Float>>()
    /** Annotations per page, surviving view recycling while scrolling. */
    private val annotations = mutableMapOf<Int, MutableList<Any>>()
    private val drawViews = mutableMapOf<Int, ZoomableDrawView>()

    private val createDoc = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == RESULT_OK) {
            val uri = res.data?.data ?: return@registerForActivityResult
            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    workingFile.inputStream().use { it.copyTo(out) }
                }
                Log.d("ZernyshkoAnnotate", "SAVED workingFile=${workingFile.absolutePath} size=${workingFile.length()}")
                Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_annotate)
        PdfOps.init(this)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val path = intent.getStringExtra(EXTRA_PATH) ?: run { finish(); return }
        src = File(path)
        workingFile = savedInstanceState?.getString("workingFile")?.let { File(it) } ?: src
        supportActionBar?.title = src.name

        PDDocument.load(workingFile).use { doc ->
            totalPages = doc.numberOfPages
            for (page in doc.pages) {
                val mb = page.mediaBox
                pageSizes.add(mb.width to mb.height)
                aspects.add(if (mb.height > 0) mb.width / mb.height else 0.707f)
            }
        }

        pageList = findViewById(R.id.pageList)
        txtPageIndicator = findViewById(R.id.txtPageIndicator)
        btnPrevPage = findViewById(R.id.btnPrevPage)
        btnNextPage = findViewById(R.id.btnNextPage)

        repeat(totalPages) { bitmaps.add(null); annotations[it] = mutableListOf() }

        adapter = PageAdapter(bitmaps, aspects, annotations) { idx, view ->
            drawViews[idx] = view
            view.currentTool = currentTool
            view.onTextTapListener = { x, y -> runOnUiThread { showTextDialog(idx, view, x, y) } }
            view.onScrollRequestListener = { dy -> pageList.scrollBy(0, dy) }
            // Render every page as it scrolls into view (and its neighbours),
            // so no page is ever blank.
            ensurePageRendered(idx)
            ensurePageRendered(idx + 1)
        }
        layoutManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        pageList.layoutManager = layoutManager
        pageList.adapter = adapter
        pageList.setHasFixedSize(false)
        pageList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                val first = layoutManager.findFirstVisibleItemPosition()
                if (first >= 0 && first != currentPage) {
                    currentPage = first
                    updatePageNav()
                }
                val last = layoutManager.findLastVisibleItemPosition()
                for (i in first..last + 1) ensurePageRendered(i)
            }
        })

        findViewById<Button>(R.id.btnModeMove).setOnClickListener { setTool(ToolMode.NONE, "Move — pan & pinch") }
        findViewById<Button>(R.id.btnModeDraw).setOnClickListener { setTool(ToolMode.DRAW, "Draw") }
        findViewById<Button>(R.id.btnModeHighlight).setOnClickListener { setTool(ToolMode.HIGHLIGHT, "Marker") }
        findViewById<Button>(R.id.btnModeText).setOnClickListener { setTool(ToolMode.TEXT, "Text — tap to place") }
        findViewById<Button>(R.id.btnModeRedact).setOnClickListener { setTool(ToolMode.REDACT, "Redact") }
        findViewById<Button>(R.id.btnModeSign).setOnClickListener { setTool(ToolMode.SIGN, "Sign") }

        findViewById<Button>(R.id.btnUndo).setOnClickListener { annotations[currentPage]?.let { if (it.isNotEmpty()) it.removeAt(it.lastIndex) }; drawViews[currentPage]?.invalidate() }
        findViewById<Button>(R.id.btnClear).setOnClickListener { annotations[currentPage]?.clear(); drawViews[currentPage]?.invalidate() }
        findViewById<Button>(R.id.btnApply).setOnClickListener { confirmApply() }
        findViewById<Button>(R.id.btnApply).setOnLongClickListener {
            confirmApplyAll()
            true
        }
        findViewById<Button>(R.id.btnSave).setOnClickListener { savePdf() }

        btnPrevPage = findViewById(R.id.btnPrevPage)
        btnNextPage = findViewById(R.id.btnNextPage)
        btnPrevPage.setOnClickListener { goToPage(currentPage - 1) }
        btnNextPage.setOnClickListener { goToPage(currentPage + 1) }
        txtPageIndicator.setOnClickListener { showGoToPageDialog() }
        updatePageNav()
        ensurePageRendered(0)
        ensurePageRendered(1)
        ensurePageRendered(2)
    }


    /** Jump to a 0-based page, clamped to the document. Works in every
     *  tool mode, unlike swipe paging which Sign/Draw touch handling blocks. */
    private fun goToPage(page: Int) {
        val target = PageNavigation.clampPage(page, totalPages)
        // Apply immediately and synchronously: update our own page state
        // first, then scroll the page list to it, so
        // the page actually changes even if onPageSelected is delayed or
        // it works in Sign mode too.
        currentPage = target
        drawViews[target]?.currentTool = currentTool
        updatePageNav()
        ensurePageRendered(target)
        ensurePageRendered(target - 1)
        ensurePageRendered(target + 1)
        layoutManager.scrollToPositionWithOffset(target, 0)
    }

    private fun updatePageNav() {
        txtPageIndicator.text = "Page ${currentPage + 1} / $totalPages"
        btnPrevPage.isEnabled = PageNavigation.canGoPrev(currentPage)
        btnNextPage.isEnabled = PageNavigation.canGoNext(currentPage, totalPages)
    }

    private fun showGoToPageDialog() {
        if (totalPages <= 1) return
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "1–$totalPages"
            setText((currentPage + 1).toString())
            setSelection(text.length)
        }
        AlertDialog.Builder(this)
            .setTitle("Go to page")
            .setView(input)
            .setPositiveButton("Go") { _, _ ->
                val entered = input.text.toString().toIntOrNull()
                if (entered == null) {
                    Toast.makeText(this, "Enter a page number 1–$totalPages", Toast.LENGTH_SHORT).show()
                } else {
                    goToPage(PageNavigation.pageIndexForInput(entered, totalPages))
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun ensurePageRendered(page: Int) {
        if (page !in 0 until totalPages) return
        if (bitmaps[page] != null) return
        Thread {
            try {
                val bmp = PdfOcr.renderPage(this, workingFile, page, scale = 1.5f)
                bitmaps[page] = bmp
                runOnUiThread { adapter.notifyItemChanged(page) }
            } catch (e: Exception) {
                Log.e("ZernyshkoAnnotate", "render page $page failed: ${e.message}")
            }
        }.start()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("workingFile", workingFile.absolutePath)
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    private fun setTool(t: ToolMode, label: String) {
        currentTool = t
        drawViews.values.forEach { it.currentTool = t }
        Toast.makeText(this, label, Toast.LENGTH_SHORT).show()
    }

    private fun showTextDialog(pageIndex: Int, view: ZoomableDrawView, x: Float, y: Float) {
        val input = EditText(this)
        input.hint = "Type text"
        AlertDialog.Builder(this)
            .setTitle("Place text on page ${pageIndex + 1}")
            .setView(input)
            .setPositiveButton("Place") { _, _ ->
                val text = input.text.toString()
                if (text.isNotEmpty()) view.addText(text, x, y)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun confirmApply() {
        if (annotations[currentPage].isNullOrEmpty()) {
            Toast.makeText(this, "Nothing to apply on this page", Toast.LENGTH_SHORT).show(); return
        }
        AlertDialog.Builder(this)
            .setTitle("Apply to page ${currentPage + 1}?")
            .setMessage("This burns annotations into this page.")
            .setPositiveButton("Apply") { _, _ -> applyPage(currentPage) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun applyPage(pageIndex: Int) {
        val items = annotations[pageIndex]?.toList() ?: return
        val progress = ProgressDialog(this).apply {
            setMessage("Applying…"); setCancelable(false); show()
        }
        val outName = "annotated_${System.currentTimeMillis()}.pdf"
        scope.launch {
            try {
                val sourceAtStart = workingFile
                val newFile = withContext(Dispatchers.IO) {
                    val renderBmp = PdfOcr.renderPage(this@AnnotateActivity, sourceAtStart, pageIndex, scale = 2f)
                    val annotated = Bitmap.createBitmap(renderBmp.width, renderBmp.height, Bitmap.Config.ARGB_8888)
                    val canvas = android.graphics.Canvas(annotated)
                    canvas.drawBitmap(renderBmp, 0f, 0f, null)

                    // Stroke coords are in scale-1.5 bitmap space; map to render space.
                    run {
                        val (pw, ph) = pageSizes.getOrElse(pageIndex) { 612f to 792f }
                        val sx = renderBmp.width.toFloat() / (pw * 1.5f)
                        val sy = renderBmp.height.toFloat() / (ph * 1.5f)
                        canvas.save()
                        canvas.scale(sx, sy)
                        for (item in items) {
                            when (item) {
                                is ZoomableDrawView.Stroke -> canvas.drawPath(item.path, item.paint)
                                is ZoomableDrawView.HighlightItem -> canvas.drawRect(item.rect, item.paint)
                                is ZoomableDrawView.RedactItem -> canvas.drawRect(item.rect, item.paint)
                                is ZoomableDrawView.TextItem -> canvas.drawText(item.text, item.x, item.y, item.paint)
                            }
                        }
                        canvas.restore()
                    }
                    renderBmp.recycle()

                    PDDocument.load(sourceAtStart).use { doc ->
                        val page = doc.pages[pageIndex]
                        val mb = page.mediaBox
                        val sc = items.mapNotNull { st -> if (st is ZoomableDrawView.Stroke) java.lang.String.format("#%08X", st.paint.color) else null }
                        android.util.Log.d("ZernyshkoAnnotate", "STROKE COLORS: $sc")
                        val cpx = annotated.getPixel(annotated.width/2, annotated.height/2)
                        android.util.Log.d("ZernyshkoAnnotate", "CENTER PIXEL: #%08X".format(cpx))
                        val topLeftPx = annotated.getPixel(annotated.width/4, annotated.height/4)
                        android.util.Log.d("ZernyshkoAnnotate", "QUARTER PIXEL: #%08X".format(topLeftPx))
                        val img = LosslessFactory.createFromImage(doc, annotated)
                        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                            cs.drawImage(img, 0f, 0f, mb.width, mb.height)
                        }
                        annotated.recycle()
                        val out = File(filesDir, outName)
                        doc.save(out)
                        Log.d("ZernyshkoAnnotate", "APPLY page=$pageIndex saved=${out.absolutePath} size=${out.length()}")
                        out
                    }
                }
                workingFile = newFile
                Log.d("ZernyshkoAnnotate", "ASSIGNED workingFile=${workingFile.absolutePath} size=${workingFile.length()}")
                annotations[pageIndex]?.clear()
                bitmaps[pageIndex] = null
                ensurePageRendered(pageIndex)
                setTool(ToolMode.NONE, "Applied — back to Move")
                progress.dismiss()
            } catch (e: Exception) {
                Log.e("ZernyshkoAnnotate", "APPLY FAILED: ${e.message}", e)
                progress.dismiss()
                Toast.makeText(this@AnnotateActivity, "Apply failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }


    private fun confirmApplyAll() {
        val pagesWithContent = annotations.filter { it.value.isNotEmpty() }.keys.sorted()
        if (pagesWithContent.isEmpty()) {
            Toast.makeText(this, "No annotations on any page", Toast.LENGTH_SHORT).show(); return
        }
        AlertDialog.Builder(this)
            .setTitle("Apply all ${pagesWithContent.size} annotated pages?")
            .setMessage("Pages: ${pagesWithContent.map { it + 1 }.joinToString()}")
            .setPositiveButton("Apply All") { _, _ -> applyAll(pagesWithContent) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun applyAll(pages: List<Int>) {
        val progress = ProgressDialog(this).apply {
            setMessage("Applying…"); setCancelable(false); show()
        }
        scope.launch {
            try {
                var wf = workingFile
                withContext(Dispatchers.IO) {
                    for (pageIndex in pages) {
                        val items = annotations[pageIndex]?.toList() ?: continue
                        val renderBmp = PdfOcr.renderPage(this@AnnotateActivity, wf, pageIndex, scale = 2f)
                        val annotated = Bitmap.createBitmap(renderBmp.width, renderBmp.height, Bitmap.Config.ARGB_8888)
                        val canvas = android.graphics.Canvas(annotated)
                        canvas.drawBitmap(renderBmp, 0f, 0f, null)
                        run {
                            val (pw, ph) = pageSizes.getOrElse(pageIndex) { 612f to 792f }
                            val sx = renderBmp.width.toFloat() / (pw * 1.5f)
                            val sy = renderBmp.height.toFloat() / (ph * 1.5f)
                            canvas.save(); canvas.scale(sx, sy)
                            for (item in items) {
                                when (item) {
                                    is ZoomableDrawView.Stroke -> canvas.drawPath(item.path, item.paint)
                                    is ZoomableDrawView.HighlightItem -> canvas.drawRect(item.rect, item.paint)
                                    is ZoomableDrawView.RedactItem -> canvas.drawRect(item.rect, item.paint)
                                    is ZoomableDrawView.TextItem -> canvas.drawText(item.text, item.x, item.y, item.paint)
                                }
                            }
                            canvas.restore()
                        }
                        renderBmp.recycle()

                        val tmp = File(filesDir, "apply_tmp_${System.currentTimeMillis()}.pdf")
                        PDDocument.load(wf).use { doc ->
                            val page = doc.pages[pageIndex]
                            val mb = page.mediaBox
                            val img = LosslessFactory.createFromImage(doc, annotated)
                            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                                cs.drawImage(img, 0f, 0f, mb.width, mb.height)
                            }
                            annotated.recycle()
                            doc.save(tmp)
                        }
                        wf = tmp
                    }
                }
                workingFile = wf
                for (p in pages) {
                    annotations[p]?.clear()
                    bitmaps[p] = null
                }
                // Notify adapter items to re-render
                pages.forEach { adapter.notifyItemChanged(it) }
                setTool(ToolMode.NONE, "Applied all — back to Move")
                progress.dismiss()
            } catch (e: Exception) {
                progress.dismiss()
                Toast.makeText(this@AnnotateActivity, "Apply all failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun savePdf() {
        Log.d("ZernyshkoAnnotate", "SAVE tapped workingFile=${workingFile.absolutePath} size=${workingFile.length()}")
        val baseName = src.nameWithoutExtension
        createDoc.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/pdf"
            putExtra(Intent.EXTRA_TITLE, "${baseName}_annotated.pdf")
        })
    }

    companion object { const val EXTRA_PATH = "extra_path" }
}
