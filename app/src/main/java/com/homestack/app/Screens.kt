package com.homestack.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// The stack's dark palette (gruvbox, like Tapes and Calendar).
private val Ground = Color(0xFF1D2021)
private val Card = Color(0xFF282828)
private val Line = Color(0xFF32302F)
private val Ink = Color(0xFFEBDBB2)
private val Quiet = Color(0xFFA89984)
private val Accent = Color(0xFF83A598)
private val Good = Color(0xFFB8BB26)
private val Bad = Color(0xFFE08A6A)

@Composable
fun StackTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Accent, onPrimary = Ground, background = Ground, onBackground = Ink,
        surface = Ground, onSurface = Ink, surfaceVariant = Card, onSurfaceVariant = Quiet, outline = Color(0xFF504945),
    ),
    content = content,
)

/** When the stack didn't answer: what was tried, and when. */
data class Offline(val triedAt: String, val address: String)

/** In place of the page when the stack can't be reached; the app tries again every 30 seconds. */
@Composable
fun OfflineScreen(app: StackApp, offline: Offline, onRetry: () -> Unit, onOpenTailscale: (() -> Unit)?) {
    val accent = Color(app.accent)
    Column(
        Modifier.fillMaxSize().background(Color(app.background)).padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(app.label, color = accent, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(36.dp))
        Box(Modifier.size(64.dp).clip(CircleShape).background(accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_wifi_off), contentDescription = null, tint = accent, modifier = Modifier.size(30.dp))
        }
        Text("Can't reach the home stack", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, lineHeight = 32.sp)
        Text("Tried at ${offline.triedAt}, and trying again every 30 seconds.", color = Quiet, fontSize = 15.sp, lineHeight = 23.sp)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.04f)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Tailscale", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text("No answer", color = Bad, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
            Text(offline.address, color = Quiet, fontSize = 13.sp)
        }
        Text("The Pi may be off, or this phone isn't on Tailscale.", color = Quiet, fontSize = 15.sp, lineHeight = 23.sp)
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onRetry,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(app.background)),
        ) { Text("Try again", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
        if (onOpenTailscale != null) {
            OutlinedButton(onClick = onOpenTailscale, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("Open Tailscale", color = Ink, fontSize = 16.sp)
            }
        }
    }
}

/** Whether the stack answered at the address in settings. */
enum class Reach { Checking, Answering, NoAnswer }

/** Where an update stands. */
sealed interface UpdateState {
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data object SignedOut : UpdateState
    data object Unreachable : UpdateState
    data class Available(val release: Release) : UpdateState
    data object Downloading : UpdateState
    data object Failed : UpdateState
}

data class SettingsState(
    val address: String,
    val reach: Reach,
    val shown: Map<StackApp, Boolean>,
    val version: String,
    val update: UpdateState,
)

/** Stack settings: where the stack is, which icons are on the home screen, the dashboard and updates. */
@Composable
fun SettingsScreen(
    state: SettingsState,
    onBack: () -> Unit,
    onSaveAddress: (String) -> Unit,
    onShow: (StackApp, Boolean) -> Unit,
    onOpenDashboard: () -> Unit,
    onCheck: () -> Unit,
    onInstall: () -> Unit,
) {
    var address by remember(state.address) { mutableStateOf(state.address) }
    Column(
        Modifier.fillMaxSize().background(Ground).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
            IconButton(onClick = onBack, modifier = Modifier.padding(end = 4.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Ink)
            }
            Text("Stack settings", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
        }

        Heading("Where the stack is")
        Section {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Tailscale address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    val (text, color) = when (state.reach) {
                        Reach.Checking -> "Checking…" to Quiet
                        Reach.Answering -> "Answering" to Good
                        Reach.NoAnswer -> "No answer" to Bad
                    }
                    Text(text, color = color, fontSize = 13.sp)
                    if (Stack.normalize(address) != state.address) {
                        OutlinedButton(onClick = { onSaveAddress(address) }) { Text("Save", color = Ink) }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        Heading("On your home screen")
        Section {
            StackApp.onHomeScreen.forEachIndexed { i, app ->
                if (i > 0) Divider()
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(Color(app.accent)))
                    Text(app.label, color = Ink, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    val shown = state.shown[app] == true
                    // The last icon can't go: settings is reached from an icon's long-press menu.
                    val lastOne = shown && state.shown.count { it.value } == 1
                    Switch(
                        checked = shown,
                        onCheckedChange = { onShow(app, it) },
                        enabled = !lastOne,
                        colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Ground),
                    )
                }
            }
        }
        Text("Turning an app off takes its icon off the home screen.", color = Quiet, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))

        Heading("More")
        Section {
            Item("Dashboard", "Deploys, status and power") {
                OutlinedButton(onClick = onOpenDashboard) { Text("Open", color = Ink) }
            }
            Divider()
            val (detail, action) = when (val update = state.update) {
                UpdateState.Checking -> "Checking for updates…" to null
                UpdateState.UpToDate -> "Up to date" to ("Check now" to onCheck)
                UpdateState.SignedOut -> "Open an app and sign in first" to ("Check now" to onCheck)
                UpdateState.Unreachable -> "Couldn't reach the dashboard" to ("Try again" to onCheck)
                is UpdateState.Available -> "${update.release.versionName} is ready" to ("Update" to onInstall)
                UpdateState.Downloading -> "Downloading…" to null
                UpdateState.Failed -> "The download didn't finish" to ("Try again" to onInstall)
            }
            Item("Version ${state.version}", detail) {
                action?.let { (label, onClick) -> OutlinedButton(onClick = onClick) { Text(label, color = Ink) } }
            }
        }
    }
}

@Composable
private fun Heading(text: String) = Text(text, color = Quiet, fontSize = 13.sp, fontWeight = FontWeight.Medium)

@Composable
private fun Section(content: @Composable () -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card)) { content() }

@Composable
private fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(Line))

@Composable
private fun Item(title: String, detail: String, action: @Composable () -> Unit) =
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, color = Ink, fontSize = 15.sp)
            Text(detail, color = Quiet, fontSize = 13.sp)
        }
        action()
    }
