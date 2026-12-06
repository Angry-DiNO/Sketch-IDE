package com.sketchide.app.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.sketchide.app.project.ProjectServices
import com.sketchide.app.util.Background
import com.sketchide.app.util.dp
import com.sketchide.app.util.themeColor
import androidx.recyclerview.widget.GridLayoutManager
import com.sketchide.app.BuildConfig
import com.sketchide.app.MainActivity
import com.sketchide.app.R
import com.sketchide.app.core.DeviceInfo
import com.sketchide.app.core.FeatureRegistry
import com.sketchide.app.databinding.FragmentHomeBinding
import com.sketchide.app.ui.FeatureAdapter
import com.sketchide.app.ui.open

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val adapter = FeatureAdapter(compact = true) { it.open(view, requireActivity() as MainActivity) }
        binding.quickActions.layoutManager =
            GridLayoutManager(requireContext(), resources.getInteger(R.integer.grid_span))
        binding.quickActions.adapter = adapter
        adapter.submitList(FeatureRegistry.quickActions)

        binding.version.text = getString(R.string.version_format, BuildConfig.VERSION_NAME)
        binding.environment.text = getString(
            R.string.environment_format,
            DeviceInfo.model(),
            DeviceInfo.androidVersion(),
            DeviceInfo.abis(),
        )
    }

    override fun onResume() {
        super.onResume()
        val repo = ProjectServices.repository(requireContext())
        Background.run({ repo.recent(5) }) { r ->
            val b = _binding ?: return@run
            val list = r.getOrDefault(emptyList())
            while (b.recentContainer.childCount > 1) b.recentContainer.removeViewAt(1)
            b.recentEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            for (p in list) {
                b.recentContainer.addView(TextView(requireContext()).apply {
                    text = "${p.name}\n${p.packageName} · ${p.language.label}"
                    setPadding(dp(8), dp(10), dp(8), dp(10))
                    setTextColor(requireContext().themeColor(com.google.android.material.R.attr.colorOnSurface))
                    background = android.util.TypedValue().let { tv ->
                        requireContext().theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
                        androidx.core.content.ContextCompat.getDrawable(requireContext(), tv.resourceId)
                    }
                    setOnClickListener {
                        repo.touch(p)
                        findNavController().navigate(R.id.workspaceFragment, bundleOf("projectPath" to p.dir.absolutePath))
                    }
                })
            }
        }
    }

    override fun onDestroyView() {
        binding.quickActions.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
