package com.starling.auralyslyrics

object LrcParser {
    private val TAG_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    fun parseLrc(lrc: String): List<LyricLine> {
        val result = mutableListOf<LyricLine>()
        for (rawLine in lrc.lines()) {
            val matches = TAG_REGEX.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val text = rawLine.replace(TAG_REGEX, "").trim()
            if (text.isEmpty()) continue
            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: 0L
                val sec = m.groupValues[2].toLongOrNull() ?: 0L
                val fracStr = m.groupValues[3]
                val ms = when (fracStr.length) {
                    0 -> 0L
                    1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                    else -> fracStr.take(3).toLongOrNull() ?: 0L
                }
                result.add(LyricLine(min * 60_000L + sec * 1_000L + ms, text))
            }
        }
        return result.sortedBy { it.timeMs }
    }

    fun fromPlainText(plain: String, durationMs: Long): List<LyricLine> {
        val lines = plain.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()
        val total = if (durationMs > 10_000L) durationMs else (lines.size * 3_500L)
        val step = total / lines.size.coerceAtLeast(1)
        return lines.mapIndexed { idx, line ->
            LyricLine(idx * step, line)
        }
    }

    /** Returns Pair(currentLineText, nextLineText). */
    fun findActive(lines: List<LyricLine>, posMs: Long): Pair<String, String> {
        if (lines.isEmpty()) return "" to ""
        var activeIdx = -1
        for (i in lines.indices) {
            if (lines[i].timeMs <= posMs) {
                activeIdx = i
            } else {
                break
            }
        }
        if (activeIdx < 0) {
            return "♪ ..." to lines.first().text
        }
        val current = lines[activeIdx].text
        val next = lines.getOrNull(activeIdx + 1)?.text.orEmpty()
        return current to next
    }
}
