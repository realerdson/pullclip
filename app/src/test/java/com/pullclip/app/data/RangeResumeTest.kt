package com.pullclip.app.data

import com.pullclip.app.data.api.RangeResume
import com.pullclip.app.data.api.ResumeDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RangeResumeTest {
    private fun decide(
        code: Int,
        offset: Long,
        contentRange: String? = null,
        contentLength: Long = -1,
        knownTotal: Long = 1_000,
        hasValidator: Boolean = true,
    ) = RangeResume.decide(code, offset, contentRange, contentLength, knownTotal, hasValidator)

    @Test fun `range header only when there is something to resume`() {
        assertNull(RangeResume.rangeHeader(0))
        assertEquals("bytes=400-", RangeResume.rangeHeader(400))
    }

    @Test fun `parses content range forms`() {
        assertEquals(RangeResume.ContentRange(400, 999, 1_000), RangeResume.parseContentRange("bytes 400-999/1000"))
        assertEquals(RangeResume.ContentRange(400, 999, null), RangeResume.parseContentRange("bytes 400-999/*"))
        assertEquals(RangeResume.ContentRange(-1, -1, 1_000), RangeResume.parseContentRange("bytes */1000"))
        assertNull(RangeResume.parseContentRange("bytes 9-1/1000"))
        assertNull(RangeResume.parseContentRange("items 0-1/2"))
        assertNull(RangeResume.parseContentRange(null))
    }

    @Test fun `appends when the server sends the range asked for`() {
        assertEquals(
            ResumeDecision.Append(offset = 400, total = 1_000),
            decide(206, 400, "bytes 400-999/1000", contentLength = 600),
        )
        // Unknown total in Content-Range: work it out from the body length.
        assertEquals(
            ResumeDecision.Append(offset = 400, total = 1_000),
            decide(206, 400, "bytes 400-999/*", contentLength = 600),
        )
    }

    @Test fun `restarts on a full response, e g when If-Range saw a changed file`() {
        assertEquals(ResumeDecision.Restart(total = 1_200), decide(200, 400, contentLength = 1_200))
        assertEquals(ResumeDecision.Restart(total = 1_000), decide(200, 0, contentLength = -1))
    }

    @Test fun `asks again without a range when the ranges don't line up`() {
        assertEquals(ResumeDecision.RetryWithoutRange, decide(206, 400, "bytes 0-999/1000"))
        assertEquals(ResumeDecision.RetryWithoutRange, decide(206, 400, null))
        // No validator, and the size changed: the file isn't the one we started.
        assertEquals(
            ResumeDecision.RetryWithoutRange,
            decide(206, 400, "bytes 400-1199/1200", hasValidator = false),
        )
    }

    @Test fun `416 means done only when the partial file is already whole`() {
        assertEquals(ResumeDecision.Complete, decide(416, 1_000, "bytes */1000"))
        assertEquals(ResumeDecision.RetryWithoutRange, decide(416, 1_200, "bytes */1000"))
        assertEquals(ResumeDecision.RetryWithoutRange, decide(416, 400, null))
    }

    @Test fun `other codes are errors, some worth retrying`() {
        val notFound = decide(404, 400) as ResumeDecision.HttpError
        assertFalse(notFound.isTransient)
        assertTrue((decide(503, 0) as ResumeDecision.HttpError).isTransient)
        assertTrue((decide(429, 0) as ResumeDecision.HttpError).isTransient)
    }

    @Test fun `validator prefers a strong ETag and skips weak ones`() {
        assertEquals("\"abc\"", RangeResume.validator("\"abc\"", "Tue, 01 Dec 2026 10:00:00 GMT"))
        assertEquals("Tue, 01 Dec 2026 10:00:00 GMT", RangeResume.validator("W/\"abc\"", "Tue, 01 Dec 2026 10:00:00 GMT"))
        assertNull(RangeResume.validator("W/\"abc\"", null))
    }
}
