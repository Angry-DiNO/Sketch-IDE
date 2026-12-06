package com.sketchide.app

import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.google.android.material.color.DynamicColors
import com.sketchide.app.core.ThemePrefs
import com.sketchide.app.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        if (ThemePrefs.dynamicColor(this)) {
            DynamicColors.applyToActivityIfAvailable(this)
        }
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Edge-to-edge: pad for the system bars and the on-screen keyboard. The bottom navigation
        // handles the navigation-bar inset itself, so that inset is only added while it is hidden.
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val navVisible = binding.bottomNav.visibility == View.VISIBLE
            val bottom = when {
                ime > 0 -> ime
                navVisible -> 0
                else -> bars.bottom
            }
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bottom)
            insets
        }

        val navHost = supportFragmentManager.findFragmentById(R.id.nav_host) as NavHostFragment
        binding.bottomNav.setupWithNavController(navHost.navController)
        val topLevel = setOf(R.id.homeFragment, R.id.projectsFragment, R.id.toolsFragment, R.id.settingsFragment)
        navHost.navController.addOnDestinationChangedListener { _, destination, _ ->
            binding.bottomNav.visibility = if (destination.id in topLevel) View.VISIBLE else View.GONE
            ViewCompat.requestApplyInsets(binding.root)
        }
    }

    /** Selects a bottom-navigation destination (menu item ids equal destination ids). */
    fun openDestination(destinationId: Int) {
        binding.bottomNav.selectedItemId = destinationId
    }
}
