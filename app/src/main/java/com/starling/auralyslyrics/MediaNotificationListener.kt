package com.starling.auralyslyrics

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Listens directly to Android's MediaSessionManager + Media notifications.
 * Prioritizes Auralys when playing, and also supports Spotify, YouTube Music,
 * Apple Music, SoundCloud, Musicolet, Poweramp, etc.
 */
class MediaNotificationListener : NotificationListenerService() {

    private var sessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null
    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        pickBestController(list.orEmpty())
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            activeController?.let { emitFromController(it) }
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            activeController?.let { emitFromController(it) }
        }

        override fun onSessionDestroyed() {
            refreshActiveSessions()
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        sessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        val component = ComponentName(this, MediaNotificationListener::class.java)
        runCatching {
            sessionManager?.addOnActiveSessionsChangedListener(sessionsListener, component)
            refreshActiveSessions()
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        detachController()
        runCatching {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        refreshActiveSessions()
        // Fallback if a player posts media metadata only in notification extras
        if (sbn != null && activeController == null) {
            val pkg = sbn.packageName.orEmpty()
            if (isKnownMusicPackage(pkg)) {
                val extras = sbn.notification?.extras ?: return
                val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
                val artist = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
                if (title.isNotEmpty()) {
                    TrackBus.updateTrack(
                        TrackInfo(
                            packageName = pkg,
                            appLabel = friendlyAppName(pkg),
                            title = title,
                            artist = artist,
                            isPlaying = true,
                            updatedAtElapsedMs = SystemClock.elapsedRealtime(),
                        )
                    )
                }
            }
        }
    }

    private fun refreshActiveSessions() {
        val component = ComponentName(this, MediaNotificationListener::class.java)
        val controllers = runCatching {
            sessionManager?.getActiveSessions(component).orEmpty()
        }.getOrDefault(emptyList())
        pickBestController(controllers)
    }

    private fun pickBestController(controllers: List<MediaController>) {
        if (controllers.isEmpty()) {
            detachController()
            TrackBus.updateTrack(TrackInfo())
            return
        }

        val scored = controllers.sortedByDescending { scoreController(it) }
        val chosen = scored.first()

        if (activeController?.sessionToken != chosen.sessionToken) {
            detachController()
            activeController = chosen
            chosen.registerCallback(controllerCallback)
        }
        emitFromController(chosen)
    }

    private fun scoreController(c: MediaController): Int {
        var score = 0
        val pkg = c.packageName.lowercase()
        val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
        if (playing) score += 100
        if (pkg.contains("auralys") || pkg.contains("auralis")) score += 50
        if (isKnownMusicPackage(pkg)) score += 20
        val title = c.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
        if (!title.isNullOrBlank()) score += 10
        return score
    }

    private fun emitFromController(c: MediaController) {
        val meta = c.metadata
        val pb = c.playbackState
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty().trim()
        val artist = (
            meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ).orEmpty().trim()
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val pos = pb?.position ?: 0L
        val speed = (pb?.playbackSpeed ?: 1.0f).let { if (it <= 0f) 1.0f else it }
        val isPlaying = pb?.state == PlaybackState.STATE_PLAYING
        val updated = pb?.lastPositionUpdateTime?.takeIf { it > 0L } ?: SystemClock.elapsedRealtime()

        TrackBus.updateTrack(
            TrackInfo(
                packageName = c.packageName,
                appLabel = friendlyAppName(c.packageName),
                title = title,
                artist = artist,
                durationMs = duration,
                positionMs = pos.coerceAtLeast(0L),
                playbackSpeed = speed,
                isPlaying = isPlaying,
                updatedAtElapsedMs = updated,
            )
        )
    }

    private fun detachController() {
        runCatching {
            activeController?.unregisterCallback(controllerCallback)
        }
        activeController = null
    }

    private fun isKnownMusicPackage(pkg: String): Boolean {
        val p = pkg.lowercase()
        return p.contains("auralys") ||
            p.contains("auralis") ||
            p.contains("spotify") ||
            p.contains("youtube.music") ||
            p.contains("apple.android.music") ||
            p.contains("soundcloud") ||
            p.contains("deezer") ||
            p.contains("musicolet") ||
            p.contains("poweramp") ||
            p.contains("retro") ||
            p.contains("innertune") ||
            p.contains("simpmusic") ||
            p.contains("metrolist") ||
            p.contains("vimusic")
    }

    private fun friendlyAppName(pkg: String): String {
        val p = pkg.lowercase()
        return when {
            p.contains("auralys") || p.contains("auralis") -> "Auralys"
            p.contains("spotify") -> "Spotify"
            p.contains("youtube.music") -> "YouTube Music"
            p.contains("apple.android.music") -> "Apple Music"
            p.contains("soundcloud") -> "SoundCloud"
            p.contains("deezer") -> "Deezer"
            p.contains("metrolist") -> "Metrolist"
            p.contains("simpmusic") -> "SimpMusic"
            p.contains("innertune") -> "InnerTune"
            else -> runCatching {
                val ai = packageManager.getApplicationInfo(pkg, 0)
                packageManager.getApplicationLabel(ai).toString()
            }.getOrDefault(pkg.substringAfterLast('.'))
        }
    }
}
