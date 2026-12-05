package com.sketchide.app.core

import android.os.Build

/** Facts about the device that matter to an IDE (ABI decides which toolchains can run). */
object DeviceInfo {
    fun androidVersion(): String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    fun abis(): String = Build.SUPPORTED_ABIS.joinToString(", ")

    fun model(): String = "${Build.MANUFACTURER} ${Build.MODEL}"

    fun is64BitArm(): Boolean = Build.SUPPORTED_ABIS.contains("arm64-v8a")
}
