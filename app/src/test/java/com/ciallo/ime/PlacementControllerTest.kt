package com.ciallo.ime

import com.ciallo.ime.floating.ImeInsetsCalculator
import com.ciallo.ime.floating.OneHandSide
import com.ciallo.ime.floating.PlacementController
import com.ciallo.ime.floating.PlacementSnapshot
import com.ciallo.ime.floating.WindowMode
import com.ciallo.ime.keyboard.KeyType
import com.ciallo.ime.keyboard.KeyboardLayout
import com.ciallo.ime.keyboard.totalKeyCount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlacementControllerTest {

    private fun controller(w: Int = 2000, h: Int = 1000, density: Float = 1f): PlacementController {
        val c = PlacementController(density)
        c.setViewport(w, h)
        return c
    }

    @Test
    fun defaultNormalSizeIsLimitedByWidthFraction() {
        // 2000 宽 * 0.55 = 1100，但默认 normalWidthDp=600dp 更小，所以取 600
        val c = controller()
        assertEquals(600, c.panelWidth)
        assertEquals(320, c.panelHeight)
        assertEquals(WindowMode.NORMAL, c.mode)
        // 默认在底部居中
        assertEquals((2000 - 600) / 2f, c.x, 0.01f)
        assertEquals(1000 - 320f, c.y, 0.01f)
    }

    @Test
    fun dragClampsInsideViewport() {
        val c = controller()
        c.dragBy(-5000f, -5000f)
        assertEquals(0f, c.x, 0.01f)
        assertEquals(0f, c.y, 0.01f)
        c.dragBy(5000f, 5000f)
        assertEquals(2000 - 600f, c.x, 0.01f)
        assertEquals(1000 - 320f, c.y, 0.01f)
    }

    @Test
    fun oneHandShrinksTo75PercentOnRightSideAndRestores() {
        val c = controller()
        c.dragBy(-500f, -200f)
        val normalX = c.x
        val normalY = c.y
        val normalW = c.panelWidth

        c.toggleOneHand()
        assertEquals(WindowMode.ONE_HAND, c.mode)
        assertEquals((normalW * 0.75f).toInt(), c.panelWidth)
        assertEquals(OneHandSide.RIGHT, c.oneHandSide)
        // 默认靠右并留 12dp 边距
        assertEquals(2000 - c.panelWidth - 12f, c.x, 0.5f)
        assertEquals(normalY, c.y, 0.01f)

        // 单手模式下拖动仍保持在该侧并记忆位置
        c.dragBy(-100f, 50f)
        val oneHandX = c.x
        val oneHandY = c.y
        assertEquals(OneHandSide.RIGHT, c.oneHandSide)

        // 再次切换恢复普通模式的尺寸和位置
        c.toggleOneHand()
        assertEquals(WindowMode.NORMAL, c.mode)
        assertEquals(normalW, c.panelWidth)
        assertEquals(normalX, c.x, 0.01f)
        assertEquals(normalY, c.y, 0.01f)

        // 再次进入单手时恢复上次单手位置
        c.toggleOneHand()
        assertEquals(oneHandX, c.x, 0.01f)
        assertEquals(oneHandY, c.y, 0.01f)
    }

    @Test
    fun oneHandSideUpdatesWhenDraggedToLeftHalf() {
        val c = controller()
        c.toggleOneHand()
        c.dragBy(-2000f, 0f)
        assertEquals(0f, c.x, 0.01f)
        assertEquals(OneHandSide.LEFT, c.oneHandSide)
    }

    @Test
    fun snapshotRoundTripPreservesNormalizedPosition() {
        val c1 = controller(2000, 1000)
        c1.dragBy(-1000f, -500f)
        val snap = c1.currentSnapshot()
        val expectedX = c1.x
        val expectedY = c1.y
        assertTrue(snap.normalPosX in 0f..1f)
        assertTrue(snap.normalPosY in 0f..1f)

        // 在不同分辨率下恢复，位置按归一化比例换算且不越界
        val c2 = PlacementController(1f)
        c2.restore(snap)
        c2.setViewport(1000, 500)
        val spanX = 1000 - c2.panelWidth
        val spanY = 500 - c2.panelHeight
        assertEquals(snap.normalPosX * spanX, c2.x, 0.01f)
        assertEquals(snap.normalPosY * spanY, c2.y, 0.01f)
        assertTrue(expectedX != c2.x || expectedY != c2.y)
    }

    @Test
    fun smallViewportKeepsPanelInside() {
        val c = controller(480, 400)
        assertTrue(c.panelWidth <= 480)
        assertTrue(c.panelHeight <= 400)
        assertTrue(c.x >= 0f && c.y >= 0f)
        c.dragBy(-300f, -300f)
        assertEquals(0f, c.x, 0.01f)
        assertEquals(0f, c.y, 0.01f)
    }

    @Test
    fun restoreClampsOutOfRangeSnapshot() {
        val c = PlacementController(1f)
        val dirty = PlacementSnapshot(
            normalWidthDp = -10f,
            normalHeightDp = 99999f,
            normalPosX = 2f,
            normalPosY = -3f,
            oneHandSide = OneHandSide.LEFT,
            oneHandScale = 5f,
            oneHandPosX = -1f,
            oneHandPosY = 9f,
            windowMode = WindowMode.ONE_HAND,
        )
        c.restore(dirty)
        c.setViewport(2000, 1000)
        val snap = c.currentSnapshot()
        assertTrue(snap.normalWidthDp >= 280f)
        assertTrue(snap.normalHeightDp <= 900f)
        assertTrue(snap.normalPosX in 0f..1f)
        assertTrue(snap.normalPosY in 0f..1f)
        assertTrue(snap.oneHandScale in 0.6f..0.9f)
        assertTrue(c.x >= 0f && c.x + c.panelWidth <= 2000f)
        assertTrue(c.y >= 0f && c.y + c.panelHeight <= 1000f)
    }

    @Test
    fun toggleOneHandBeforeViewportStillSwitchesMode() {
        val c = PlacementController(1f)
        c.toggleOneHand()
        assertEquals(WindowMode.ONE_HAND, c.mode)
        assertFalse(c.dragBy(10f, 10f))
    }

    @Test
    fun insetsRegionFollowsPanelRect() {
        val spec = ImeInsetsCalculator.compute(
            windowHeight = 1000,
            panelLeft = 700,
            panelTop = 680,
            panelWidth = 600,
            panelHeight = 320,
        )
        assertEquals(1000, spec.contentTop)
        assertEquals(1000, spec.visibleTop)
        assertEquals(700, spec.regionLeft)
        assertEquals(680, spec.regionTop)
        assertEquals(1300, spec.regionRight)
        assertEquals(1000, spec.regionBottom)
    }

    @Test
    fun insetsRegionEmptyWhenPanelNotMeasured() {
        val spec = ImeInsetsCalculator.compute(1000, 0, 0, 0, 0)
        assertEquals(1000, spec.contentTop)
        assertEquals(1000, spec.visibleTop)
        assertTrue(spec.regionRight <= spec.regionLeft)
        assertTrue(spec.regionBottom <= spec.regionTop)
    }

    @Test
    fun keyboardLayoutHasFullQwertyAndRequiredKeys() {
        // 26 个字母 + Shift + Backspace + ?123 + 逗号 + 中/英 + 空格 + 句号 + 回车
        assertEquals(34, KeyboardLayout.totalKeyCount())
        assertEquals(26, KeyboardLayout.letters.size)
        val types = KeyboardLayout.rows.flatMap { it.keys }.map { it.type }.toSet()
        assertTrue(KeyType.SHIFT in types)
        assertTrue(KeyType.BACKSPACE in types)
        assertTrue(KeyType.SPACE in types)
        assertTrue(KeyType.ENTER in types)
        assertTrue(KeyType.LANGUAGE in types)
        assertTrue(KeyType.SYMBOL in types)
        // 每行（含两侧留白）总宽度单位一致，保证各键宽按比例分配
        for (row in KeyboardLayout.rows) {
            val units = row.keys.sumOf { it.weight.toDouble() }.toFloat() + row.sideInsetUnits * 2f
            assertEquals(10f, units, 0.001f)
        }
        // 底排顺序：?123 逗号 中/英 空格 句号 回车
        val bottom = KeyboardLayout.row4.keys.map { it.type }
        assertEquals(
            listOf(
                KeyType.SYMBOL,
                KeyType.CHAR,
                KeyType.LANGUAGE,
                KeyType.SPACE,
                KeyType.CHAR,
                KeyType.ENTER,
            ),
            bottom,
        )
    }
}
