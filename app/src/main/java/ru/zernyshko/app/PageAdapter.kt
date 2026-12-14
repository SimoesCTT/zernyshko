package ru.zernyshko.app

import android.graphics.Bitmap
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView

class PageAdapter(
    private val pages: List<Bitmap?>,
    private val onPageBound: (Int, ZoomableDrawView) -> Unit
) : RecyclerView.Adapter<PageAdapter.PageViewHolder>() {

    class PageViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val drawView: ZoomableDrawView = view.findViewById(R.id.zoomDrawView)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageViewHolder {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_page, parent, false)
        return PageViewHolder(v)
    }

    override fun onBindViewHolder(holder: PageViewHolder, position: Int) {
        holder.drawView.pdfBitmap = pages[position]
        onPageBound(position, holder.drawView)
    }

    override fun getItemCount(): Int = pages.size
}
