package com.pullclip.app.data

import com.pullclip.app.data.update.GitHubReleases
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GitHubReleasesTest {
    private val release = """
        {"tag_name": "v1.1.0", "html_url": "https://github.com/me/pullclip/releases/tag/v1.1.0", "draft": false,
         "assets": [
           {"name": "app-armeabi-v7a-release.apk", "browser_download_url": "https://github.com/d/armeabi-v7a.apk"},
           {"name": "app-arm64-v8a-release.apk", "browser_download_url": "https://github.com/d/arm64-v8a.apk"},
           {"name": "app-x86_64-release.apk", "browser_download_url": "https://github.com/d/x86_64.apk"},
           {"name": "checksums.txt", "browser_download_url": "https://github.com/d/checksums.txt"}
         ]}
    """.trimIndent()

    @Test fun picksTheApkForThePhonesProcessor() {
        val parsed = GitHubReleases.parse(release, listOf("arm64-v8a", "armeabi-v7a", "armeabi"))!!
        assertEquals("1.1.0", parsed.version)
        assertEquals("https://github.com/me/pullclip/releases/tag/v1.1.0", parsed.pageUrl)
        assertEquals("https://github.com/d/arm64-v8a.apk", parsed.downloadUrl)
        // An older phone falls back to its second choice.
        assertEquals("https://github.com/d/armeabi-v7a.apk", GitHubReleases.parse(release, listOf("armeabi-v7a", "armeabi"))!!.downloadUrl)
    }

    @Test fun withoutAMatchingApkTheReleasePageIsUsed() {
        assertNull(GitHubReleases.parse(release, listOf("riscv64"))!!.downloadUrl)
    }

    @Test fun aProcessorTypeMustMatchAsAWholeWord() {
        assertNull(GitHubReleases.parse(release, listOf("x86"))!!.downloadUrl)
        assertEquals("https://github.com/d/x86_64.apk", GitHubReleases.parse(release, listOf("x86_64", "x86"))!!.downloadUrl)
    }

    @Test fun aSingleApkIsForEveryPhone() {
        val one = """{"tag_name": "1.2.0", "html_url": "https://g/r", "assets": [{"name": "PullClip.apk", "browser_download_url": "https://g/a.apk"}]}"""
        assertEquals("https://g/a.apk", GitHubReleases.parse(one, listOf("arm64-v8a"))!!.downloadUrl)
    }

    @Test fun anythingElseIsNotARelease() {
        assertNull(GitHubReleases.parse("""{"message": "Not Found"}""", listOf("arm64-v8a")))
        assertNull(GitHubReleases.parse("<html>", listOf("arm64-v8a")))
    }
}
