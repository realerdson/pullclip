package com.pullclip.app.domain

import com.pullclip.app.domain.model.DownloadNote
import com.pullclip.app.domain.model.ExtractFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class DownloadNoteTest {

    @Test fun everyNoteSurvivesTheDatabaseRoundTrip() {
        val notes = listOf(
            DownloadNote.ServerBusy, DownloadNote.ConnectionLost, DownloadNote.WaitingToResume,
            DownloadNote.StorageFull, DownloadNote.UnexpectedRange, DownloadNote.NoData,
            DownloadNote.NetworkFailed, DownloadNote.Unexpected, DownloadNote.HttpError(503),
            DownloadNote.ExtractError(ExtractFailure.PRIVATE), DownloadNote.ExtractError(ExtractFailure.OTHER),
        )
        notes.forEach { assertEquals(it, DownloadNote.fromCode(it.code)) }
    }

    @Test fun codesAreStable() {
        // Saved in Room: changing one turns existing rows into Legacy text.
        assertEquals("storage_full", DownloadNote.StorageFull.code)
        assertEquals("http:404", DownloadNote.HttpError(404).code)
        assertEquals("extract:login_required", DownloadNote.ExtractError(ExtractFailure.LOGIN_REQUIRED).code)
    }

    @Test fun emptyMeansNoNote() {
        assertNull(DownloadNote.fromCode(null))
        assertNull(DownloadNote.fromCode(""))
    }

    @Test fun oldFreeTextIsKeptAsItIs() {
        val old = "Connection lost. Retrying…"
        assertEquals(DownloadNote.Legacy(old), DownloadNote.fromCode(old))
        assertEquals(DownloadNote.Legacy("http:abc"), DownloadNote.fromCode("http:abc"))
    }

    @Test fun retryIsOfferedOnlyWhenItCanHelp() {
        assertTrue(DownloadNote.NetworkFailed.canRetry)
        assertTrue(DownloadNote.StorageFull.canRetry)
        assertTrue(DownloadNote.HttpError(503).canRetry)
        assertTrue(DownloadNote.ExtractError(ExtractFailure.RATE_LIMITED).canRetry)
        assertTrue(DownloadNote.ExtractError(ExtractFailure.OTHER).canRetry)
        for (reason in listOf(ExtractFailure.PRIVATE, ExtractFailure.LOGIN_REQUIRED, ExtractFailure.UNAVAILABLE, ExtractFailure.NO_FILE)) {
            assertFalse(DownloadNote.ExtractError(reason).canRetry)
        }
    }
}
