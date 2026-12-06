package com.sketchide.app.ui.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.google.android.material.color.DynamicColors
import com.sketchide.app.R
import com.sketchide.app.core.EditorPrefs
import com.sketchide.app.core.ThemeMode
import com.sketchide.app.core.ThemePrefs
import com.sketchide.app.databinding.FragmentSettingsBinding

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val context = requireContext()

        // Set the current state first, then attach listeners (avoids spurious callbacks).
        binding.themeToggle.check(
            when (ThemePrefs.mode(context)) {
                ThemeMode.SYSTEM -> R.id.theme_system
                ThemeMode.LIGHT -> R.id.theme_light
                ThemeMode.DARK -> R.id.theme_dark
            }
        )
        binding.themeToggle.addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            val mode = when (id) {
                R.id.theme_light -> ThemeMode.LIGHT
                R.id.theme_dark -> ThemeMode.DARK
                else -> ThemeMode.SYSTEM
            }
            ThemePrefs.setMode(context, mode)
        }

        setupEditorSettings()

        val dynamicAvailable = DynamicColors.isDynamicColorAvailable()
        binding.dynamicSwitch.isEnabled = dynamicAvailable
        binding.dynamicSwitch.isChecked = dynamicAvailable && ThemePrefs.dynamicColor(context)
        binding.dynamicHint.setText(
            if (dynamicAvailable) R.string.dynamic_color_hint else R.string.dynamic_color_unavailable
        )
        binding.dynamicSwitch.setOnCheckedChangeListener { _, checked ->
            ThemePrefs.setDynamicColor(context, checked)
            requireActivity().recreate()
        }
    }

    private fun setupEditorSettings() {
        val c = requireContext()
        binding.fontSlider.value = EditorPrefs.fontSize(c).toFloat()
        binding.fontLabel.text = "Font size: ${EditorPrefs.fontSize(c)} sp"
        binding.fontSlider.addOnChangeListener { _, v, fromUser ->
            if (fromUser) { EditorPrefs.setFontSize(c, v.toInt()); binding.fontLabel.text = "Font size: ${v.toInt()} sp" }
        }
        binding.tabToggle.check(when (EditorPrefs.tabSize(c)) { 2 -> R.id.tab_2; 8 -> R.id.tab_8; else -> R.id.tab_4 })
        binding.tabToggle.addOnButtonCheckedListener { _, id, checked ->
            if (checked) EditorPrefs.setTabSize(c, when (id) { R.id.tab_2 -> 2; R.id.tab_8 -> 8; else -> 4 })
        }
        binding.syntaxToggle.check(when (EditorPrefs.syntaxTheme(c)) {
            EditorPrefs.THEME_LIGHT -> R.id.syntax_light; EditorPrefs.THEME_DARK -> R.id.syntax_dark; else -> R.id.syntax_auto })
        binding.syntaxToggle.addOnButtonCheckedListener { _, id, checked ->
            if (checked) EditorPrefs.setSyntaxTheme(c, when (id) {
                R.id.syntax_light -> EditorPrefs.THEME_LIGHT; R.id.syntax_dark -> EditorPrefs.THEME_DARK; else -> EditorPrefs.THEME_AUTO })
        }
        binding.autosaveSwitch.isChecked = EditorPrefs.autosave(c)
        binding.autosaveSwitch.setOnCheckedChangeListener { _, on -> EditorPrefs.setAutosave(c, on) }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
