package com.sketchide.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.sketchide.app.R
import com.sketchide.app.core.Feature
import com.sketchide.app.core.FeatureStatus
import com.sketchide.app.databinding.ItemFeatureBinding

/** Shows features as cards. [compact] hides the description and status (dashboard tiles). */
class FeatureAdapter(
    private val compact: Boolean,
    private val onClick: (Feature) -> Unit,
) : ListAdapter<Feature, FeatureAdapter.Holder>(Diff) {

    class Holder(val binding: ItemFeatureBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemFeatureBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val feature = getItem(position)
        val b = holder.binding
        b.icon.setImageResource(feature.icon)
        b.title.text = feature.title
        b.description.text = feature.description
        b.description.visibility = if (compact) View.GONE else View.VISIBLE
        b.status.visibility = if (compact) View.GONE else View.VISIBLE
        b.status.text = if (feature.status == FeatureStatus.AVAILABLE) {
            b.root.context.getString(R.string.status_available)
        } else {
            b.root.context.getString(R.string.status_phase, feature.phase)
        }
        b.root.setOnClickListener { onClick(feature) }
    }

    private object Diff : DiffUtil.ItemCallback<Feature>() {
        override fun areItemsTheSame(a: Feature, b: Feature) = a.id == b.id
        override fun areContentsTheSame(a: Feature, b: Feature) = a == b
    }
}
