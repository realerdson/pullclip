package com.pullclip.app.data

import com.pullclip.app.data.extract.YtDlpProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YtDlpProgressTest {

    @Test fun readsTheSizeFromAProgressLine() {
        assertEquals(10L * 1024 * 1024, YtDlpProgress.size("[download]  42.0% of   10.00MiB at  1.00MiB/s ETA 00:06"))
        assertEquals(1536L, YtDlpProgress.size("[download]   5.0% of ~   1.50KiB at 10.00KiB/s ETA 00:01 (frag 1/9)"))
        assertEquals((2.5 * (1L shl 30)).toLong(), YtDlpProgress.size("[download] 100% of 2.50GiB in 00:10:00 at 4.00MiB/s"))
        assertNull(YtDlpProgress.size("[download] Destination: media.f299.mp4"))
    }

    @Test fun addsUpPictureThenSound() {
        val progress = YtDlpProgress()
        assertEquals(500L, progress.onLine(50f, "[download]  50.0% of 1000.00B at 1KiB/s"))
        assertEquals(1000L, progress.onLine(100f, "[download] 100% of 1000.00B in 00:01"))
        // The sound starts from 0%: what came before counts.
        assertEquals(1100L, progress.onLine(10f, "[download]  10.0% of 1000.00B at 1KiB/s"))
        assertEquals(2000L, progress.onLine(100f, "[download] 100% of 1000.00B in 00:01"))
    }

    @Test fun smallWobblesDontStartANewPart() {
        val progress = YtDlpProgress()
        progress.onLine(40f, "40.0% of ~ 1000.00B")
        assertEquals(395L, progress.onLine(39.5f, "39.5% of ~ 1000.00B"))
    }

    @Test fun unknownUntilALineGivesASize() {
        val progress = YtDlpProgress()
        assertNull(progress.onLine(-1f, "[youtube] aqz: Downloading webpage"))
        assertNull(progress.onLine(12f, "[download]  12.0% at 1.00MiB/s"))
        assertEquals(120L, progress.onLine(12f, "[download]  12.0% of 1000.00B"))
    }
}
