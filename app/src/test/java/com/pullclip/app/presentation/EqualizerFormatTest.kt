package com.pullclip.app.presentation

import com.pullclip.app.presentation.screens.music.formatDb
import com.pullclip.app.presentation.screens.music.formatHz
import org.junit.Assert.assertEquals
import org.junit.Test

class EqualizerFormatTest {
    @Test fun decibels() {
        assertEquals("+3 dB", formatDb(300))
        assertEquals("-4.5 dB", formatDb(-450))
        assertEquals("0 dB", formatDb(0))
    }

    @Test fun frequencies() {
        assertEquals("60 Hz", formatHz(60))
        assertEquals("14 kHz", formatHz(14000))
        assertEquals("3.6 kHz", formatHz(3600))
    }
}
