package com.sketchide.app

import android.app.Application
import com.sketchide.app.core.ThemePrefs

class SketchIdeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ThemePrefs.applyNightMode(this)
    }
}
