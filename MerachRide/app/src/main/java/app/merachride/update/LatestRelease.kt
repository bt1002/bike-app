package app.merachride.update

import app.merachride.data.MiniJson
import app.merachride.data.asObject

/**
 * The "latest" GitHub release that the Build APK workflow publishes on every push to main
 * (`.github/workflows/build-apk.yml`). Pure Kotlin, unit-tested.
 */
data class LatestRelease(
    /** The build's versionCode (the workflow's run number), from "versionCode: N" in the notes. */
    val versionCode: Int,
    /** Download link of the phone app's APK. */
    val apkUrl: String,
    /** APK size in bytes, for download progress; 0 if unknown. */
    val apkSize: Long,
    /** Short commit id it was built from, if the notes say. */
    val commit: String?,
    /** Download link of the watch app's APK (same versionCode), or null if the release has none. */
    val watchApkUrl: String? = null,
    val watchApkSize: Long = 0L,
) {
    fun isNewerThan(installedVersionCode: Long): Boolean = versionCode > installedVersionCode

    companion object {
        const val REPO = "bt1002/bike-app"
        const val API_URL = "https://api.github.com/repos/$REPO/releases/tags/latest"
        const val PAGE_URL = "https://github.com/$REPO/releases/tag/latest"
        const val APK_NAME = "MerachRide.apk"
        const val WATCH_APK_NAME = "MerachRide-watch.apk"

        /** Reads GitHub's release JSON. Throws [IllegalArgumentException] with a readable message if it's not usable. */
        fun parse(json: String): LatestRelease {
            val release = MiniJson.parse(json).asObject()
            val body = release["body"] as? String ?: ""
            val version = Regex("""versionCode:\s*(\d+)""").find(body)?.groupValues?.get(1)?.toIntOrNull()
                ?: throw IllegalArgumentException("The latest release has no version number")
            val commit = Regex("""built from ([0-9a-f]{7,40})""").find(body)?.groupValues?.get(1)
            @Suppress("UNCHECKED_CAST")
            val assets = (release["assets"] as? List<Any?>).orEmpty().mapNotNull { it as? Map<String, Any?> }
            val apk = assets.firstOrNull { it["name"] == APK_NAME }
                ?: throw IllegalArgumentException("The latest release has no $APK_NAME")
            val url = apk["browser_download_url"] as? String
                ?: throw IllegalArgumentException("$APK_NAME has no download link")
            val size = (apk["size"] as? Number)?.toLong() ?: 0L
            val watch = assets.firstOrNull { it["name"] == WATCH_APK_NAME }
            return LatestRelease(
                versionCode = version,
                apkUrl = url,
                apkSize = size,
                commit = commit,
                watchApkUrl = watch?.get("browser_download_url") as? String,
                watchApkSize = (watch?.get("size") as? Number)?.toLong() ?: 0L,
            )
        }
    }
}
