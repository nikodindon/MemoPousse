package com.nikodindon.memopousse.ui

import android.app.UiModeManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in visual inspection aid. Only changes this app's theme; restore after inspection. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 31)
class ThemePreviewTest {
    @Test fun appOnlyThemePreview() {
        val mode = InstrumentationRegistry.getArguments().getString("ux_theme")
        assumeTrue("Requires explicit visual inspection phase", mode != null)
        val manager = ApplicationProvider.getApplicationContext<android.app.Application>()
            .getSystemService(UiModeManager::class.java)
        manager.setApplicationNightMode(when (mode) {
            "light" -> UiModeManager.MODE_NIGHT_NO
            "dark" -> UiModeManager.MODE_NIGHT_YES
            "restore" -> UiModeManager.MODE_NIGHT_AUTO // Clears app override on Android 15.
            else -> error("Unknown preview mode")
        })
    }
}
