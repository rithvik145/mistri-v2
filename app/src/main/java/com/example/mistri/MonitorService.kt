package com.example.mistri

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

private const val WATCH_CHANNEL = "watch"
private const val ALERT_CHANNEL = "alerts"
private const val WATCH_ID = 1
private const val ALERT_ID = 2

/**
 * Keeps watching the machine while the app is closed. While the screen is open the activity listens all the time
 * and this service only keeps its notification. Otherwise it listens for 20 seconds every 2 minutes on battery, or all
 * the time while charging, and pauses when the phone is hot or the battery is low (see [watchFor]).
 */
class MonitorService : Service() {
    companion object {
        private const val ACTION_STOP = "com.example.mistri.STOP_WATCHING"
        private var instance: MonitorService? = null

        val running get() = instance != null

        fun start(context: Context) =
            ContextCompat.startForegroundService(context, Intent(context, MonitorService::class.java))

        fun stop(context: Context) {
            context.stopService(Intent(context, MonitorService::class.java))
        }

        /** Re-decide now, for example when the app's screen opens or closes. */
        fun poke() {
            instance?.tick()
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var wakeLock: PowerManager.WakeLock
    private var restUntil = 0L
    private var listenUntil = 0L

    override fun onCreate() {
        super.onCreate()
        instance = this
        Engine.init(this)
        wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mistri:watch")
            .apply { setReferenceCounted(false) }
        Engine.onEvent = ::onEvent
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Engine.setBackground(false)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Engine.backgroundOn) {
            stopSelf()
            return START_NOT_STICKY
        }
        makeChannels()
        val first = notification(Watch.ON_BATTERY)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(WATCH_ID, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(WATCH_ID, first)
        }
        tick()
        return START_STICKY
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacksAndMessages(null)
        cancelAlarm()
        if (wakeLock.isHeld) wakeLock.release()
        if (Engine.onEvent == ::onEvent) Engine.onEvent = null
        if (!Engine.uiVisible) Engine.stopListening()
        Engine.watch = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun phone(): PhoneState {
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val plugged = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val tenths = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val thermal = (getSystemService(POWER_SERVICE) as PowerManager).currentThermalStatus
        return PhoneState(
            batteryPercent = if (level >= 0 && scale > 0) level * 100 / scale else -1,
            charging = plugged,
            batteryCelsius = tenths / 10f,
            thermalSevere = thermal >= PowerManager.THERMAL_STATUS_SEVERE,
        )
    }

    /** Decides whether to listen now, and when to decide again. */
    fun tick() {
        handler.removeCallbacksAndMessages(null)
        cancelAlarm()
        val status = Engine.status
        val watch = watchFor(status, phone())
        Engine.watch = watch
        updateNotification(watch)
        if (Engine.uiVisible) {
            // The open screen listens by itself and keeps the phone awake.
            if (wakeLock.isHeld) wakeLock.release()
            restUntil = 0L
            listenUntil = 0L
            return
        }
        val now = SystemClock.elapsedRealtime()
        val busy = status == Status.LEARNING || status == Status.CHECKING || status == Status.ALERT
        when {
            !watch.listens && !busy -> rest(now + PAUSE_RECHECK_MS)
            watch == Watch.CHARGING || busy -> listen(now + 60_000L)
            now >= restUntil -> {
                if (listenUntil == 0L) listenUntil = now + LISTEN_MS
                if (now < listenUntil) listen(listenUntil) else {
                    listenUntil = 0L
                    rest(now + REST_MS)
                }
            }
            else -> rest(restUntil)
        }
    }

    private fun listen(until: Long) {
        val now = SystemClock.elapsedRealtime()
        wakeLock.acquire(until - now + 10_000L)
        Engine.startListening()
        handler.postDelayed(::tick, minOf(until - now, 10_000L).coerceAtLeast(1_000L))
    }

    private fun rest(until: Long) {
        restUntil = until
        Engine.stopListening()
        if (wakeLock.isHeld) wakeLock.release()
        // Inexact on purpose: Android may stretch this while the phone sleeps deeply, which saves battery.
        (getSystemService(ALARM_SERVICE) as AlarmManager)
            .setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, until, alarmIntent())
    }

    private fun alarmIntent() = PendingIntent.getBroadcast(
        this, 0, Intent(this, WatchAlarm::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun cancelAlarm() = (getSystemService(ALARM_SERVICE) as AlarmManager).cancel(alarmIntent())

    @SuppressLint("MissingPermission") // canNotify() checks it
    private fun onEvent(event: Event) {
        if (Engine.uiVisible) return
        if (event !in ALERT_EVENTS && event != Event.MOVED) return
        val lang = Engine.lang
        val machine = machineName(lang, Engine.machines.selected)
        val title = if (event == Event.MOVED) words(lang).status(Status.MOVED).first else words(lang).status(Status.ALERT).first
        val text = spoken(lang, event)
        val alert = NotificationCompat.Builder(this, ALERT_CHANNEL)
            .setSmallIcon(R.drawable.ic_watch)
            .setContentTitle("$title · $machine")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        if (canNotify()) runCatching { NotificationManagerCompat.from(this).notify(ALERT_ID, alert) }
        tick()
    }

    private fun openApp() = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun makeChannels() {
        val w = backgroundWords(Engine.lang)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(WATCH_CHANNEL, w.channelWatch, NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(NotificationChannel(ALERT_CHANNEL, w.channelAlerts, NotificationManager.IMPORTANCE_HIGH))
    }

    private fun notification(watch: Watch): Notification {
        val lang = Engine.lang
        val w = backgroundWords(lang)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, MonitorService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, WATCH_CHANNEL)
            .setSmallIcon(R.drawable.ic_watch)
            .setContentTitle(w.watching(machineName(lang, Engine.machines.selected)))
            .setContentText(w.state(watch))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .addAction(0, w.stop, stop)
            .build()
    }

    @SuppressLint("MissingPermission") // canNotify() checks it
    private fun updateNotification(watch: Watch) {
        if (canNotify()) runCatching { NotificationManagerCompat.from(this).notify(WATCH_ID, notification(watch)) }
    }

    /** Android 13+ asks the user before an app may post notifications; the watch keeps running without them. */
    private fun canNotify() = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}

/** Wakes the background watch for its next listening window. */
class WatchAlarm : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = MonitorService.poke()
}
