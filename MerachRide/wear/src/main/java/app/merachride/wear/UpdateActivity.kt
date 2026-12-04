package app.merachride.wear

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text

/**
 * Installs the update the phone sent ([WatchUpdates.ready]). Opened from the "Update ready" notification,
 * so the app is on screen and Android can show its confirmation. UNVERIFIED: not yet built or run.
 */
class UpdateActivity : ComponentActivity() {
    private var message by mutableStateOf("")
    private var showAllow by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colors.background)
                        .padding(horizontal = 18.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(message, textAlign = TextAlign.Center, style = MaterialTheme.typography.caption1)
                    if (showAllow) {
                        Chip(onClick = ::openAllowSetting, label = { Text("Allow") })
                        Chip(onClick = ::start, label = { Text("Try again") })
                    }
                }
            }
        }
        getSystemService(NotificationManager::class.java).cancel(UpdateListenerService.NOTIFICATION_ID)
        start()
    }

    private fun start() {
        val apk = WatchUpdates.ready(this)
        if (!apk.exists()) {
            message = "No update waiting."
            showAllow = false
            return
        }
        if (!packageManager.canRequestPackageInstalls()) {
            message = "Allow MerachRide to install apps. If the watch has no such setting, run on a PC:\n" +
                "adb shell appops set $packageName REQUEST_INSTALL_PACKAGES allow"
            showAllow = true
            WatchUpdates.report(this, WatchProtocol.ApkStatus.Kind.NEEDS_PERMISSION)
            return
        }
        showAllow = false
        message = "Installing…"
        WatchUpdates.report(this, WatchProtocol.ApkStatus.Kind.INSTALLING)
        try {
            install(apk)
        } catch (e: Exception) {
            message = "Couldn't install: ${e.message}"
            WatchUpdates.report(this, WatchProtocol.ApkStatus.Kind.FAILED, e.message)
        }
    }

    private fun install(apk: java.io.File) {
        val installer = packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(packageName)
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            apk.inputStream().use { input ->
                session.openWrite("base.apk", 0, apk.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }
            val pending = PendingIntent.getBroadcast(
                this,
                sessionId,
                Intent(this, WatchInstallReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            session.commit(pending.intentSender)
        }
    }

    private fun openAllowSetting() {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
        } catch (e: ActivityNotFoundException) {
            message = "This watch has no such setting. On a PC run:\n" +
                "adb shell appops set $packageName REQUEST_INSTALL_PACKAGES allow"
        }
    }
}
