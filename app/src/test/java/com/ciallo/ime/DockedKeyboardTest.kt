package com.ciallo.ime

import com.ciallo.ime.floating.DockedBounds
import com.ciallo.ime.floating.ImeInsetsCalculator
import com.ciallo.ime.floating.InsetsSpec
import com.ciallo.ime.floating.KeyboardForm
import org.junit.Assert.assertEquals
import org.junit.Test

class DockedKeyboardTest {
    @Test fun selectsFormBySmallestWidthWithFallback() {
        assertEquals(KeyboardForm.PHONE_DOCKED, KeyboardForm.select(360, 800))
        assertEquals(KeyboardForm.PHONE_DOCKED, KeyboardForm.select(599, 900))
        assertEquals(KeyboardForm.TABLET_FLOATING, KeyboardForm.select(600, 900))
        assertEquals(KeyboardForm.TABLET_FLOATING, KeyboardForm.select(0, 650))
    }

    @Test fun fitsBottomAndRightWithinUsableViewport() {
        assertEquals(DockedBounds(0, 428, 360, 286), DockedBounds.fit(360, 714, 1f, false))
        assertEquals(DockedBounds(90, 428, 270, 286), DockedBounds.fit(360, 714, 1f, true))
        assertEquals(DockedBounds(0, 157, 680, 164), DockedBounds.fit(680, 321, 1f, false))
        assertEquals(DockedBounds(0, 662, 360, 288), DockedBounds.fit(360, 950, 1f, false))
    }

    @Test fun dockedInsetsReserveHeightAndLimitTouchToActualPanel() {
        assertEquals(InsetsSpec(400, 400, 90, 400, 360, 714),
            ImeInsetsCalculator.compute(738, 90, 400, 270, 314, docked = true))
        assertEquals(InsetsSpec(738, 738, 90, 400, 360, 714),
            ImeInsetsCalculator.compute(738, 90, 400, 270, 314))
        assertEquals(InsetsSpec(738, 738, 0, 0, 0, 0),
            ImeInsetsCalculator.compute(738, 0, 0, 0, 0, docked = true))
    }
}
