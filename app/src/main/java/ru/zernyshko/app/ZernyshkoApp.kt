package ru.zernyshko.app

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class ZernyshkoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(this)
        try {
            // Force GlyphList static init on the main thread
            Class.forName("com.tom_roush.pdfbox.pdmodel.font.encoding.GlyphList", true, classLoader)
            android.util.Log.d("ZernyshkoApp", "GlyphList pre-loaded OK")
        } catch (e: Throwable) {
            android.util.Log.e("ZernyshkoApp", "GlyphList pre-load failed", e)
        }
    }
}
