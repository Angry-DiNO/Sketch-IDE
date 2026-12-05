package com.sketchide.app.ui.tools

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import com.sketchide.app.MainActivity
import com.sketchide.app.R
import com.sketchide.app.core.FeatureRegistry
import com.sketchide.app.databinding.FragmentToolsBinding
import com.sketchide.app.ui.FeatureAdapter
import com.sketchide.app.ui.open

/** Lists every IDE module with its real implementation status. */
class ToolsFragment : Fragment() {

    private var _binding: FragmentToolsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _binding = FragmentToolsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val adapter = FeatureAdapter(compact = false) { it.open(view, requireActivity() as MainActivity) }
        binding.list.layoutManager =
            GridLayoutManager(requireContext(), resources.getInteger(R.integer.tool_span))
        binding.list.adapter = adapter
        adapter.submitList(FeatureRegistry.all.sortedBy { it.phase })
    }

    override fun onDestroyView() {
        binding.list.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
