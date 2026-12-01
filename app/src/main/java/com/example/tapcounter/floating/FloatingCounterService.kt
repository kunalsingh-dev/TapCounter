package com.example.tapcounter.floating

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.tapcounter.MainActivity
import com.example.tapcounter.R
import com.example.tapcounter.TapCounterApp
import com.example.tapcounter.counter.CountResult
import com.example.tapcounter.counter.CounterStore
import com.example.tapcounter.data.MalaMath
import com.example.tapcounter.headset.Feedback
import com.example.tapcounter.headset.HeadsetSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Shows a small pad over every other app (video, notes, browser). Touch it with the free hand:
 * one touch = +1 on the open counter. Same counter, history and mala as the main screen.
 */
class FloatingCounterService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var prefs: FloatingPrefs
    private lateinit var store: CounterStore
    private lateinit var feedback: Feedback

    private var overlay: FloatingCounterView? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var overlayIsStrip = false
    private var ready = false
    private var stopping = false
    private var lastTapAt = 0L

    @Volatile
    private var headsetSettings = HeadsetSettings()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Kept in a field: SharedPreferences holds listeners weakly.
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key !in FloatingPrefs.POSITION_KEYS) buildOverlay()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        try {
            // Foreground type "specialUse" comes from the manifest.
            startForeground(NOTIFICATION_ID, buildNotification())
        } catch (e: Exception) {
            stopping = true
            stopSelf()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            stopping = true
            stopSelf()
            return
        }

        val app = TapCounterApp.from(this)
        store = app.counterStore
        prefs = FloatingPrefs(this)
        feedback = Feedback(this)
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        buildOverlay()
        if (overlay == null) { // could not add the window
            stopping = true
            stopSelf()
            return
        }
        ready = true
        _running.value = true
        prefs.prefs.registerOnSharedPreferenceChangeListener(prefListener)

        scope.launch { app.headsetSettings.settings.collect { headsetSettings = it } }
        scope.launch { store.state.collect { showCount(it.count) } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (stopping) return START_NOT_STICKY
        if (intent?.action == ACTION_STOP) {
            stopping = true
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (ready) buildOverlay() // rotation: sizes and limits change
    }

    override fun onDestroy() {
        if (ready) {
            prefs.prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
            removeOverlay()
            runCatching { store.flush() }
        }
        _running.value = false
        scope.cancel()
        super.onDestroy()
    }

    // ---- overlay -------------------------------------------------------------------

    private fun buildOverlay() {
        removeOverlay()
        val dm = resources.displayMetrics
        val density = dm.density
        val strip = prefs.mode == FloatingPrefs.MODE_STRIP
        val sizePx = (prefs.sizeDp * density).toInt()
        val widthPx = if (strip) (sizePx * 0.6f).toInt().coerceAtLeast((36 * density).toInt()) else sizePx
        val heightPx = if (strip) (dm.heightPixels * 0.5f).toInt() else sizePx

        val lp = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or // pad + app below get their own fingers
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        lp.gravity = Gravity.TOP or Gravity.START
        val savedX = prefs.x(strip)
        val savedY = prefs.y(strip)
        // Default: right side, a little away from the edge so Android's back swipe still works.
        val defaultX = dm.widthPixels - widthPx - ((if (strip) 24 else 16) * density).toInt()
        val defaultY = (dm.heightPixels - heightPx) / 2
        lp.x = (if (savedX == FloatingPrefs.UNSET) defaultX else savedX).coerceIn(0, maxOf(0, dm.widthPixels - widthPx))
        lp.y = (if (savedY == FloatingPrefs.UNSET) defaultY else savedY).coerceIn(0, maxOf(0, dm.heightPixels - heightPx))

        val v = FloatingCounterView(this)
        v.strip = strip
        v.showNumber = prefs.showNumber
        v.positionLocked = prefs.positionLocked
        v.alpha = prefs.opacityPct.coerceIn(20, 100) / 100f
        v.onTap = { handleTap() }
        v.onDrag = { dx, dy -> moveBy(dx, dy) }
        v.onDragEnd = { savePosition() }

        try {
            wm.addView(v, lp)
        } catch (e: Exception) {
            return
        }
        overlay = v
        overlayParams = lp
        overlayIsStrip = strip
        showCount(store.state.value.count)
    }

    private fun removeOverlay() {
        val v = overlay ?: return
        runCatching { wm.removeView(v) }
        overlay = null
        overlayParams = null
    }

    private fun moveBy(dx: Int, dy: Int) {
        val v = overlay ?: return
        val lp = overlayParams ?: return
        val dm = resources.displayMetrics
        lp.x = (lp.x + dx).coerceIn(0, maxOf(0, dm.widthPixels - lp.width))
        lp.y = (lp.y + dy).coerceIn(0, maxOf(0, dm.heightPixels - lp.height))
        runCatching { wm.updateViewLayout(v, lp) }
    }

    private fun savePosition() {
        val lp = overlayParams ?: return
        prefs.savePosition(overlayIsStrip, lp.x, lp.y)
    }

    private fun showCount(count: Int) {
        val size = store.malaSize
        overlay?.show(MalaMath.displayCount(count, size), MalaMath.progress(count, size))
    }

    // ---- counting ------------------------------------------------------------------

    private fun handleTap() {
        val now = SystemClock.uptimeMillis()
        val minGap = store.display.value.tapMinGapMs
        if (minGap > 0 && now - lastTapAt < minGap) return
        lastTapAt = now

        val hs = headsetSettings
        when (store.increment()) {
            CountResult.COUNTED -> feedback.count(hs.vibrationEnabled, hs.confirmationTick)
            CountResult.MALA -> feedback.mala(hs.malaVibration, hs.confirmationTick)
            CountResult.GOAL -> feedback.goal(hs.malaVibration, hs.confirmationTick)
        }
    }

    // ---- notification --------------------------------------------------------------

    private fun createChannel() {
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName("Floating pad")
                .build(),
        )
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 3, Intent(this, FloatingCounterService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_headset)
            .setContentTitle("Calculator")
            .setContentText("Running")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, "Stop", stop)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "floating_pad"
        private const val NOTIFICATION_ID = 4712
        private const val ACTION_STOP = "com.example.tapcounter.action.STOP_FLOATING"

        private val _running = MutableStateFlow(false)
        /** True while the pad is on screen. */
        val running: StateFlow<Boolean> = _running.asStateFlow()

        /** Needs "Display over other apps" to be allowed first. */
        fun canDraw(context: Context): Boolean = Settings.canDrawOverlays(context)

        /** Call from a visible screen (Android 12+ forbids starting foreground services from the background). */
        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, FloatingCounterService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingCounterService::class.java))
        }
    }
}
