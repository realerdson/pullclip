package com.pullclip.app.domain.util

import java.util.Locale

/** "1.4 MB" style sizes (1024-based), or "—" for unknown. Pure Kotlin, shared by UI and messages. */
fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "—"
    val units = listOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return if (unit == 0) "$bytes B" else String.format(Locale.getDefault(), "%.1f %s", value, units[unit])
}
