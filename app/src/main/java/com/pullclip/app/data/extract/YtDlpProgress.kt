package com.pullclip.app.data.extract

/**
 * Turns yt-dlp's progress lines ("[download]  42.0% of ~ 12.30MiB at 1.00MiB/s ETA 00:07")
 * into bytes downloaded so far, adding up the parts of one download: yt-dlp fetches picture and
 * sound one after the other, each counting from 0%. Pure Kotlin so it is tested on the JVM.
 */
class YtDlpProgress {
    private var finishedParts = 0L
    private var partBytes = 0L
    private var lastPercent = -1f

    /** Bytes so far, or null while no line has said how big the part is. */
    fun onLine(percent: Float, line: String): Long? {
        if (percent < 0f) return current()
        // Back near the start: the next part began (picture done, sound next).
        if (lastPercent >= 0f && percent + 1f < lastPercent) finishedParts += partBytes
        size(line)?.let { partBytes = it }
        lastPercent = percent.coerceAtMost(100f)
        return current()
    }

    private fun current(): Long? =
        if (partBytes <= 0) null else finishedParts + (partBytes * (lastPercent.coerceAtLeast(0f) / 100f)).toLong()

    internal companion object {
        private val SIZE = Regex("""\bof\s+~?\s*([\d.]+)\s*(B|KiB|MiB|GiB|TiB)\b""")
        private val UNITS = mapOf("B" to 1L, "KiB" to (1L shl 10), "MiB" to (1L shl 20), "GiB" to (1L shl 30), "TiB" to (1L shl 40))

        /** "… of ~ 12.30MiB …" → 12897484; null when the line gives no size. */
        fun size(line: String): Long? {
            val match = SIZE.find(line) ?: return null
            val number = match.groupValues[1].toDoubleOrNull() ?: return null
            return (number * UNITS.getValue(match.groupValues[2])).toLong()
        }
    }
}
