package app.merachride.wear

/**
 * Messages between the phone app and the MerachRide watch app (Wear OS Data Layer, `MessageClient`).
 * Unit-tested through the phone app's identical copy.
 *
 * KEEP IN SYNC with `app/src/main/java/app/merachride/protocol/WatchProtocol.kt` (a copy, so the two
 * modules don't need a shared library module).
 */
object WatchProtocol {
    /** Watch → phone: latest heart rate, payload is the bpm as ASCII digits (e.g. "142"). */
    const val PATH_BPM = "/merachride/hr/bpm"

    /** Watch → phone: the watch stopped sharing (Stop tapped, timed out, or the workout ended). */
    const val PATH_STOPPED = "/merachride/hr/stopped"

    /** Phone → watch: keep going. The watch stops on its own if these stop arriving ([WATCH_TIMEOUT_MS]). */
    const val PATH_PING = "/merachride/hr/ping"

    /** Phone → watch: stop sharing now. */
    const val PATH_STOP = "/merachride/hr/stop"

    /** Declared by the watch app (`wear/src/main/res/values/wear.xml`), so the phone can find it. */
    const val WATCH_CAPABILITY = "merachride_hr_watch"

    /** Declared by the phone app (`app/src/main/res/values/wear.xml`), so the watch can find it. */
    const val PHONE_CAPABILITY = "merachride_phone"

    /** Opens the watch app (its activity has an intent filter for this URI). */
    const val START_URI = "merachride://heartrate/start"

    // ---- Watch app updates, sent from the phone (update/WatchUpdater ↔ wear/UpdateListenerService) ----

    /** Phone → watch: "which version are you?" No payload. */
    const val PATH_VERSION_REQUEST = "/merachride/version/request"

    /** Watch → phone: the watch app's versionCode, as ASCII digits. */
    const val PATH_VERSION = "/merachride/version/reply"

    /** Phone → watch: a Data Layer channel carrying MerachRide-watch.apk. */
    const val PATH_APK = "/merachride/apk"

    /** Watch → phone: how the update is going ([ApkStatus]). Not under [PATH_APK], so the watch's
     * listener for that path doesn't get its own messages. */
    const val PATH_APK_STATUS = "/merachride/apkstatus"

    fun encodeVersion(versionCode: Long): ByteArray = versionCode.toString().toByteArray(Charsets.US_ASCII)

    fun decodeVersion(payload: ByteArray?): Long? {
        if (payload == null || payload.isEmpty() || payload.size > 19) return null
        return String(payload, Charsets.US_ASCII).toLongOrNull()?.takeIf { it > 0 }
    }

    /** What the watch says about an update it was sent. */
    data class ApkStatus(val kind: Kind, val detail: String? = null) {
        enum class Kind {
            /** The APK arrived and checks out; a notification on the watch asks to install it. */
            READY,
            /** Installing; Android may ask to confirm on the watch. */
            INSTALLING,
            /** "Install unknown apps" isn't allowed for MerachRide on the watch yet. */
            NEEDS_PERMISSION,
            /** Not installed: [detail] says why (wrong app, not newer, transfer broken…). */
            REJECTED,
            /** Install failed: [detail] has Android's message. */
            FAILED,
        }

        fun encode(): ByteArray = (kind.name + (detail?.let { ":$it" } ?: "")).toByteArray(Charsets.UTF_8)

        companion object {
            fun decode(payload: ByteArray?): ApkStatus? {
                if (payload == null || payload.isEmpty()) return null
                val text = String(payload, Charsets.UTF_8)
                val name = text.substringBefore(':')
                val kind = Kind.entries.firstOrNull { it.name == name } ?: return null
                val detail = text.substringAfter(':', "").ifEmpty { null }
                return ApkStatus(kind, detail)
            }
        }
    }

    /**
     * Why the watch should refuse an APK it was sent, or null if it's fine: it must be this app, newer
     * than what's installed, and signed with the same key (Android would refuse a different key anyway,
     * but this says so plainly).
     */
    fun apkProblem(
        apkPackage: String?,
        ourPackage: String,
        apkVersion: Long?,
        installedVersion: Long,
        sameSigner: Boolean,
    ): String? = when {
        apkPackage == null || apkVersion == null -> "the file isn't a readable app"
        apkPackage != ourPackage -> "it's a different app ($apkPackage)"
        apkVersion <= installedVersion -> "version $apkVersion isn't newer than the installed $installedVersion"
        !sameSigner -> "it's signed with a different key"
        else -> null
    }

    const val PING_INTERVAL_MS = 30_000L
    const val WATCH_TIMEOUT_MS = 3 * 60_000L

    fun encodeBpm(bpm: Int): ByteArray = bpm.toString().toByteArray(Charsets.US_ASCII)

    /** The bpm in a [PATH_BPM] payload, or null if it's damaged or out of range. */
    fun decodeBpm(payload: ByteArray?): Int? {
        if (payload == null || payload.isEmpty() || payload.size > 3) return null
        val bpm = String(payload, Charsets.US_ASCII).toIntOrNull() ?: return null
        return bpm.takeIf { it in 20..250 }
    }
}
