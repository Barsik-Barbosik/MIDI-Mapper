package barsikbarbosik.midisquirrel

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps the process (and therefore the singleton [MidiViewModel] engine and its
 * MIDI connection) alive without any Activity. The engine itself handles autoconnect on device plug/unplug.
 */
class MidiService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    companion object {
        private const val CHANNEL_ID = "midi_bridge"
        private const val NOTIFICATION_ID = 1

        fun start(context: Context) {
            val intent = Intent(context, MidiService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MidiService::class.java))
        }
    }

    override fun onCreate() {
        super.onCreate()
        val notification = buildNotification("Starting\u2026")
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Creating the engine registers the device callback and schedules the autoconnect.
        val engine = MidiViewModel.get(this)
        if (!engine.autoConnect.value) {
            // started by something stale (e.g. the flag was switched off meanwhile)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!observing) {
            observing = true
            // the notification mirrors the bridge status ("Connected: A → B", "Waiting for B…")
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            scope.launch {
                engine.bridgeStatus.collect { st ->
                    nm.notify(NOTIFICATION_ID, buildNotification(st.headline, st.detail))
                }
            }
        }
        return START_STICKY
    }

    private var observing = false

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(text: String, detail: String? = null): Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "MIDI bridge", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }
        return builder
            .setSmallIcon(R.drawable.ic_notification) // the manifest declares no app icon: applicationInfo.icon is 0
            .setContentTitle("MIDI Squirrel")
            .setContentText(text)
            .apply { if (detail != null) setStyle(Notification.BigTextStyle().bigText("$text\n$detail")) }
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }
}

/** Starts [MidiService] after boot when autoconnect is enabled. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val boot = intent.action == Intent.ACTION_BOOT_COMPLETED
        if (!boot && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val prefs = context.getSharedPreferences("midimapper_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("auto_connect", false)) {
            MidiService.start(context)
            // Optional: bring the UI up too (TV box with a screen). Android 10+ blocks activity starts from the
            // background unless the app may draw over other apps.
            if (boot && prefs.getBoolean("open_at_boot", false) && canOpenFromBackground(context)) {
                context.startActivity(
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}

/** True if the app may start its screen from the background ("Display over other apps" granted). */
fun canOpenFromBackground(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.M || android.provider.Settings.canDrawOverlays(context)
