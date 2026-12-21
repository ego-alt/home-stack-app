package com.homestack.app

import androidx.compose.runtime.Composable
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The app's own screens, drawn as on a phone, to look at: CI keeps them with each run. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotsTest {
    private fun shot(name: String, content: @Composable () -> Unit) =
        captureRoboImage("screenshots/$name.png") { StackTheme { content() } }

    private val settings = SettingsState(
        address = "https://pi.example.ts.net:8443", reach = Reach.Answering,
        shown = StackApp.onHomeScreen.associateWith { true }, version = "1.0.1", update = UpdateState.UpToDate,
    )

    @Test fun offline() = shot("offline") {
        OfflineScreen(StackApp.Library, Offline("16:52", "pi.example.ts.net:8443"), onRetry = {}, onOpenTailscale = {})
    }

    @Test fun settings() = shot("settings") { SettingsScreen(settings, {}, {}, { _, _ -> }, {}, {}, {}) }

    @Test fun settingsWithAnUpdate() = shot("settings-update") {
        SettingsScreen(settings.copy(update = UpdateState.Available(Release(2, "1.0.2", ""))), {}, {}, { _, _ -> }, {}, {}, {})
    }
}
