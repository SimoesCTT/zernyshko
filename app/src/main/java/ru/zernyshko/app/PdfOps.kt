package ru.zernyshko.app

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.multipdf.Splitter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

object PdfOps {
    private const val TAG = "ZernyshkoOps"

    data class SearchHit(val pageIndex: Int, val snippet: String)

    /** Search text in the PDF. Returns up to `maxHits` hits per page. */
    fun search(src: File, query: String, maxHits: Int = 20): List<SearchHit> {
        if (query.isBlank()) return emptyList()
        try {
            // Force GlyphList static init on whatever thread this is, before PDFTextStripper touches it
            Class.forName("com.tom_roush.pdfbox.pdmodel.font.encoding.GlyphList", true, javaClass.classLoader)
        } catch (_: Throwable) { }
        val q = query.lowercase()
        val results = mutableListOf<SearchHit>()
        try {
            com.tom_roush.pdfbox.pdmodel.PDDocument.load(src).use { doc ->
                val stripper = com.tom_roush.pdfbox.text.PDFTextStripper()
                for (i in 0 until doc.numberOfPages) {
                    if (results.size >= maxHits) break
                    stripper.startPage = i + 1
                    stripper.endPage = i + 1
                    val text = try { stripper.getText(doc) } catch (_: Exception) { "" }
                    if (text.isEmpty()) continue
                    val lower = text.lowercase()
                    var idx = lower.indexOf(q)
                    var perPage = 0
                    while (idx >= 0 && perPage < 5) {
                        val start = (idx - 40).coerceAtLeast(0)
                        val end = (idx + query.length + 40).coerceAtMost(text.length)
                        val snippet = text.substring(start, end).replace("\n", " ").trim()
                        results += SearchHit(i, snippet)
                        perPage++
                        idx = lower.indexOf(q, idx + query.length)
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("ZernyshkoSearch", "search failed: ${e.message}", e)
        }
        return results
    }

    fun init(context: Context) { PDFBoxResourceLoader.init(context.applicationContext) }

    fun merge(context: Context, files: List<File>, outName: String): File {
        val merger = PDFMergerUtility()
        files.forEach { merger.addSource(it) }
        val out = File(context.filesDir, outName)
        merger.destinationFileName = out.absolutePath
        merger.mergeDocuments(null)
        return out
    }

    fun splitAllPages(context: Context, src: File, prefix: String): List<File> {
        val results = mutableListOf<File>()
        PDDocument.load(src).use { doc ->
            Splitter().split(doc).forEachIndexed { idx, single ->
                val out = File(context.filesDir, "${prefix}_p${idx + 1}.pdf")
                single.save(out); single.close(); results += out
            }
        }
        return results
    }

    fun extractPages(context: Context, src: File, pages: List<Int>, outName: String): File {
        PDDocument.load(src).use { srcDoc ->
            PDDocument().use { outDoc ->
                val source = srcDoc.pages
                for (p in pages) if (p in 1..source.count) outDoc.importPage(source[p - 1])
                val out = File(context.filesDir, outName)
                outDoc.save(out); return out
            }
        }
    }

    fun rotate(context: Context, src: File, page: Int?, degrees: Int, outName: String): File {
        require(degrees % 90 == 0)
        PDDocument.load(src).use { doc ->
            val pages = if (page == null) doc.pages.toList() else listOf(doc.pages[page])
            pages.forEach { p -> p.rotation = (p.rotation + degrees + 360) % 360 }
            val out = File(context.filesDir, outName)
            doc.save(out); return out
        }
    }

    fun reorder(context: Context, src: File, order: List<Int>, outName: String): File {
        PDDocument.load(src).use { srcDoc ->
            val total = srcDoc.pages.count
            require(order.size == total && order.all { it in 1..total })
            PDDocument().use { outDoc ->
                order.forEach { outDoc.importPage(srcDoc.pages[it - 1]) }
                val out = File(context.filesDir, outName)
                outDoc.save(out); return out
            }
        }
    }

    fun deletePages(context: Context, src: File, pages: List<Int>, outName: String): File {
        PDDocument.load(src).use { doc ->
            pages.sortedDescending().forEach { p ->
                if (p in 1..doc.pages.count) doc.pages.remove(p - 1)
            }
            val out = File(context.filesDir, outName)
            doc.save(out); return out
        }
    }

    /**
     * Real compression: downsample every embedded raster image and re-encode as JPEG
     * with DCTDecode via JPEGFactory, which is the ONLY reliable way on PDFBox-Android
     * to avoid the raw-RGB blowup from createFromByteArray.
     */
    fun compress(context: Context, src: File, outName: String, quality: Int = 60, maxDim: Int = 1280): File {
        PDDocument.load(src).use { doc ->
            var touched = 0
            var skipped = 0
            for (page in doc.pages) {
                val resources = page.resources ?: continue
                val (t, s) = downsampleImages(doc, resources, quality, maxDim)
                touched += t; skipped += s
            }
            Log.d(TAG, "compress touched=$touched skipped=$skipped")
            val out = File(context.filesDir, outName)
            doc.save(out)
            Log.d(TAG, "compress saved ${src.length()} → ${out.length()} B")
            return out
        }
    }

    private fun downsampleImages(doc: PDDocument, resources: PDResources, quality: Int, maxDim: Int): Pair<Int, Int> {
        var touched = 0; var skipped = 0
        for (name in resources.xObjectNames) {
            try {
                val xobj = resources.getXObject(name)
                if (xobj !is PDImageXObject) continue
                val bmp: Bitmap? = xobj.image
                if (bmp == null) { skipped++; continue }
                val w = bmp.width; val h = bmp.height
                if (w <= 0 || h <= 0) { skipped++; continue }
                val scale = minOf(1.0, maxDim.toDouble() / maxOf(w, h))
                val nw = (w * scale).toInt().coerceAtLeast(1)
                val nh = (h * scale).toInt().coerceAtLeast(1)
                if (scale >= 0.95 && quality >= 80) { skipped++; continue }

                val resized = if (scale < 0.95) Bitmap.createScaledBitmap(bmp, nw, nh, true) else bmp
                val bos = ByteArrayOutputStream()
                resized.compress(Bitmap.CompressFormat.JPEG, quality, bos)
                val jpegBytes = bos.toByteArray()
                bos.close()
                if (resized !== bmp) resized.recycle()

                val newImg = JPEGFactory.createFromStream(doc, ByteArrayInputStream(jpegBytes))
                // ensure DCTDecode filter is applied so bytes stay compressed
                newImg.cosObject.setItem(COSName.FILTER, COSName.DCT_DECODE)
                resources.put(name, newImg)
                touched++
                Log.d(TAG, "img $name ${w}x${h} → ${nw}x$nh jpeg=${jpegBytes.size}B")
            } catch (e: Exception) {
                skipped++
                Log.w(TAG, "img $name skipped: ${e.message}")
            }
        }
        return touched to skipped
    }

    fun resaveOnly(context: Context, src: File, outName: String): File {
        PDDocument.load(src).use { doc ->
            val out = File(context.filesDir, outName)
            doc.save(out); return out
        }
    }

    /** Split into pages, pack all outputs into a single ZIP in filesDir. */
    fun splitToZip(context: android.content.Context, src: File, zipName: String): File {
        val pages = splitAllPages(context, src, "split")
        val zipFile = File(context.filesDir, zipName)
        java.util.zip.ZipOutputStream(zipFile.outputStream().buffered()).use { zos ->
            for (f in pages) {
                zos.putNextEntry(java.util.zip.ZipEntry(f.name))
                f.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
        return zipFile
    }

    /** Render one page at high resolution and save as JPG. Returns the file. */
    fun exportPageToJpg(context: android.content.Context, src: File, pageIndex: Int, quality: Int = 90): File {
        val bmp = PdfOcr.renderPage(context, src, pageIndex, scale = 2.5f)
        val out = File(context.filesDir, "page_${pageIndex + 1}_${System.currentTimeMillis()}.jpg")
        out.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, it) }
        bmp.recycle()
        return out
    }

    /** Combine images into a single PDF. */
    fun imagesToPdf(context: android.content.Context, imageUris: List<android.net.Uri>, outName: String): File {
        PDDocument().use { doc ->
            for (uri in imageUris) {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Cannot open $uri")
                val bmp = android.graphics.BitmapFactory.decodeStream(input)
                input.close()
                if (bmp == null) continue

                val page = com.tom_roush.pdfbox.pdmodel.PDPage(
                    com.tom_roush.pdfbox.pdmodel.common.PDRectangle(
                        bmp.width.toFloat(), bmp.height.toFloat()
                    )
                )
                doc.addPage(page)

                val img = com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
                    .createFromImage(doc, bmp)
                com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(img, 0f, 0f, bmp.width.toFloat(), bmp.height.toFloat())
                }
                bmp.recycle()
            }
            val out = File(context.filesDir, outName)
            doc.save(out)
            return out
        }
    }
}
