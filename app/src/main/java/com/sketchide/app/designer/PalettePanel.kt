package com.sketchide.app.designer

import android.content.ClipData
import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.sketchide.app.R
import com.sketchide.app.core.DesignerPrefs
import com.sketchide.app.ui.Dialogs
import com.sketchide.app.util.dp

/**
 * Searchable component palette with expandable categories, recently used components, favorites and
 * custom views. Tap a row to insert it, long-press to drag it into the preview.
 */
class PalettePanel @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    /** Called when a component should be inserted (tap or custom view dialog). */
    var onAdd: ((Component) -> Unit)? = null

    private var query = ""
    private var favorites = DesignerPrefs.favorites(context)
    private var recent = DesignerPrefs.recentComponents(context)
    private var customTags = DesignerPrefs.customTags(context)
    private var expanded = DesignerPrefs.expandedSections(context)
    private var rows: List<PaletteRow> = emptyList()
    private val adapter = Adapter()

    init {
        orientation = VERTICAL
        val til = TextInputLayout(context, null, com.google.android.material.R.attr.textInputOutlinedDenseStyle).apply {
            hint = "Search components"
            setPadding(dp(12), dp(8), dp(12), 0)
            isHintAnimationEnabled = false
        }
        val edit = TextInputEditText(til.context).apply { setSingleLine(); importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO }
        til.addView(edit)
        addView(til, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { query = s?.toString().orEmpty(); rebuild() }
        })
        val list = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            adapter = this@PalettePanel.adapter
            clipToPadding = false
        }
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        rebuild()
    }

    private fun rebuild() {
        rows = PaletteModel.rows(query, favorites, recent, customTags, expanded)
        adapter.notifyDataSetChanged()
    }

    /** Records a use so the component shows up under "Recently used". */
    fun noteUsed(component: Component) {
        recent = PaletteModel.pushRecent(recent, component.key)
        DesignerPrefs.setRecentComponents(context, recent)
        rebuild()
    }

    private fun toggleFavorite(c: Component) {
        favorites = PaletteModel.toggle(favorites, c.key)
        DesignerPrefs.setFavorites(context, favorites)
        rebuild()
    }

    private fun toggleSection(id: String) {
        expanded = PaletteModel.toggle(expanded, id)
        DesignerPrefs.setExpandedSections(context, expanded)
        rebuild()
    }

    private fun addCustomView() {
        Dialogs.prompt(context, "Custom view", "Class name, e.g. com.example.MyView", "", "Add",
            validate = { ComponentPalette.customTagError(it.trim()) }) { raw ->
            val tag = raw.trim()
            if (tag !in customTags) {
                customTags = customTags + tag
                DesignerPrefs.setCustomTags(context, customTags)
            }
            expanded = expanded + PaletteModel.CUSTOM
            rebuild()
            onAdd?.invoke(ComponentPalette.customComponent(tag))
        }
    }

    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = rows.size
        override fun getItemViewType(position: Int) = when (rows[position]) {
            is PaletteRow.Header -> 0
            is PaletteRow.Item -> 1
            PaletteRow.AddCustom -> 2
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            val v = when (viewType) {
                0 -> inflater.inflate(R.layout.item_palette_header, parent, false)
                1 -> inflater.inflate(R.layout.item_palette, parent, false)
                else -> inflater.inflate(R.layout.item_palette, parent, false)
            }
            return object : RecyclerView.ViewHolder(v) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val v = holder.itemView
            when (val row = rows[position]) {
                is PaletteRow.Header -> {
                    v.findViewById<TextView>(R.id.title).text = row.title
                    v.findViewById<TextView>(R.id.count).text = row.count.toString()
                    v.findViewById<ImageView>(R.id.chevron).rotation = if (row.expanded) 90f else 0f
                    v.setOnClickListener { toggleSection(row.id) }
                    v.setOnLongClickListener(null)
                }
                is PaletteRow.Item -> {
                    val c = row.component
                    v.findViewById<TextView>(R.id.glyph).text = ComponentIcon.glyph(c.tag.substringAfterLast('.'))
                    v.findViewById<TextView>(R.id.label).text = c.label
                    val fav = v.findViewById<ImageButton>(R.id.favorite)
                    fav.visibility = View.VISIBLE
                    fav.setImageResource(if (row.favorite) R.drawable.ic_star else R.drawable.ic_star_border)
                    fav.contentDescription = if (row.favorite) "Remove from favorites" else "Add to favorites"
                    fav.setOnClickListener { toggleFavorite(c) }
                    v.setOnClickListener { onAdd?.invoke(c) }
                    v.setOnLongClickListener { src ->
                        src.startDragAndDrop(ClipData.newPlainText("add", c.key), View.DragShadowBuilder(src), PreviewCanvas.Payload.Add(c.key), 0)
                    }
                }
                PaletteRow.AddCustom -> {
                    v.findViewById<TextView>(R.id.glyph).text = "+"
                    v.findViewById<TextView>(R.id.label).text = "Add custom view…"
                    v.findViewById<View>(R.id.favorite).visibility = View.GONE
                    v.setOnClickListener { addCustomView() }
                    v.setOnLongClickListener(null)
                }
            }
        }
    }
}
