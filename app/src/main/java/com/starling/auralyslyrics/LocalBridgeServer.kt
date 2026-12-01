package com.starling.auralyslyrics

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Tiny localhost HTTP bridge on 127.0.0.1:47321 so LyricsFlow Native Mod inside
 * Starling / Sunrise Minecraft can render synced lyrics directly IN-GAME:
 *   GET /state         -> live Auralys / Spotify / YT Music track + synced LRC + position
 *   GET /search?q=...  -> fetches synced LRC from LRCLIB for `/lyrics search <song>` in Minecraft
 */
object LocalBridgeServer {
    const val PORT = 47321
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        Thread({
            try {
                val ss = ServerSocket(PORT, 16, InetAddress.getByName("127.0.0.1"))
                serverSocket = ss
                while (running.get()) {
                    val client = runCatching { ss.accept() }.getOrNull() ?: break
                    Thread { handleClient(client) }.start()
                }
            } catch (_: Throwable) {
                running.set(false)
            }
        }, "LyricsFlow-LocalBridge").start()
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            runCatching {
                s.soTimeout = 4000
                val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                val requestLine = reader.readLine() ?: return
                val path = requestLine.split(" ").getOrNull(1) ?: "/"

                val body = when {
                    path.startsWith("/search") -> handleSearch(path)
                    else -> handleState()
                }

                val bytes = body.toByteArray(Charsets.UTF_8)
                val header = "HTTP/1.1 200 OK\r\n" +
                    "Content-Type: application/json; charset=utf-8\r\n" +
                    "Content-Length: ${bytes.size}\r\n" +
                    "Connection: close\r\n\r\n"
                val out = s.getOutputStream()
                out.write(header.toByteArray(Charsets.US_ASCII))
                out.write(bytes)
                out.flush()
            }
        }
    }

    private fun handleState(): String {
        val track = TrackBus.track.value
        val lyrics = TrackBus.lyrics.value
        val posMs = track.currentPositionMs(0)
        val (cur, nxt) = LrcParser.findActive(lyrics.lines, posMs)

        val lrcText = buildString {
            for (line in lyrics.lines) {
                val totalSec = line.timeMs / 1000L
                val min = totalSec / 60L
                val sec = totalSec % 60L
                val cs = (line.timeMs % 1000L) / 10L
                append(String.format("[%02d:%02d.%02d]%s\n", min, sec, cs, line.text))
            }
        }

        val localTime = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date())

        return JSONObject().apply {
            put("app", track.appLabel)
            put("title", track.title)
            put("artist", track.artist)
            put("playing", track.hasTrack && track.isPlaying)
            put("posMs", posMs)
            put("durationMs", track.durationMs)
            put("currentLine", cur)
            put("nextLine", nxt)
            put("localTime", localTime)
            put("lrc", lrcText)
        }.toString()
    }

    private fun handleSearch(path: String): String {
        val rawQ = path.substringAfter("q=", "").substringBefore("&")
        val query = runCatching { URLDecoder.decode(rawQ, "UTF-8") }.getOrDefault(rawQ).trim()
        if (query.isEmpty()) {
            return JSONObject().put("found", false).toString()
        }

        val fakeTrack = TrackInfo(
            packageName = "minecraft.search",
            appLabel = "LRCLIB",
            title = query,
            artist = "",
            durationMs = 210_000L,
            isPlaying = true,
        )
        val fetched = runBlocking { LyricsFetcher.fetch(fakeTrack) }
        if (fetched.lines.isEmpty()) {
            return JSONObject().put("found", false).toString()
        }

        val lrcText = buildString {
            for (line in fetched.lines) {
                val totalSec = line.timeMs / 1000L
                val min = totalSec / 60L
                val sec = totalSec % 60L
                val cs = (line.timeMs % 1000L) / 10L
                append(String.format("[%02d:%02d.%02d]%s\n", min, sec, cs, line.text))
            }
        }

        return JSONObject().apply {
            put("found", true)
            put("title", query)
            put("artist", "")
            put("lrc", lrcText)
        }.toString()
    }
}
