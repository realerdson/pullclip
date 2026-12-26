package com.pullclip.app.domain.model

/**
 * A published version of PullClip. [downloadUrl] is the APK for this phone's processor type
 * when the release has one; otherwise the user picks from [pageUrl].
 */
data class AppRelease(val version: String, val pageUrl: String, val downloadUrl: String?)

object AppVersions {
    /**
     * True if [candidate] is a later version than [current]: "v1.2.0" > "1.1.9", "1.10" > "1.9",
     * and "1.2.0" > "1.2.0-beta". Text that isn't a version is never newer.
     */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = parse(candidate) ?: return false
        val b = parse(current) ?: return true
        for (i in 0 until maxOf(a.numbers.size, b.numbers.size)) {
            val x = a.numbers.getOrElse(i) { 0 }
            val y = b.numbers.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        // Same numbers: a release beats its own pre-release.
        return !a.preRelease && b.preRelease
    }

    private class Parsed(val numbers: List<Int>, val preRelease: Boolean)

    private fun parse(text: String): Parsed? {
        val core = text.trim().removePrefix("v").removePrefix("V")
        val numbersPart = core.substringBefore('-').substringBefore('+')
        val numbers = numbersPart.split('.').map { it.toIntOrNull() ?: return null }
        if (numbers.isEmpty()) return null
        return Parsed(numbers, preRelease = core.substringBefore('+').contains('-'))
    }
}
