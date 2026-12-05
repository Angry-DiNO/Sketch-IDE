package com.sketchide.app.ui.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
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

    override fun onDestroyView() {
        binding.quickActions.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
