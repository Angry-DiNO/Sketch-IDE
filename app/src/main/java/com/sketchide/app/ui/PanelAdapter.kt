package com.sketchide.app.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.sketchide.app.R
import com.sketchide.app.editor.PanelItem

class PanelAdapter(private val onClick: (PanelItem) -> Unit) : RecyclerView.Adapter<PanelAdapter.Holder>() {
    private var items: List<PanelItem> = emptyList()

    class Holder(val text: TextView) : RecyclerView.ViewHolder(text)

    fun submit(list: List<PanelItem>) { items = list; notifyDataSetChanged() }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_panel, parent, false) as TextView)

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.text.text = item.text
        holder.text.setOnClickListener { onClick(item) }
    }

    override fun getItemCount() = items.size
}
