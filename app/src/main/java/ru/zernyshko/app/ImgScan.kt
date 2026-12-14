package ru.zernyshko.app

import android.content.Context
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File

object ImgScan {
    fun scan(context: Context, src: File): String {
        PDDocument.load(src).use { doc ->
            var count = 0
            var totalPixels = 0L
            for (page in doc.pages) {
                val res = page.resources ?: continue
                for (name in res.xObjectNames) {
                    val x = res.getXObject(name) ?: continue
                    if (x is PDImageXObject) {
                        count++
                        totalPixels += (x.width.toLong() * x.height.toLong())
                    }
                }
            }
            return "images=$count totalPixels=$totalPixels pages=${doc.numberOfPages}"
        }
    }
}
