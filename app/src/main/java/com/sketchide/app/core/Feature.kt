package com.sketchide.app.core

import androidx.annotation.DrawableRes
import com.sketchide.app.R

enum class FeatureStatus { AVAILABLE, PLANNED }

/**
 * A top-level IDE capability. [phase] is the development phase (1-8) in which it is
 * delivered. Only features marked [FeatureStatus.AVAILABLE] are actually implemented;
 * everything else is shown honestly as planned.
 */
data class Feature(
    val id: String,
    val title: String,
    val description: String,
    @DrawableRes val icon: Int,
    val phase: Int,
    val status: FeatureStatus = FeatureStatus.PLANNED,
)

object FeatureRegistry {

    val all: List<Feature> = listOf(
        Feature("new_project", "New Project", "Create a project from a template", R.drawable.ic_add, 2, FeatureStatus.AVAILABLE),
        Feature("open_project", "Open Project", "Open an existing project", R.drawable.ic_folder, 2, FeatureStatus.AVAILABLE),
        Feature("import_project", "Import Project", "Import an Android project", R.drawable.ic_download, 2, FeatureStatus.AVAILABLE),
        Feature("code_editor", "Code Editor", "Java and Kotlin editor", R.drawable.ic_code, 2, FeatureStatus.AVAILABLE),
        Feature("xml_designer", "XML Designer", "Visual screen designer", R.drawable.ic_widgets, 2, FeatureStatus.AVAILABLE),
        Feature("block_editor", "Visual Block Editor", "Sketchware-style blocks", R.drawable.ic_widgets, 3),
        Feature("jdk_manager", "JDK Manager", "Install and select JDKs", R.drawable.ic_memory, 4),
        Feature("gradle_manager", "Gradle Manager", "Gradle versions and cache", R.drawable.ic_build, 4),
        Feature("sdk_manager", "SDK Manager", "Android SDK components", R.drawable.ic_memory, 4),
        Feature("library_manager", "Library Manager", "Maven dependency resolution", R.drawable.ic_extension, 4),
        Feature("local_library", "Local Libraries", "AAR and JAR files", R.drawable.ic_extension, 4),
        Feature("native_library", "Native Libraries", "NDK, CMake and .so files", R.drawable.ic_extension, 4),
        Feature("ai_agent", "AI Agent", "Configurable coding agent", R.drawable.ic_auto_awesome, 5),
        Feature("github", "GitHub", "Repositories and Actions", R.drawable.ic_cloud, 5),
        Feature("build_apk", "Build APK", "Local and cloud builds", R.drawable.ic_build, 5),
        Feature("terminal", "Terminal and Logcat", "Commands and device logs", R.drawable.ic_code, 5),
        Feature("firebase", "Firebase", "Auth, databases, messaging", R.drawable.ic_cloud, 6),
        Feature("admob", "AdMob", "Ad units and integration", R.drawable.ic_extension, 6),
        Feature("maps", "Google Maps", "Maps SDK configuration", R.drawable.ic_extension, 6),
        Feature("compat", "Compatibility", "SDK, device and design checks", R.drawable.ic_build, 7),
        Feature("material3", "Material 3 Manager", "Themes, typography, shapes", R.drawable.ic_widgets, 7),
        Feature("manifest", "Manifest Manager", "Visual manifest editing", R.drawable.ic_code, 7),
        Feature("logo_editor", "Logo and Image Editor", "Icons and image tools", R.drawable.ic_widgets, 7),
        Feature("signature", "Signature Manager", "Keystores and signing", R.drawable.ic_build, 7),
        Feature(
            "settings", "Settings", "Appearance and preferences", R.drawable.ic_settings, 1,
            FeatureStatus.AVAILABLE,
        ),
    )

    /** Ids shown as quick actions on the Home dashboard, in display order. */
    val quickActionIds: List<String> = listOf(
        "new_project", "open_project", "import_project", "ai_agent", "block_editor",
        "sdk_manager", "library_manager", "github", "build_apk", "settings",
    )

    fun byId(id: String): Feature? = all.firstOrNull { it.id == id }

    val quickActions: List<Feature> get() = quickActionIds.mapNotNull(::byId)
}
