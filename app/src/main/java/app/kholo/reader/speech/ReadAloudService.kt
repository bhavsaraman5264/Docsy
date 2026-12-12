package app.kholo.reader.speech

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.kholo.reader.KholoApp
import app.kholo.reader.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private const val CHANNEL = "read_aloud"
private const val NOTIFICATION_ID = 7
private const val ACTION_TOGGLE = "app.kholo.reader.read_aloud.TOGGLE"
private const val ACTION_STOP = "app.kholo.reader.read_aloud.STOP"

/**
 * Sirf tab chalti hai jab user ne "phone lock hone par bhi sunao" chuna ho. Khud kuch nahi padhti: [ReadAloud] ko
 * zinda rakhti hai (warna Android peeche gayi app band kar deta hai) aur notification me Pause/Stop deti hai.
 * Padhna band hote hi khud band ho jati hai.
 */
class ReadAloudService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching: Job? = null
    private val player: ReadAloud get() = (application as KholoApp).container.readAloud

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> player.toggle()
            ACTION_STOP -> player.stop()
        }
        // startForegroundService ke baad yeh hamesha bulana hai, turant band hona ho tab bhi.
        // Warna Android app gira deta hai.
        val active = player.state.value as? ReadAloudState.Active
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification(active),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
        if (active == null) {
            close()
        } else if (watching == null) {
            watching = scope.launch {
                player.state.collect { state ->
                    if (state is ReadAloudState.Active) show(state) else close()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun show(state: ReadAloudState.Active) {
        getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification(state))
    }

    private fun close() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notification(state: ReadAloudState.Active?) = NotificationCompat.Builder(this, channel())
        .setSmallIcon(R.drawable.ic_volume_up)
        .setContentTitle(getString(R.string.read_aloud_notification))
        .setContentText(state?.let { getString(R.string.page_indicator, it.page + 1, it.pageCount) })
        .setOngoing(state?.playing == true)
        .setSilent(true)
        .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .addAction(
            if (state?.playing == true) R.drawable.ic_pause else R.drawable.ic_play,
            getString(if (state?.playing == true) R.string.read_aloud_pause else R.string.read_aloud_play),
            action(ACTION_TOGGLE),
        )
        .addAction(R.drawable.ic_close, getString(R.string.read_aloud_stop), action(ACTION_STOP))
        .build()

    private fun action(name: String): PendingIntent = PendingIntent.getService(
        this,
        name.hashCode(),
        Intent(this, ReadAloudService::class.java).setAction(name),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Chupchap channel: awaaz ya vibration nahi, sirf controls. */
    private fun channel(): String {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager?.getNotificationChannel(CHANNEL) == null) {
            manager?.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.read_aloud), NotificationManager.IMPORTANCE_LOW),
            )
        }
        return CHANNEL
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** Padhna shuru karte waqt bulao, jab app saamne ho: Android peeche se foreground service nahi chalne deta. */
        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, ReadAloudService::class.java))
        }
    }
}
