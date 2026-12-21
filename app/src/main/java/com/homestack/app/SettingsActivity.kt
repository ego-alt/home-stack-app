package com.homestack.app

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** Stack settings, from any icon's long-press menu. Opening it checks for an update. */
class SettingsActivity : ComponentActivity() {

    private var state by mutableStateOf(
        SettingsState(address = "", reach = Reach.Checking, shown = emptyMap(), version = "", update = UpdateState.Checking)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        // Light icons on the dark page, whatever the phone's own theme.
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        super.onCreate(savedInstanceState)
        state = state.copy(
            address = Stack.address(this),
            shown = StackApp.onHomeScreen.associateWith(::isShown),
            version = installedVersion(this).second,
        )
        setContent {
            StackTheme {
                Box(Modifier.fillMaxSize().background(Color(StackApp.Dashboard.background)).safeDrawingPadding()) {
                    SettingsScreen(
                        state = state,
                        onBack = ::finish,
                        onSaveAddress = ::saveAddress,
                        onShow = ::show,
                        onOpenDashboard = { startActivity(Intent(this@SettingsActivity, DashboardActivity::class.java)) },
                        onCheck = ::checkForUpdate,
                        onInstall = ::downloadUpdate,
                    )
                }
            }
        }
        checkReach()
        checkForUpdate()
    }

    private fun saveAddress(address: String) {
        Stack.setAddress(this, address)
        state = state.copy(address = Stack.address(this))
        checkReach()
        checkForUpdate()
    }

    /** Whether anything answers at the address: any reply will do (signed out is still an answer). */
    private fun checkReach() {
        state = state.copy(reach = Reach.Checking)
        val address = state.address
        lifecycleScope.launch {
            val answered = withContext(Dispatchers.IO) {
                runCatching {
                    (URL("$address/").openConnection() as HttpURLConnection).run {
                        connectTimeout = 8_000
                        readTimeout = 8_000
                        instanceFollowRedirects = false
                        try { responseCode > 0 } finally { disconnect() }
                    }
                }.getOrDefault(false)
            }
            if (state.address == address) state = state.copy(reach = if (answered) Reach.Answering else Reach.NoAnswer)
        }
    }

    private fun checkForUpdate() {
        state = state.copy(update = UpdateState.Checking)
        lifecycleScope.launch { state = state.copy(update = Updates.check(this@SettingsActivity, state.address)) }
    }

    private fun downloadUpdate() {
        state = state.copy(update = UpdateState.Downloading)
        lifecycleScope.launch {
            val apk = Updates.download(this@SettingsActivity, state.address)
            if (apk == null) {
                state = state.copy(update = UpdateState.Failed)
            } else {
                checkForUpdate()
                install(this@SettingsActivity, apk)
            }
        }
    }

    private fun component(app: StackApp) = ComponentName(this, "$packageName.${app.name}Activity")

    private fun isShown(app: StackApp): Boolean =
        packageManager.getComponentEnabledSetting(component(app)) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED

    private fun show(app: StackApp, shown: Boolean) {
        val setting = if (shown) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        packageManager.setComponentEnabledSetting(component(app), setting, PackageManager.DONT_KILL_APP)
        state = state.copy(shown = state.shown + (app to shown))
    }
}
