package com.example.ambience.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ListItem
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import com.example.ambience.plex.ConnectionKind
import com.example.ambience.plex.PlexResource
import com.example.ambience.plex.ServerConnector
import kotlinx.coroutines.delay

private val PlexAccent = Color(0xFFE5A00D)
private val ErrorText = Color(0xFFFF8A80)
private val ScreenPadding = Modifier.padding(horizontal = 80.dp, vertical = 56.dp)

@Composable
fun LoadingScreen(state: UiState.Loading) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(state.message, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
fun SignInScreen(state: UiState.SignIn) {
    // The code can sit on screen for up to 15 minutes; don't let the screensaver hide it.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    Row(
        modifier = Modifier.fillMaxSize().then(ScreenPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(72.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("Sign in to Plex", style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.height(32.dp))
            Text("1.  On your phone or computer, go to", style = MaterialTheme.typography.titleLarge)
            Text("plex.tv/link", style = MaterialTheme.typography.displaySmall, color = PlexAccent)
            Spacer(Modifier.height(24.dp))
            Text("2.  Enter this code", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                text = state.code ?: "····",
                fontSize = 96.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                letterSpacing = 20.sp,
            )
            Spacer(Modifier.height(16.dp))
            if (state.code != null) Countdown(state.expiresAtMs)
            state.status?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodyLarge)
            }
        }
        state.qr?.let { qr ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // Plex's QR is white on transparent, so it needs a dark backing.
                Box(
                    Modifier
                        .size(280.dp)
                        .background(Color(0xFF1C2127), RoundedCornerShape(16.dp))
                        .padding(20.dp),
                ) {
                    Image(bitmap = qr, contentDescription = "QR code that opens plex.tv/link with this code", modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(12.dp))
                Text("Or scan to open the link page", style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun Countdown(expiresAtMs: Long) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(expiresAtMs) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val left = ((expiresAtMs - now) / 1000).coerceAtLeast(0)
    Text(
        "A new code appears in %d:%02d".format(left / 60, left % 60),
        style = MaterialTheme.typography.bodyLarge,
        color = Color.White.copy(alpha = 0.7f),
    )
}

@Composable
fun ServerPickerScreen(
    state: UiState.PickServer,
    onPick: (String) -> Unit,
    onRefresh: () -> Unit,
    onSignOut: () -> Unit,
    onCancel: () -> Unit,
) {
    BackHandler(enabled = state.canCancel, onBack = onCancel)
    val firstItem = remember { FocusRequester() }

    Column(Modifier.fillMaxSize().then(ScreenPadding)) {
        Text("Choose a Plex server", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(8.dp))
        Text("Ambience Player will play your videos from this server.", style = MaterialTheme.typography.bodyLarge)
        state.error?.let {
            Spacer(Modifier.height(16.dp))
            Text(it, style = MaterialTheme.typography.titleMedium, color = ErrorText)
        }
        Spacer(Modifier.height(24.dp))
        if (state.servers.isEmpty()) {
            Text("No Plex servers were found on this account.", style = MaterialTheme.typography.titleLarge)
        } else {
            Column(Modifier.width(760.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.servers.forEachIndexed { index, server ->
                    ListItem(
                        selected = false,
                        onClick = { onPick(server.clientIdentifier) },
                        modifier = if (index == 0) Modifier.focusRequester(firstItem) else Modifier,
                        headlineContent = { Text(server.name.ifBlank { "Unnamed server" }) },
                        supportingContent = { Text(describe(server)) },
                        trailingContent = {
                            if (state.connectingId == server.clientIdentifier) Text("Connecting…")
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(32.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val refreshModifier = if (state.servers.isEmpty()) Modifier.focusRequester(firstItem) else Modifier
            OutlinedButton(onClick = onRefresh, modifier = refreshModifier) { Text("Refresh list") }
            OutlinedButton(onClick = onSignOut) { Text("Sign out") }
        }
    }
    LaunchedEffect(state.servers) { runCatching { firstItem.requestFocus() } }
}

private fun describe(server: PlexResource): String = listOf(
    if (server.owned) "Your server" else server.sourceTitle?.let { "Shared by $it" } ?: "Shared with you",
    if (server.presence) "Online" else "Offline",
    when {
        server.connections.any { it.local && !it.relay } -> "Local connection available"
        server.connections.any { !it.relay } -> "Remote only"
        server.connections.isNotEmpty() -> "Relay only"
        else -> "No addresses"
    },
).joinToString("  ·  ")

@Composable
fun HomeScreen(
    state: UiState.Home,
    onPlayTest: () -> Unit,
    onChangeServer: () -> Unit,
    onSignOut: () -> Unit,
) {
    val firstButton = remember { FocusRequester() }
    val c = state.connection
    val route = when (c.kind) {
        ConnectionKind.LOCAL -> "Local network"
        ConnectionKind.REMOTE -> "Over the internet"
        ConnectionKind.RELAY -> "Through Plex Relay (limited bandwidth)"
    } + if (c.secure) ", secure (HTTPS)" else ", plain HTTP"

    Column(Modifier.fillMaxSize().then(ScreenPadding), verticalArrangement = Arrangement.Center) {
        Text("Connected to ${c.serverName}", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(12.dp))
        Text("$route  ·  ${ServerConnector.hostOf(c.uri)}", style = MaterialTheme.typography.titleLarge)
        state.userName?.let {
            Spacer(Modifier.height(8.dp))
            Text("Signed in to Plex as $it", style = MaterialTheme.typography.bodyLarge)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Library browsing arrives in the next phase.",
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White.copy(alpha = 0.6f),
        )
        Spacer(Modifier.height(40.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = onPlayTest, modifier = Modifier.focusRequester(firstButton)) { Text("Play test video") }
            OutlinedButton(onClick = onChangeServer) { Text("Change server") }
            OutlinedButton(onClick = onSignOut) { Text("Sign out") }
        }
    }
    LaunchedEffect(Unit) { runCatching { firstButton.requestFocus() } }
}

@Composable
fun ProblemScreen(state: UiState.Problem, onRetry: () -> Unit, onSignOut: () -> Unit) {
    val retry = remember { FocusRequester() }
    Column(Modifier.fillMaxSize().then(ScreenPadding), verticalArrangement = Arrangement.Center) {
        Text(state.title, style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(12.dp))
        Text(state.detail, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(40.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = onRetry, modifier = Modifier.focusRequester(retry)) { Text("Try again") }
            OutlinedButton(onClick = onSignOut) { Text("Sign out") }
        }
    }
    LaunchedEffect(state) { runCatching { retry.requestFocus() } }
}
