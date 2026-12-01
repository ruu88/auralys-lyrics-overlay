package com.starling.auralyslyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

object LyricsFetcher {
    private val cache = ConcurrentHashMap<String, LyricsState>()
    private val NOISE_REGEX = Regex(
        """(\s*[\[(](official|lyric|lyrics|audio|video|mv|hd|4k|remastered|live|visualizer|sped up|slowed|feat\.?|ft\.?)[^)\]]*[\])])""",
        RegexOption.IGNORE_CASE,
    )

    fun cleanTitle(raw: String): String =
        raw.replace(NOISE_REGEX, "")
            .replace(Regex("""\s+-\s+(Official|Audio|Lyrics).*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()

    fun cleanArtist(raw: String): String =
        raw.split(",", "&", "feat.", "ft.", "x ", "×", ignoreCase = true)
            .firstOrNull()
            ?.trim()
            .orEmpty()

    suspend fun fetch(track: TrackInfo): LyricsState = withContext(Dispatchers.IO) {
        if (!track.hasTrack) {
            return@withContext LyricsState(status = "Tidak ada lagu yang diputar")
        }
        cache[track.trackKey]?.let { return@withContext it }

        val title = cleanTitle(track.title)
        val artist = cleanArtist(track.artist)
        val durationSec = if (track.durationMs > 0L) (track.durationMs / 1000L).toInt() else 0

        // 1. LRCLIB exact match (synced LRC)
        tryLrcLibGet(track, artist, title, durationSec)?.let {
            cache[track.trackKey] = it
            return@withContext it
        }

        // 2. LRCLIB search fallback
        tryLrcLibSearch(track, artist, title)?.let {
            cache[track.trackKey] = it
            return@withContext it
        }

        // 3. lyrics.ovh plain fallback
        tryLyricsOvh(track, artist, title)?.let {
            cache[track.trackKey] = it
            return@withContext it
        }

        val miss = LyricsState(
            trackKey = track.trackKey,
            lines = emptyList(),
            synced = false,
            status = "Lirik tidak ditemukan untuk \"$title\"",
        )
        cache[track.trackKey] = miss
        miss
    }

    private fun tryLrcLibGet(
        track: TrackInfo,
        artist: String,
        title: String,
        durationSec: Int,
    ): LyricsState? {
        if (artist.isBlank()) return null
        val params = buildString {
            append("track_name=").append(enc(title))
            append("&artist_name=").append(enc(artist))
            if (durationSec > 0) append("&duration=").append(durationSec)
        }
        val body = httpGet("https://lrclib.net/api/get?$params") ?: return null
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return null
        return parseLrcLibObject(track, obj, "LRCLIB")
    }

    private fun tryLrcLibSearch(track: TrackInfo, artist: String, title: String): LyricsState? {
        val q = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" ")
        val body = httpGet("https://lrclib.net/api/search?q=${enc(q)}") ?: return null
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return null
        // Prefer first item with syncedLyrics
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val synced = obj.optString("syncedLyrics", "").trim()
            if (synced.isNotEmpty() && synced != "null") {
                return parseLrcLibObject(track, obj, "LRCLIB Search")
            }
        }
        if (arr.length() > 0) {
            val first = arr.optJSONObject(0) ?: return null
            return parseLrcLibObject(track, first, "LRCLIB Plain")
        }
        return null
    }

    private fun parseLrcLibObject(track: TrackInfo, obj: JSONObject, source: String): LyricsState? {
        val synced = obj.optString("syncedLyrics", "").trim()
        if (synced.isNotEmpty() && synced != "null") {
            val parsed = LrcParser.parseLrc(synced)
            if (parsed.isNotEmpty()) {
                return LyricsState(
                    trackKey = track.trackKey,
                    lines = parsed,
                    synced = true,
                    status = "Lirik sinkron aktif ($source • ${parsed.size} baris)",
                )
            }
        }
        val plain = obj.optString("plainLyrics", "").trim()
        if (plain.isNotEmpty() && plain != "null") {
            val parsed = LrcParser.fromPlainText(plain, track.durationMs)
            if (parsed.isNotEmpty()) {
                return LyricsState(
                    trackKey = track.trackKey,
                    lines = parsed,
                    synced = false,
                    status = "Lirik teks (estimasi waktu • $source)",
                )
            }
        }
        return null
    }

    private fun tryLyricsOvh(track: TrackInfo, artist: String, title: String): LyricsState? {
        if (artist.isBlank()) return null
        val url = "https://api.lyrics.ovh/v1/${enc(artist)}/${enc(title)}"
        val body = httpGet(url) ?: return null
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val lyrics = obj.optString("lyrics", "").trim()
        if (lyrics.isEmpty()) return null
        val parsed = LrcParser.fromPlainText(lyrics, track.durationMs)
        if (parsed.isEmpty()) return null
        return LyricsState(
            trackKey = track.trackKey,
            lines = parsed,
            synced = false,
            status = "Lirik teks (lyrics.ovh • ${parsed.size} baris)",
        )
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun httpGet(urlStr: String): String? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 6_000
            setRequestProperty("User-Agent", "AuralysLyricsOverlay/1.0 (Android)")
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}
