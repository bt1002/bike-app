package app.merachride.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.merachride.update.AppUpdater

/**
 * App updates from GitHub. With [alwaysShow] (the log sheet) it also shows the installed version and a
 * "Check for updates" button; otherwise (the connect screen) it appears only when there's something to
 * do: an update, a download in progress, or a problem.
 */
@Composable
fun UpdateCard(updater: AppUpdater, alwaysShow: Boolean, modifier: Modifier = Modifier) {
    val state by updater.state.collectAsStateWithLifecycle()
    val quietState = state is AppUpdater.State.Idle || state is AppUpdater.State.UpToDate
    if (!alwaysShow && quietState) return

    val highlight = state is AppUpdater.State.Available || state is AppUpdater.State.NeedsPermission
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = if (highlight) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (val s = state) {
                AppUpdater.State.Idle, AppUpdater.State.UpToDate -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Version ${updater.installedVersionName}" +
                            if (s is AppUpdater.State.UpToDate) " · up to date" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = { updater.check() }) { Text("Check for updates") }
                }
                AppUpdater.State.Checking -> Text("Checking for updates…", style = MaterialTheme.typography.bodyMedium)
                is AppUpdater.State.Available -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Version 1.${s.release.versionCode} is available",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = { updater.update(s.release) }) { Text("Update") }
                }
                is AppUpdater.State.Downloading -> {
                    Text("Downloading version 1.${s.release.versionCode}…", style = MaterialTheme.typography.bodyMedium)
                    val p = s.progress
                    if (p != null) {
                        LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
                AppUpdater.State.Installing -> Text("Installing… Android will ask you to confirm.", style = MaterialTheme.typography.bodyMedium)
                is AppUpdater.State.NeedsPermission -> {
                    Text(
                        "Allow MerachRide to install updates (Android asks once), then tap Update.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = updater::openInstallPermissionSettings) { Text("Allow") }
                        Button(onClick = { updater.update(s.release) }) { Text("Update") }
                    }
                }
                is AppUpdater.State.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        s.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { updater.check() }) { Text("Try again") }
                }
            }
        }
    }
}
