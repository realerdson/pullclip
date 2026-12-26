package com.pullclip.app.data.worker

/**
 * Decides when a progress update is worth a database write and a notification refresh:
 * every whole percent (at most every [minIntervalMs]), or on a timer when the size is unknown.
 */
class ProgressThrottle(
    private val totalBytes: Long,
    private val minIntervalMs: Long = 400,
    private val unknownSizeIntervalMs: Long = 1_000,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var lastPercent = -1
    private var lastEmitAt = 0L

    fun shouldEmit(downloadedBytes: Long): Boolean {
        val now = clock()
        val elapsed = now - lastEmitAt
        val emit = if (totalBytes > 0) {
            val percent = percentOf(downloadedBytes)
            percent > lastPercent && (elapsed >= minIntervalMs || percent == 100)
        } else {
            elapsed >= unknownSizeIntervalMs
        }
        if (emit) {
            lastEmitAt = now
            if (totalBytes > 0) lastPercent = percentOf(downloadedBytes)
        }
        return emit
    }

    fun percentOf(downloadedBytes: Long): Int =
        if (totalBytes > 0) ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100) else 0
}
