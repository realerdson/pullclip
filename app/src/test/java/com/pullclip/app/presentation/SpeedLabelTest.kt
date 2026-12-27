package com.pullclip.app.presentation

import com.pullclip.app.presentation.screens.player.speedLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeedLabelTest {
    @Test fun speedsReadAsTheyAre() {
        assertEquals("1×", speedLabel(1f))
        assertEquals("2×", speedLabel(2f))
        assertEquals("1.25×", speedLabel(1.25f))
        assertEquals("1.5×", speedLabel(1.5f))
        assertEquals("0.5×", speedLabel(0.5f))
        assertEquals("0.75×", speedLabel(0.75f))
    }
}
