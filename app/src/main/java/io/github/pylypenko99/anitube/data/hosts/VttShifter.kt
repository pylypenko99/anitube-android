package io.github.pylypenko99.anitube.data.hosts

/**
 * Shifts WebVTT cue timestamps by [delayMs] (clamped at 00:00:00.000) for hosts like FENIX
 * that supply subtitle timing offsets.
 */
object VttShifter {
    private val cueLineRegex = Regex(
        """^((?:\d+:)?\d{2}:\d{2}\.\d{3})\s*-->\s*((?:\d+:)?\d{2}:\d{2}\.\d{3})(.*)$""",
    )

    fun shift(vtt: String, delayMs: Long): String {
        if (delayMs == 0L) return vtt
        return vtt.split('\n').joinToString("\n") { rawLine ->
            val cr = if (rawLine.endsWith("\r")) "\r" else ""
            val line = if (cr.isNotEmpty()) rawLine.dropLast(1) else rawLine
            val match = cueLineRegex.matchEntire(line)
            if (match == null) {
                rawLine
            } else {
                val start = formatTimestamp((parseTimestamp(match.groupValues[1]) + delayMs).coerceAtLeast(0L))
                val end = formatTimestamp((parseTimestamp(match.groupValues[2]) + delayMs).coerceAtLeast(0L))
                "$start --> $end${match.groupValues[3]}$cr"
            }
        }
    }

    internal fun parseTimestamp(ts: String): Long {
        val parts = ts.split(':', '.')
        return when (parts.size) {
            4 -> {
                val h = parts[0].toLong()
                val m = parts[1].toLong()
                val s = parts[2].toLong()
                val ms = parts[3].toLong()
                ((h * 3600 + m * 60 + s) * 1000) + ms
            }
            3 -> {
                val m = parts[0].toLong()
                val s = parts[1].toLong()
                val ms = parts[2].toLong()
                ((m * 60 + s) * 1000) + ms
            }
            else -> 0L
        }
    }

    internal fun formatTimestamp(totalMs: Long): String {
        val clamped = totalMs.coerceAtLeast(0L)
        val ms = clamped % 1000L
        val totalSec = clamped / 1000L
        val sec = totalSec % 60L
        val min = (totalSec / 60L) % 60L
        val hr = totalSec / 3600L
        return "%02d:%02d:%02d.%03d".format(hr, min, sec, ms)
    }
}
