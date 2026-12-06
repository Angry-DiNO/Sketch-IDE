package com.sketchide.app.ui

import android.view.View
import com.google.android.material.snackbar.Snackbar
import com.sketchide.app.MainActivity
import com.sketchide.app.R
import com.sketchide.app.core.Feature
import com.sketchide.app.core.FeatureStatus
import com.sketchide.app.project.ProjectServices

/** Opens an available feature; clearly reports that planned features are not implemented yet. */
fun Feature.open(anchor: View, activity: MainActivity) {
    if (status == FeatureStatus.AVAILABLE) {
        when (id) {
            "settings" -> activity.openDestination(R.id.settingsFragment)
            "new_project", "import_project" -> {
                ProjectServices.pendingAction = id
                activity.openDestination(R.id.projectsFragment)
            }
            "open_project" -> activity.openDestination(R.id.projectsFragment)
            "code_editor", "xml_designer" -> {
                activity.openDestination(R.id.projectsFragment)
                Snackbar.make(anchor, "Open a project, then tap a file. Layout XML files open in the designer.", Snackbar.LENGTH_LONG).show()
            }
        }
    } else {
        Snackbar.make(
            anchor,
            anchor.context.getString(R.string.not_implemented, title, phase),
            Snackbar.LENGTH_SHORT,
        ).show()
    }
}
