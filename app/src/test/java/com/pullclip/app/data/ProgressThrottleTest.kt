package com.pullclip.app.data

import com.pullclip.app.data.worker.ProgressThrottle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressThrottleTest {
    private var now = 0L
    private val clock = { now }

    @Test fun `emits at most once per percent and interval`() {
        val throttle = ProgressThrottle(totalBytes = 1_000, minIntervalMs = 100, clock = clock)
        now = 1_000
        assertTrue(throttle.shouldEmit(5))   // 0% → first emit
        now += 500
        assertFalse(throttle.shouldEmit(8))  // still 0%
        assertTrue(throttle.shouldEmit(20))  // 2%
        now += 10
        assertFalse(throttle.shouldEmit(40)) // 4%, but too soon
        assertTrue(throttle.shouldEmit(1_000)) // 100% always goes through
    }

    @Test fun `unknown size emits on a timer`() {
        val throttle = ProgressThrottle(totalBytes = -1, unknownSizeIntervalMs = 1_000, clock = clock)
        now = 5_000
        assertTrue(throttle.shouldEmit(1))
        now += 999
        assertFalse(throttle.shouldEmit(2))
        now += 1
        assertTrue(throttle.shouldEmit(3))
        assertEquals(0, throttle.percentOf(3))
    }
}
