package app.merachride.update

import android.content.Context
import android.net.Uri
import android.util.Log
import app.merachride.awaitTask
import app.merachride.protocol.WatchProtocol
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Node
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Updates the MerachRide watch app from the phone, so the watch never needs a PC after the first install:
 * asks the watch which version it has, downloads MerachRide-watch.apk from the same "latest" GitHub
 * release as the phone app, and streams it to the watch over a Data Layer channel
 * ([WatchProtocol.PATH_APK]). The watch app (`wear/UpdateListenerService`) checks it and shows a
 * notification; tapping it installs, with Android's confirmation on the watch.
 *
 * The watch must allow MerachRide to "install unknown apps" once; Wear OS often hides that setting, so
 * it's an adb command at the first install (README). UNVERIFIED: not yet built or run.
 */
class WatchUpdater(private val app: Context, private val scope: CoroutineScope) {
    sealed interface State {
        /** Not checked yet, or no release known. */
        data object Unknown : State
        /** No reachable watch with the MerachRide watch app. */
        data object NoWatch : State
        data class UpToDate(val watchName: String?, val watchVersion: Long) : State
        data class Available(val watchName: String?, val watchVersion: Long, val release: LatestRelease) : State
        data class Downloading(val progress: Float?) : State
        data class Sending(val watchName: String?) : State
        /** What the watch reported ([WatchProtocol.ApkStatus]). */
        data class OnWatch(val status: WatchProtocol.ApkStatus) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Unknown)
    val state: StateFlow<State> = _state.asStateFlow()

    private val messages = Wearable.getMessageClient(app)
    private val channels = Wearable.getChannelClient(app)
    private val capabilities = Wearable.getCapabilityClient(app)
    private var job: Job? = null
    @Volatile private var versionReply: CompletableDeferred<Long>? = null

    init {
        try {
            messages.addListener(::onMessage)
        } catch (e: Exception) {
            Log.w(TAG, "Wear OS messaging unavailable", e)
        }
    }

    /** Asks the watch for its version and compares it with [release]. Quiet: problems just hide the offer. */
    fun refresh(release: LatestRelease) {
        if (release.watchApkUrl == null || job?.isActive == true) return
        job = scope.launch {
            val watch = findWatch()
            if (watch == null) {
                _state.value = State.NoWatch
                return@launch
            }
            val version = askVersion(watch)
            _state.value = when {
                version == null -> State.NoWatch // Watch app too old to answer, or the watch is out of reach.
                release.versionCode > version -> State.Available(watch.displayName, version, release)
                else -> State.UpToDate(watch.displayName, version)
            }
        }
    }

    /** Downloads the watch APK from [release] and sends it to the watch. */
    fun send(release: LatestRelease) {
        val url = release.watchApkUrl ?: return
        if (job?.isActive == true) return
        job = scope.launch {
            try {
                val watch = findWatch() ?: throw IllegalStateException("The watch isn't reachable")
                _state.value = State.Downloading(if (release.watchApkSize > 0) 0f else null)
                val apk = withContext(Dispatchers.IO) { download(url, release) }
                _state.value = State.Sending(watch.displayName)
                val channel = channels.openChannel(watch.id, WatchProtocol.PATH_APK).awaitTask()
                channels.sendFile(channel, Uri.fromFile(apk)).awaitTask()
                // The watch answers on PATH_APK_STATUS (onMessage) once it has the whole file.
            } catch (e: Exception) {
                Log.w(TAG, "Watch update failed", e)
                _state.value = State.Failed("Couldn't send the update to the watch: ${e.message}")
            }
        }
    }

    private fun onMessage(e: MessageEvent) {
        when (e.path) {
            WatchProtocol.PATH_VERSION -> WatchProtocol.decodeVersion(e.data)?.let { versionReply?.complete(it) }
            WatchProtocol.PATH_APK_STATUS -> WatchProtocol.ApkStatus.decode(e.data)?.let { _state.value = State.OnWatch(it) }
        }
    }

    private suspend fun askVersion(watch: Node): Long? {
        val reply = CompletableDeferred<Long>()
        versionReply = reply
        return try {
            messages.sendMessage(watch.id, WatchProtocol.PATH_VERSION_REQUEST, null).awaitTask()
            withTimeoutOrNull(VERSION_TIMEOUT_MS) { reply.await() }
        } catch (e: Exception) {
            null
        } finally {
            versionReply = null
        }
    }

    private suspend fun findWatch(): Node? = try {
        val info = capabilities.getCapability(WatchProtocol.WATCH_CAPABILITY, CapabilityClient.FILTER_REACHABLE).awaitTask()
        info.nodes.firstOrNull { it.isNearby } ?: info.nodes.firstOrNull()
    } catch (e: Exception) {
        null
    }

    private fun download(url: String, release: LatestRelease): File {
        val dir = File(app.cacheDir, "watch-update").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "MerachRide-watch-${release.versionCode}.apk")
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 20_000
        conn.readTimeout = 60_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("Accept", "application/octet-stream")
        try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("GitHub returned error ${conn.responseCode}")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.watchApkSize
            conn.inputStream.use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPct = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt()
                            if (pct != lastPct) {
                                lastPct = pct
                                _state.value = State.Downloading((done.toFloat() / total).coerceAtMost(1f))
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

    private companion object {
        const val TAG = "MerachRide"
        const val VERSION_TIMEOUT_MS = 8_000L
    }
}
