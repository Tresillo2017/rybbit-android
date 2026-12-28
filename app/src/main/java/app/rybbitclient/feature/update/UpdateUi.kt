package app.rybbitclient.feature.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rybbitclient.core.ui.components.hapticClickable
import app.rybbitclient.core.ui.theme.Spacing
import app.rybbitclient.core.update.AppUpdate
import app.rybbitclient.core.update.AppUpdater
import app.rybbitclient.core.update.UpdateState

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

/** Shown over whatever screen is open while an update is being offered. */
@Composable
fun UpdateDialog(updater: AppUpdater) {
    val state by updater.state.collectAsStateWithLifecycle()
    val prompt by updater.prompt.collectAsStateWithLifecycle()
    if (!prompt) return
    when (val current = state) {
        is UpdateState.Available -> Dialog(current.update, "Update", updater::download, updater::dismiss) {
            Notes(current.update.notes)
        }
        is UpdateState.Downloading -> Dialog(current.update, null, {}, updater::dismiss) {
            val progress = current.progress
            if (progress == null) {
                LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            } else {
                LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
        }
        is UpdateState.Ready -> Dialog(current.update, "Install", updater::install, updater::dismiss) {
            Text("Downloaded and verified. If Android asks, allow installs from this app, then tap Install again.")
        }
        is UpdateState.Failed -> current.update?.let { update ->
            Dialog(update, "Try again", updater::download, updater::dismiss) { Text(current.message) }
        }
        else -> Unit
    }
}

@Composable
private fun Dialog(
    update: AppUpdate,
    confirmLabel: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.SystemUpdate, contentDescription = null) },
        title = { Text("Version ${update.version}") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) { content() } },
        confirmButton = { if (confirmLabel != null) TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Later") } },
    )
}

@Composable
private fun Notes(notes: String) {
    Text(
        text = notes.ifBlank { "A new release is available." },
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
    )
}
