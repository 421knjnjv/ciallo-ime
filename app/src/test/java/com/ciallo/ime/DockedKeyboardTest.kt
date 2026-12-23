package com.ciallo.ime

import com.ciallo.ime.floating.DockedBounds
import com.ciallo.ime.floating.ImeInsetsCalculator
import com.ciallo.ime.floating.InsetsSpec
import com.ciallo.ime.floating.KeyboardForm
import com.ciallo.ime.floating.PHONE_LANDSCAPE_DRAG_HEIGHT_DP
import com.ciallo.ime.floating.PHONE_LANDSCAPE_RESIZE_HEIGHT_DP
import com.ciallo.ime.floating.PlacementConfig
import com.ciallo.ime.floating.PlacementController
import com.ciallo.ime.floating.WindowMode
import com.ciallo.ime.floating.TOP_BAR_HEIGHT_DP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DockedKeyboardTest {
    @Test fun selectsFormBySmallestWidthAndOrientation() {
        assertEquals(KeyboardForm.PHONE_DOCKED, KeyboardForm.select(360, 360, landscape = false))
        assertEquals(KeyboardForm.PHONE_FLOATING, KeyboardForm.select(599, 360, landscape = true))
        assertEquals(KeyboardForm.TABLET_FLOATING, KeyboardForm.select(600, 600, landscape = false))
        assertEquals(KeyboardForm.TABLET_FLOATING, KeyboardForm.select(600, 600, landscape = true))
        assertEquals(KeyboardForm.PHONE_FLOATING, KeyboardForm.select(0, 321, landscape = true))
        assertEquals(KeyboardForm.TABLET_FLOATING, KeyboardForm.select(0, 650, landscape = false))
        assertFalse(KeyboardForm.PHONE_DOCKED.allowsOneHand)
        assertTrue(KeyboardForm.PHONE_FLOATING.allowsOneHand)
        assertTrue(KeyboardForm.TABLET_FLOATING.allowsOneHand)
    }

    @Test fun portraitHasCompactRowsAndFitsBottomAtFullWidth() {
        val bounds = DockedBounds.fit(360, 714, 1f)
        assertEquals(DockedBounds(482, 360, 232, 16), bounds)
        assertEquals(172, bounds.height - bounds.bottomPadding - TOP_BAR_HEIGHT_DP)
        assertEquals(DockedBounds(718, 360, 232, 16), DockedBounds.fit(360, 950, 1f))
        assertEquals(DockedBounds(964, 720, 464, 32), DockedBounds.fit(720, 1428, 2f))
    }

    @Test fun shortPortraitReducesPaddingBeforeKeyHeight() {
        assertEquals(DockedBounds(0, 360, 224, 8), DockedBounds.fit(360, 224, 1f))
        assertEquals(DockedBounds(0, 360, 200, 0), DockedBounds.fit(360, 200, 1f))
    }

    @Test fun landscapeDefaultsFitFourRowsAndRestoreAfterPortrait() {
        val config = PlacementConfig.phoneLandscape
        val landscape = PlacementController(1f, config)
        landscape.setViewport(680, 321)
        assertEquals(456, landscape.panelWidth)
        assertEquals(240, landscape.panelHeight)
        val handles = PHONE_LANDSCAPE_DRAG_HEIGHT_DP + PHONE_LANDSCAPE_RESIZE_HEIGHT_DP
        assertEquals(38, (landscape.panelHeight - handles - TOP_BAR_HEIGHT_DP) / 4)
        assertEquals(224f, landscape.x, 0f)
        assertEquals(81f, landscape.y, 0f)
        landscape.toggleOneHand()
        landscape.dragBy(-60f, -10f)
        landscape.resizeBy(-20f, -12f)
        val saved = landscape.currentSnapshot()

        assertEquals(360, DockedBounds.fit(360, 714, 1f).width)
        val restored = PlacementController(1f, config)
        restored.setViewport(680, 321)
        restored.restore(saved)
        assertEquals(WindowMode.ONE_HAND, restored.mode)
        assertEquals(landscape.panelWidth, restored.panelWidth)
        assertEquals(landscape.panelHeight, restored.panelHeight)
        assertEquals(landscape.x, restored.x, 0.01f)
        assertEquals(landscape.y, restored.y, 0.01f)
        restored.setViewport(520, 220)
        assertEquals(220, restored.panelHeight)
        assertEquals(0f, restored.y, 0f)
    }

    @Test fun dockedInsetsReserveHeightAndFloatingInsetsOnlyLimitTouch() {
        val navigationHeight = 24
        val bounds = DockedBounds.fit(360, 738 - navigationHeight, 1f)
        assertEquals(InsetsSpec(482, 482, 0, 482, 360, 714),
            ImeInsetsCalculator.compute(738, 0, bounds.top, bounds.width, bounds.height, docked = true))
        assertEquals(InsetsSpec(321, 321, 224, 81, 680, 321),
            ImeInsetsCalculator.compute(321, 224, 81, 456, 240))
        assertEquals(InsetsSpec(738, 738, 0, 0, 0, 0),
            ImeInsetsCalculator.compute(738, 0, 0, 0, 0, docked = true))
    }

    @Test fun topBarSwitchesToCandidatesAndBackToTools() {
        assertEquals(44, TOP_BAR_HEIGHT_DP)
        assertEquals(KeyboardTopBar.TOOLS, KeyboardTopBar.forContent(0))
        assertEquals(KeyboardTopBar.CANDIDATES, KeyboardTopBar.forContent(1))
        assertEquals(KeyboardTopBar.CANDIDATES, KeyboardTopBar.forContent(8))
        assertEquals(KeyboardTopBar.TOOLS, KeyboardTopBar.forContent(0))
    }
}
