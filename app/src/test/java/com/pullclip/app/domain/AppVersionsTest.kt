package com.pullclip.app.domain

import com.pullclip.app.domain.model.AppVersions
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionsTest {
    @Test fun laterNumbersAreNewer() {
        assertTrue(AppVersions.isNewer("1.0.1", "1.0.0"))
        assertTrue(AppVersions.isNewer("v1.1.0", "1.0.9"))
        assertTrue(AppVersions.isNewer("1.10", "1.9"))
        assertTrue(AppVersions.isNewer("2", "1.9.9"))
    }

    @Test fun sameOrEarlierIsNotNewer() {
        assertFalse(AppVersions.isNewer("1.0.0", "1.0.0"))
        assertFalse(AppVersions.isNewer("v1.0", "1.0.0"))
        assertFalse(AppVersions.isNewer("0.9.9", "1.0.0"))
    }

    @Test fun aReleaseBeatsItsPreRelease() {
        assertTrue(AppVersions.isNewer("1.2.0", "1.2.0-beta"))
        assertFalse(AppVersions.isNewer("1.2.0-beta", "1.2.0"))
        assertTrue(AppVersions.isNewer("1.2.0-beta", "1.1.0"))
    }

    @Test fun textThatIsNotAVersionIsNeverNewer() {
        assertFalse(AppVersions.isNewer("nightly", "1.0.0"))
        assertFalse(AppVersions.isNewer("", "1.0.0"))
    }
}
