package app.merachride.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Updates the app from GitHub, like ShowTracker: reads the "latest" release ([LatestRelease]), downloads
 * MerachRide.apk and hands it to Android's installer, which asks "Update this app?". Every build is
 * signed with the same committed key, so the update installs over this one and keeps rides and workouts.
 * No new libraries: HttpURLConnection and MiniJson. UNVERIFIED: not yet built or run.
 */
class AppUpdater(private val app: Context, private val scope: CoroutineScope) {
    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val release: LatestRelease) : State
        /** [progress] 0..1, or null if the size is unknown. */
        data class Downloading(val release: LatestRelease, val progress: Float?) : State
        data object Installing : State
        /** Android needs "Install unknown apps" allowed for MerachRide first (once). */
        data class NeedsPermission(val release: LatestRelease) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _latest = MutableStateFlow<LatestRelease?>(null)
    /** The release found by the last successful check (also used for the watch app's update). */
    val latest: StateFlow<LatestRelease?> = _latest.asStateFlow()

    private var job: Job? = null

    /** This copy's versionCode: 1 for builds from Android Studio, the run number for GitHub builds. */
    val installedVersionCode: Long =
        try {
            val info = app.packageManager.getPackageInfo(app.packageName, 0)
            if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        } catch (e: Exception) {
            1L
        }

    val installedVersionName: String =
        try {
            app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "?"
        } catch (e: Exception) {
            "?"
        }

    /** Looks for a newer build. [quiet] (the check at app start) keeps errors out of sight. */
    fun check(quiet: Boolean = false) {
        if (job?.isActive == true) return
        job = scope.launch {
            if (!quiet) _state.value = State.Checking
            _state.value = try {
                val release = withContext(Dispatchers.IO) { LatestRelease.parse(httpGetText(LatestRelease.API_URL)) }
                _latest.value = release
                if (release.isNewerThan(installedVersionCode)) State.Available(release) else State.UpToDate
            } catch (e: Exception) {
                Log.w(TAG, "Update check failed", e)
                if (quiet) State.Idle else State.Failed(e.message ?: "Couldn't check for updates")
            }
        }
    }

    /** Downloads [release] and starts Android's install prompt. */
    fun update(release: LatestRelease) {
        if (job?.isActive == true) return
        if (!app.packageManager.canRequestPackageInstalls()) {
            _state.value = State.NeedsPermission(release)
            return
        }
        job = scope.launch {
            try {
                _state.value = State.Downloading(release, if (release.apkSize > 0) 0f else null)
                val apk = withContext(Dispatchers.IO) { download(release) }
                _state.value = State.Installing
                withContext(Dispatchers.IO) { install(apk) }
                // Android now shows its prompt (via InstallReceiver); the app restarts on the new version.
            } catch (e: Exception) {
                Log.w(TAG, "Update failed", e)
                _state.value = State.Failed("Update failed: ${e.message}")
            }
        }
    }

    /** Opens Android's "Install unknown apps" setting for MerachRide. */
    fun openInstallPermissionSettings() {
        app.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** Called by [InstallReceiver] when the install didn't go through. */
    fun onInstallFailed(message: String) {
        _state.value = State.Failed("Update failed: $message")
    }

    private fun download(release: LatestRelease): File {
        val dir = File(app.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "MerachRide-${release.versionCode}.apk")
        val conn = open(release.apkUrl, accept = "application/octet-stream")
        try {
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.apkSize
            conn.inputStream.use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastShown = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt()
                            if (pct != lastShown) {
                                lastShown = pct
                                _state.value = State.Downloading(release, (done.toFloat() / total).coerceAtMost(1f))
                            }
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        return out
    }

    private fun install(apk: File) {
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            apk.inputStream().use { input ->
                session.openWrite("base.apk", 0, apk.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pending = PendingIntent.getBroadcast(app, sessionId, Intent(app, InstallReceiver::class.java), flags)
            session.commit(pending.intentSender)
        }
    }

    private fun httpGetText(url: String): String {
        val conn = open(url, accept = "application/vnd.github+json")
        try {
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    /** Opens [url], following GitHub's redirect to its file storage, and fails with a readable message. */
    private fun open(url: String, accept: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 20_000
        conn.readTimeout = 60_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("Accept", accept)
        conn.setRequestProperty("User-Agent", "MerachRide/$installedVersionName")
        val code = conn.responseCode
        if (code !in 200..299) {
            conn.disconnect()
            throw IOException(
                when (code) {
                    404 -> "No published build yet"
                    403 -> "GitHub is limiting requests right now; try again later"
                    else -> "GitHub returned error $code"
                },
            )
        }
        return conn
    }

    companion object {
        private const val TAG = "MerachRide"
    }
}
