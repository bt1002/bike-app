package app.merachride.wear

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.util.Log
import com.google.android.gms.wearable.Wearable
import java.io.File

/**
 * Shared bits of the watch app's self-update (sent from the phone, see the phone's update/WatchUpdater):
 * where the APK is kept, who to report to, and the checks. UNVERIFIED: not yet built or run.
 */
object WatchUpdates {
    private const val TAG = "MerachRideWatch"
    private const val PREFS = "watch_update"
    private const val KEY_PHONE = "phone_node"

    /** Where the phone's transfer is written. */
    fun incoming(context: Context) = File(File(context.filesDir, "update").apply { mkdirs() }, "incoming.apk")

    /** A checked APK waiting for the user to tap Install. */
    fun ready(context: Context) = File(File(context.filesDir, "update").apply { mkdirs() }, "ready.apk")

    fun installedVersion(context: Context): Long =
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode

    fun rememberPhone(context: Context, nodeId: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_PHONE, nodeId).apply()
    }

    /** Tells the phone how the update is going (shown in its update card). */
    fun report(context: Context, kind: WatchProtocol.ApkStatus.Kind, detail: String? = null) {
        val node = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PHONE, null) ?: return
        Wearable.getMessageClient(context)
            .sendMessage(node, WatchProtocol.PATH_APK_STATUS, WatchProtocol.ApkStatus(kind, detail).encode())
            .addOnFailureListener { Log.w(TAG, "Couldn't report update status", it) }
    }

    /** Why [apk] shouldn't be installed, or null if it's a newer MerachRide signed with this app's key. */
    fun problemWith(context: Context, apk: File): String? {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val archive: PackageInfo? = pm.getPackageArchiveInfo(apk.path, flags)
        val mine = pm.getPackageInfo(context.packageName, flags)
        return WatchProtocol.apkProblem(
            apkPackage = archive?.packageName,
            ourPackage = context.packageName,
            apkVersion = archive?.longVersionCode,
            installedVersion = mine.longVersionCode,
            sameSigner = archive != null && signers(archive) == signers(mine),
        )
    }

    private fun signers(info: PackageInfo): Set<String> =
        info.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet().orEmpty()

    /** After an update the old APK is no longer needed. */
    fun cleanUp(context: Context) {
        val ready = ready(context)
        if (ready.exists() && problemWith(context, ready) != null) ready.delete()
        incoming(context).delete()
    }
}
