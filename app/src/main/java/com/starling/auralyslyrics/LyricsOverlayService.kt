package com.starling.auralyslyrics

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Draws a transparent, 100% click-through floating lyrics overlay on top of
 * Starling Launcher or any fullscreen game.
 */
class LyricsOverlayService : Service() {

    companion object {
        const val ACTION_START = "com.starling.auralyslyrics.START"
        const val ACTION_STOP = "com.starling.auralyslyrics.STOP"
        const val ACTION_REFRESH_STYLE = "com.starling.auralyslyrics.REFRESH_STYLE"
        private const val CHANNEL_ID = "auralys_lyrics_overlay"
        private const val NOTIF_ID = 4102
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var container: LinearLayout? = null
    private var tvMain: TextView? = null
    private var tvNext: TextView? = null

    private var lastFetchedTrackKey: String = ""
    private var fetchJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REFRESH_STYLE -> {
                if (OverlayPrefs.getShowFloatingOverlay(this) && Settings.canDrawOverlays(this)) {
                    attachOverlayIfNeeded()
                    applyOverlayStyle()
                } else {
                    detachOverlayIfPresent()
                }
                return START_STICKY
            }
        }

        startForegroundNotification()
        LocalBridgeServer.start()
        if (OverlayPrefs.getShowFloatingOverlay(this) && Settings.canDrawOverlays(this)) {
            attachOverlayIfNeeded()
            applyOverlayStyle()
        } else {
            detachOverlayIfPresent()
        }
        TrackBus.setServiceRunning(true)
        startLoops()
        return START_STICKY
    }

    private fun detachOverlayIfPresent() {
        overlayView?.let { v ->
            runCatching { windowManager?.removeView(v) }
        }
        overlayView = null
        layoutParams = null
    }

    override fun onDestroy() {
        super.onDestroy()
        LocalBridgeServer.stop()
        TrackBus.setServiceRunning(false)
        scope.cancel()
        overlayView?.let { v ->
            runCatching { windowManager?.removeView(v) }
        }
        overlayView = null
    }

    private fun startForegroundNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Auralys Floating Lyrics",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, LyricsOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Auralys Lyrics Overlay aktif")
            .setContentText("Lirik sinkron tampil di atas Starling Launcher")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Matikan", stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun attachOverlayIfNeeded() {
        if (overlayView != null) return
        val inflater = LayoutInflater.from(this)
        val view = inflater.inflate(R.layout.overlay_lyrics, null)
        container = view.findViewById(R.id.overlayContainer)
        tvMain = view.findViewById(R.id.tvLyricMain)
        tvNext = view.findViewById(R.id.tvLyricNext)

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        // FLAG_NOT_TOUCHABLE + FLAG_NOT_FOCUSABLE = 100% click-through (tembus sentuhan)!
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = computeYOffsetPx()
        }

        overlayView = view
        layoutParams = lp
        windowManager?.addView(view, lp)
    }

    private fun computeYOffsetPx(): Int {
        val dm = resources.displayMetrics
        val pct = OverlayPrefs.getPosYPercent(this)
        return ((dm.heightPixels * pct) / 100f).toInt()
    }

    private fun applyOverlayStyle() {
        val fontSize = OverlayPrefs.getFontSizeSp(this)
        val mainColor = OverlayPrefs.getTextColor(this)
        val nextColor = Color.argb(
            180,
            Color.red(mainColor),
            Color.green(mainColor),
            Color.blue(mainColor),
        )
        val showBg = OverlayPrefs.getShowBgPill(this)

        tvMain?.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize)
        tvMain?.setTextColor(mainColor)
        tvNext?.setTextSize(TypedValue.COMPLEX_UNIT_SP, (fontSize - 3f).coerceAtLeast(10f))
        tvNext?.setTextColor(nextColor)
        container?.setBackgroundResource(if (showBg) R.drawable.bg_overlay_pill else 0)

        layoutParams?.let { lp ->
            lp.y = computeYOffsetPx()
            overlayView?.let { v ->
                runCatching { windowManager?.updateViewLayout(v, lp) }
            }
        }
    }

    private var loopsStarted = false

    private fun startLoops() {
        if (loopsStarted) return
        loopsStarted = true

        // Watch track changes -> fetch synced lyrics
        scope.launch {
            TrackBus.track.collect { info ->
                if (!info.hasTrack) {
                    lastFetchedTrackKey = ""
                    TrackBus.updateLyrics(LyricsState(status = "Menunggu lagu dari Auralys / Spotify..."))
                } else if (info.trackKey != lastFetchedTrackKey) {
                    lastFetchedTrackKey = info.trackKey
                    fetchJob?.cancel()
                    TrackBus.updateLyrics(
                        LyricsState(
                            trackKey = info.trackKey,
                            status = "Mencari lirik untuk ${info.title}...",
                        )
                    )
                    fetchJob = scope.launch {
                        val fetched = LyricsFetcher.fetch(info)
                        if (TrackBus.track.value.trackKey == info.trackKey) {
                            TrackBus.updateLyrics(fetched)
                        }
                    }
                }
            }
        }

        // 10 Hz lightweight lyric sync ticker
        scope.launch {
            while (isActive) {
                renderFrame()
                delay(100L)
            }
        }
    }

    private fun renderFrame() {
        val track = TrackBus.track.value
        val lyrics = TrackBus.lyrics.value
        val view = overlayView ?: return

        if (!track.hasTrack || !track.isPlaying) {
            view.visibility = View.GONE
            return
        }

        val offsetMs = OverlayPrefs.getOffsetMs(this)
        val posMs = track.currentPositionMs(offsetMs)
        val showNext = OverlayPrefs.getShowNextLine(this)

        if (lyrics.lines.isEmpty()) {
            // Show subtle track title while searching or if instrumental
            tvMain?.text = "♪ ${track.title}"
            tvNext?.visibility = View.GONE
            view.visibility = View.VISIBLE
            return
        }

        val (currentLine, nextLine) = LrcParser.findActive(lyrics.lines, posMs)
        if (currentLine.isBlank()) {
            view.visibility = View.GONE
            return
        }

        tvMain?.text = currentLine
        if (showNext && nextLine.isNotBlank()) {
            tvNext?.text = nextLine
            tvNext?.visibility = View.VISIBLE
        } else {
            tvNext?.visibility = View.GONE
        }
        view.visibility = View.VISIBLE
    }
}
