package app.rybbitclient.feature.update

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rybbitclient.core.ui.components.hapticClickable
import app.rybbitclient.core.ui.glass.glass
import app.rybbitclient.core.ui.motion.rememberAnimationsEnabled
import app.rybbitclient.core.ui.theme.Spacing
import app.rybbitclient.core.update.AppUpdate
import app.rybbitclient.core.update.AppUpdater
import app.rybbitclient.core.update.UpdateState

private const val SCRIM_ALPHA = 0.4f
private val CARD_SHAPE = RoundedCornerShape(32.dp)

/** The "Check for updates" row in Settings. */
@Composable
fun UpdateRow(updater: AppUpdater) {
    val state by updater.state.collectAsStateWithLifecycle()
    val supporting = if (!updater.enabled) {
        "Off in debug builds, which can't be replaced by a release"
    } else {
        when (val current = state) {
            UpdateState.Idle -> "Get new releases from GitHub"
            UpdateState.Checking -> "Checking…"
            UpdateState.UpToDate -> "You're on the latest version"
            is UpdateState.Available -> "Version ${current.update.version} is available"
            is UpdateState.Downloading -> "Downloading ${current.update.version}…"
            is UpdateState.Ready -> "Version ${current.update.version} is ready to install"
            is UpdateState.Failed -> current.message
        }
    }
    ListItem(
        headlineContent = { Text("Check for updates") },
        supportingContent = { Text(supporting) },
        leadingContent = { Icon(Icons.Outlined.SystemUpdate, contentDescription = null) },
        modifier = Modifier.hapticClickable(enabled = updater.enabled, onClick = updater::checkNow),
    )
}

/** [content] with the update card over it while a release is being offered. */
@Composable
fun UpdateOverlay(updater: AppUpdater, content: @Composable () -> Unit) {
    val state by updater.state.collectAsStateWithLifecycle()
    val prompt by updater.prompt.collectAsStateWithLifecycle()
    UpdateCardHost(
        state = state.takeIf { prompt },
        onDownload = updater::download,
        onInstall = updater::install,
        onDismiss = updater::dismiss,
        content = content,
    )
}

/**
 * A frosted card that expands up from the bottom edge over a scrim, and grows or shrinks as the update moves
 * from offered to downloading to ready. It is drawn in the app's own window, not a sheet or dialog, because
 * a backdrop blur only sees content in the same window. [state] is null when nothing should be offered.
 */
@Composable
fun UpdateCardHost(
    state: UpdateState?,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val offer = state?.takeIf { it.offeredUpdate() != null }
    // The last offer stays on the card while it animates away.
    var shown by remember { mutableStateOf(offer) }
    if (offer != null) shown = offer
    val open = offer != null
    val animate = rememberAnimationsEnabled()
    Box(Modifier.fillMaxSize()) {
        // Screen readers stay on the card while it is up, as they would with a dialog.
        Box(if (open) Modifier.clearAndSetSemantics {} else Modifier) { content() }
        // Registered when the card opens and after the content, so it beats the NavHost's back handling.
        if (open) BackHandler(onBack = onDismiss)
        AnimatedVisibility(
            visible = open,
            enter = if (animate) fadeIn() else EnterTransition.None,
            exit = if (animate) fadeOut() else ExitTransition.None,
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = SCRIM_ALPHA))
                    .clickable(interactionSource = null, indication = null, onClickLabel = "Later", onClick = onDismiss),
            )
        }
        AnimatedVisibility(
            visible = open,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                // Same bottom margin as the dock, so the card covers it completely.
                .padding(start = Spacing.screenGutter, end = Spacing.screenGutter, bottom = Spacing.md)
                .widthIn(max = 560.dp),
            enter = if (animate) expandVertically(expandFrom = Alignment.Top) + fadeIn() else EnterTransition.None,
            exit = if (animate) shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut() else ExitTransition.None,
        ) {
            shown?.let { UpdateCard(it, animate, onDownload, onInstall, onDismiss) }
        }
    }
}

private fun UpdateState.offeredUpdate(): AppUpdate? = when (this) {
    is UpdateState.Available -> update
    is UpdateState.Downloading -> update
    is UpdateState.Ready -> update
    is UpdateState.Failed -> update
    UpdateState.Idle, UpdateState.Checking, UpdateState.UpToDate -> null
}

@Composable
private fun UpdateCard(
    state: UpdateState,
    animate: Boolean,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    val update = state.offeredUpdate() ?: return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glass(CARD_SHAPE)
            // Taps on the card must not fall through to the scrim.
            .pointerInput(Unit) { detectTapGestures {} }
            .semantics { paneTitle = "App update" }
            .then(if (animate) Modifier.animateContentSize() else Modifier)
            .verticalScroll(rememberScrollState())
            .padding(Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Icon(Icons.Outlined.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                text = "Version ${update.version}",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() },
            )
        }
        when (state) {
            is UpdateState.Available -> Notes(state.update.notes)
            is UpdateState.Downloading -> {
                Text("Downloading…", style = MaterialTheme.typography.bodyMedium)
                val progress = state.progress
                if (progress == null) {
                    LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                }
            }
            is UpdateState.Ready -> Text(
                "Downloaded and verified. If Android asks, allow installs from this app, then tap Install again.",
                style = MaterialTheme.typography.bodyMedium,
            )
            is UpdateState.Failed -> Text(state.message, style = MaterialTheme.typography.bodyMedium)
            UpdateState.Idle, UpdateState.Checking, UpdateState.UpToDate -> Unit
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.End)) {
            TextButton(onClick = onDismiss) { Text("Later") }
            when (state) {
                is UpdateState.Available -> Button(onClick = onDownload) { Text("Update") }
                is UpdateState.Ready -> Button(onClick = onInstall) { Text("Install") }
                is UpdateState.Failed -> Button(onClick = onDownload) { Text("Try again") }
                else -> Unit
            }
        }
    }
}

@Composable
private fun Notes(notes: String) {
    Text(
        text = notes.ifBlank { "A new release is available." },
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
    )
}
