package ru.zernyshko.app

import android.graphics.Bitmap
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/**
 * Vertical continuous list of ALL pages. Every page is an item, so the
 * user can scroll from page 1 to the last page in any tool mode.
 * Item height follows each page's aspect ratio so pages render full-width
 * and are never blank placeholders of the wrong size.
 */
class PageAdapter(
    private val pages: List<Bitmap?>,
    private val aspects: List<Float>,
    private val annotations: Map<Int, MutableList<Any>>,
    private val onPageBound: (Int, ZoomableDrawView) -> Unit
) : RecyclerView.Adapter<PageAdapter.PageViewHolder>() {

    class PageViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val drawView: ZoomableDrawView = view.findViewById(R.id.zoomDrawView)
        val label: TextView = view.findViewById(R.id.txtPageLabel)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageViewHolder {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_page, parent, false)
        return PageViewHolder(v)
    }

    override fun onBindViewHolder(holder: PageViewHolder, position: Int) {
        val width = holder.itemView.resources.displayMetrics.widthPixels
        val aspect = aspects.getOrElse(position) { 0.707f }.takeIf { it > 0f } ?: 0.707f
        val height = (width / aspect).toInt().coerceAtLeast(200)
        holder.itemView.layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, height
        )
        holder.label.text = "Page ${position + 1} / ${pages.size}"
        // Strokes belong to the page, not to the recycled view.
        holder.drawView.annotationItems = annotations[position] ?: mutableListOf()
        holder.drawView.pdfBitmap = pages[position]
        onPageBound(position, holder.drawView)
    }

    override fun getItemCount(): Int = pages.size
}
