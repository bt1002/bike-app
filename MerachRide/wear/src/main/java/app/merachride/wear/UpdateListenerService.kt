package app.merachride.wear

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.app.NotificationCompat
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService

/**
 * Wakes the watch app for update traffic from the phone (manifest filters): answers "which version are
 * you?", receives MerachRide-watch.apk over a channel, checks it, and posts a notification that opens
 * [UpdateActivity] to install it. Installing needs the watch screen (Android's confirmation), hence the
 * notification. UNVERIFIED: not yet built or run.
 */
class UpdateListenerService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != WatchProtocol.PATH_VERSION_REQUEST) return
        WatchUpdates.rememberPhone(this, event.sourceNodeId)
        Wearable.getMessageClient(this).sendMessage(
            event.sourceNodeId,
            WatchProtocol.PATH_VERSION,
            WatchProtocol.encodeVersion(WatchUpdates.installedVersion(this)),
        )
    }

    override fun onChannelOpened(channel: ChannelClient.Channel) {
        if (channel.path != WatchProtocol.PATH_APK) return
        WatchUpdates.rememberPhone(this, channel.nodeId)
        val file = WatchUpdates.incoming(this)
        file.delete()
        Log.i(TAG, "Receiving an update from the phone")
        Wearable.getChannelClient(this).receiveFile(channel, Uri.fromFile(file), false)
            .addOnFailureListener {
                Log.w(TAG, "receiveFile failed", it)
                WatchUpdates.report(this, WatchProtocol.ApkStatus.Kind.REJECTED, "the transfer didn't start")
            }
    }

    override fun onInputClosed(channel: ChannelClient.Channel, closeReason: Int, appSpecificErrorCode: Int) {
        if (channel.path != WatchProtocol.PATH_APK) return
        val file = WatchUpdates.incoming(this)
        if (closeReason != ChannelClient.ChannelCallback.CLOSE_REASON_NORMAL || !file.exists()) {
            WatchUpdates.report(this, WatchProtocol.ApkStatus.Kind.REJECTED, "the transfer was cut off (reason $closeReason)")
            file.delete()
            return
        }
        val problem = WatchUpdates.problemWith(this, file)
        if (problem != null) {
            Log.w(TAG, "Update rejected: $problem")
            WatchUpdates.report(this, WatchProtocol.ApkStatus.Kind.REJECTED, problem)
            file.delete()
            return
        }
        val ready = WatchUpdates.ready(this)
        ready.delete()
        if (!file.renameTo(ready)) {
            WatchUpdates.report(this, WatchProtocol.ApkStatus.Kind.REJECTED, "couldn't store the file")
            return
        }
        notifyReady()
        WatchUpdates.report(this, WatchProtocol.ApkStatus.Kind.READY)
    }

    private fun notifyReady() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, UpdateActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        nm.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_heart)
                .setContentTitle(getString(R.string.app_name))
                .setContentText("Update ready. Tap to install.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }

    companion object {
        private const val TAG = "MerachRideWatch"
        private const val CHANNEL = "updates"
        const val NOTIFICATION_ID = 2
    }
}
