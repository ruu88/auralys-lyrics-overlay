package com.starling.auralyslyrics

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var tvSourceBadge: TextView
    private lateinit var tvNowPlaying: TextView
    private lateinit var tvLyricStatus: TextView
    private lateinit var tvNotifPerm: TextView
    private lateinit var tvOverlayPerm: TextView
    private lateinit var btnToggleOverlay: Button
    private lateinit var tvPosLabel: TextView
    private lateinit var tvSizeLabel: TextView
    private lateinit var tvOffsetLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvSourceBadge = findViewById(R.id.tvSourceBadge)
        tvNowPlaying = findViewById(R.id.tvNowPlaying)
        tvLyricStatus = findViewById(R.id.tvLyricStatus)
        tvNotifPerm = findViewById(R.id.tvNotifPerm)
        tvOverlayPerm = findViewById(R.id.tvOverlayPerm)
        btnToggleOverlay = findViewById(R.id.btnToggleOverlay)
        tvPosLabel = findViewById(R.id.tvPosLabel)
        tvSizeLabel = findViewById(R.id.tvSizeLabel)
        tvOffsetLabel = findViewById(R.id.tvOffsetLabel)

        requestPostNotificationsIfNeeded()
        bindControls()
        observeState()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionUi()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
    }

    private fun requestPostNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    1001,
                )
            }
        }
    }

    private fun bindControls() {
        findViewById<Button>(R.id.btnNotifPerm).setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        findViewById<Button>(R.id.btnOverlayPerm).setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName"),
            )
            startActivity(intent)
        }

        btnToggleOverlay.setOnClickListener {
            if (TrackBus.serviceRunning.value) {
                startService(Intent(this, LyricsOverlayService::class.java).apply {
                    action = LyricsOverlayService.ACTION_STOP
                })
            } else {
                // Bridge 127.0.0.1:47321 works for LyricsFlow inside Minecraft even without overlay/notif permissions!
                if (!hasNotificationAccess()) {
                    Toast.makeText(
                        this,
                        "Bridge In-Game Minecraft aktif! (Untuk auto-sync Auralys, buka Akses Notifikasi)",
                        Toast.LENGTH_LONG,
                    ).show()
                }
                val startIntent = Intent(this, LyricsOverlayService::class.java).apply {
                    action = LyricsOverlayService.ACTION_START
                }
                ContextCompat.startForegroundService(this, startIntent)
            }
        }

        val seekPosY = findViewById<SeekBar>(R.id.seekPosY)
        val savedY = OverlayPrefs.getPosYPercent(this)
        seekPosY.progress = savedY
        updatePosLabel(savedY)
        seekPosY.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val p = progress.coerceIn(4, 92)
                OverlayPrefs.setPosYPercent(this@MainActivity, p)
                updatePosLabel(p)
                notifyStyleChanged()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        val seekFontSize = findViewById<SeekBar>(R.id.seekFontSize)
        val savedSize = OverlayPrefs.getFontSizeSp(this).toInt()
        seekFontSize.progress = (savedSize - 11).coerceIn(0, 13)
        tvSizeLabel.text = "Ukuran Teks: ${savedSize}sp"
        seekFontSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                val sp = (11 + progress).toFloat()
                OverlayPrefs.setFontSizeSp(this@MainActivity, sp)
                tvSizeLabel.text = "Ukuran Teks: ${sp.toInt()}sp"
                notifyStyleChanged()
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        updateOffsetLabel()
        findViewById<Button>(R.id.btnOffsetMinus).setOnClickListener {
            OverlayPrefs.setOffsetMs(this, OverlayPrefs.getOffsetMs(this) - 250)
            updateOffsetLabel()
        }
        findViewById<Button>(R.id.btnOffsetReset).setOnClickListener {
            OverlayPrefs.setOffsetMs(this, 0)
            updateOffsetLabel()
        }
        findViewById<Button>(R.id.btnOffsetPlus).setOnClickListener {
            OverlayPrefs.setOffsetMs(this, OverlayPrefs.getOffsetMs(this) + 250)
            updateOffsetLabel()
        }

        findViewById<Button>(R.id.btnColorWhite).setOnClickListener { setLyricColor(Color.WHITE) }
        findViewById<Button>(R.id.btnColorCyan).setOnClickListener { setLyricColor(Color.parseColor("#38BDF8")) }
        findViewById<Button>(R.id.btnColorGreen).setOnClickListener { setLyricColor(Color.parseColor("#1DB954")) }
        findViewById<Button>(R.id.btnColorYellow).setOnClickListener { setLyricColor(Color.parseColor("#FACC15")) }

        val switchNext = findViewById<Switch>(R.id.switchNextLine)
        switchNext.isChecked = OverlayPrefs.getShowNextLine(this)
        switchNext.setOnCheckedChangeListener { _, isChecked ->
            OverlayPrefs.setShowNextLine(this, isChecked)
        }

        val switchBg = findViewById<Switch>(R.id.switchBgPill)
        switchBg.isChecked = OverlayPrefs.getShowBgPill(this)
        switchBg.setOnCheckedChangeListener { _, isChecked ->
            OverlayPrefs.setShowBgPill(this, isChecked)
            notifyStyleChanged()
        }

        val switchFloating = findViewById<Switch>(R.id.switchFloatingOverlay)
        switchFloating.isChecked = OverlayPrefs.getShowFloatingOverlay(this)
        switchFloating.setOnCheckedChangeListener { _, isChecked ->
            OverlayPrefs.setShowFloatingOverlay(this, isChecked)
            notifyStyleChanged()
        }
    }

    private fun observeState() {
        uiScope.launch {
            TrackBus.track.collect { info ->
                if (!info.hasTrack) {
                    tvSourceBadge.text = "MENUNGGU MUSIK..."
                    tvNowPlaying.text = "Putar lagu di Auralys, Spotify, atau YT Music"
                } else {
                    val state = if (info.isPlaying) "PLAYING" else "PAUSED"
                    tvSourceBadge.text = "${info.appLabel.uppercase()} • $state"
                    tvNowPlaying.text = if (info.artist.isNotBlank()) {
                        "${info.artist} — ${info.title}"
                    } else {
                        info.title
                    }
                }
            }
        }

        uiScope.launch {
            TrackBus.lyrics.collect { lyrics ->
                tvLyricStatus.text = lyrics.status
            }
        }

        uiScope.launch {
            TrackBus.serviceRunning.collect { running ->
                btnToggleOverlay.text = if (running) {
                    "Hentikan Floating Lyrics"
                } else {
                    "Mulai Floating Lyrics"
                }
            }
        }
    }

    private fun refreshPermissionUi() {
        val notifOk = hasNotificationAccess()
        tvNotifPerm.text = if (notifOk) {
            "Akses Notifikasi (Baca Auralys): Aktif ✓"
        } else {
            "Akses Notifikasi (Baca Auralys): Belum"
        }
        tvNotifPerm.setTextColor(
            ContextCompat.getColor(this, if (notifOk) R.color.status_ok else R.color.status_warn)
        )

        val overlayOk = Settings.canDrawOverlays(this)
        tvOverlayPerm.text = if (overlayOk) {
            "Tampil di Atas App (Starling): Aktif ✓"
        } else {
            "Tampil di Atas App (Starling): Belum"
        }
        tvOverlayPerm.setTextColor(
            ContextCompat.getColor(this, if (overlayOk) R.color.status_ok else R.color.status_warn)
        )
    }

    private fun hasNotificationAccess(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val expected = ComponentName(this, MediaNotificationListener::class.java).flattenToString()
        return flat.split(':').any { it.equals(expected, ignoreCase = true) || it.contains(packageName) }
    }

    private fun setLyricColor(color: Int) {
        OverlayPrefs.setTextColor(this, color)
        notifyStyleChanged()
        Toast.makeText(this, "Warna lirik diperbarui", Toast.LENGTH_SHORT).show()
    }

    private fun updatePosLabel(pct: Int) {
        val hint = when {
            pct <= 20 -> "Atas layar"
            pct in 70..86 -> "Di atas hotbar"
            pct > 86 -> "Paling bawah"
            else -> "Tengah layar"
        }
        tvPosLabel.text = "Posisi Vertikal: $pct% ($hint)"
    }

    private fun updateOffsetLabel() {
        val ms = OverlayPrefs.getOffsetMs(this)
        val sign = if (ms > 0) "+" else ""
        tvOffsetLabel.text = "Timing Offset: $sign${ms} ms"
    }

    private fun notifyStyleChanged() {
        if (TrackBus.serviceRunning.value) {
            startService(Intent(this, LyricsOverlayService::class.java).apply {
                action = LyricsOverlayService.ACTION_REFRESH_STYLE
            })
        }
    }
}
