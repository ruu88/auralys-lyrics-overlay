package com.starling.auralyslyrics

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TrackInfo(
    val packageName: String = "",
    val appLabel: String = "",
    val title: String = "",
    val artist: String = "",
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val isPlaying: Boolean = false,
    val updatedAtElapsedMs: Long = 0L,
) {
    val trackKey: String
        get() = "${artist.trim().lowercase()}|${title.trim().lowercase()}"

    val hasTrack: Boolean
        get() = title.isNotBlank()

    fun currentPositionMs(offsetMs: Int = 0): Long {
        if (!hasTrack) return 0L
        val elapsed = if (isPlaying && updatedAtElapsedMs > 0L) {
            ((SystemClock.elapsedRealtime() - updatedAtElapsedMs) * playbackSpeed.coerceIn(0.5f, 2.0f)).toLong()
        } else {
            0L
        }
        return (positionMs + elapsed + offsetMs).coerceAtLeast(0L)
    }
}

data class LyricLine(
    val timeMs: Long,
    val text: String,
)

data class LyricsState(
    val trackKey: String = "",
    val lines: List<LyricLine> = emptyList(),
    val synced: Boolean = false,
    val status: String = "Menunggu lagu dari Auralys / Spotify...",
)

object TrackBus {
    private val _track = MutableStateFlow(TrackInfo())
    val track: StateFlow<TrackInfo> = _track.asStateFlow()

    private val _lyrics = MutableStateFlow(LyricsState())
    val lyrics: StateFlow<LyricsState> = _lyrics.asStateFlow()

    private val _serviceRunning = MutableStateFlow(false)
    val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()

    fun updateTrack(info: TrackInfo) {
        _track.value = info
    }

    fun updateLyrics(state: LyricsState) {
        _lyrics.value = state
    }

    fun setServiceRunning(running: Boolean) {
        _serviceRunning.value = running
    }
}
