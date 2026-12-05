package com.sketchide.app.ui

import android.view.View
import com.google.android.material.snackbar.Snackbar
import com.sketchide.app.MainActivity
import com.sketchide.app.R
import com.sketchide.app.core.Feature
import com.sketchide.app.core.FeatureStatus

/** Opens an available feature; clearly reports that planned features are not implemented yet. */
fun Feature.open(anchor: View, activity: MainActivity) {
    if (status == FeatureStatus.AVAILABLE) {
        if (id == "settings") activity.openDestination(R.id.settingsFragment)
    } else {
        Snackbar.make(
            anchor,
            anchor.context.getString(R.string.not_implemented, title, phase),
            Snackbar.LENGTH_SHORT,
        ).show()
    }
}
