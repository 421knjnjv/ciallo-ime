package com.ciallo.ime.floating

import kotlin.math.roundToInt

internal enum class KeyboardForm {
    PHONE_DOCKED,
    PHONE_FLOATING,
    TABLET_FLOATING;

    val allowsOneHand: Boolean get() = this != PHONE_DOCKED

    companion object {
        fun select(smallestWidthDp: Int, fallbackSmallestWidthDp: Int, landscape: Boolean): KeyboardForm {
            val width = if (smallestWidthDp > 0) smallestWidthDp else fallbackSmallestWidthDp
            return when {
                width >= 600 -> TABLET_FLOATING
                landscape -> PHONE_FLOATING
                else -> PHONE_DOCKED
            }
        }
    }
}

internal const val TOP_BAR_HEIGHT_DP = 44
internal const val KEY_ROW_COUNT = 4

internal data class DockedBounds(val top: Int, val width: Int, val height: Int) {
    companion object {
        fun fit(width: Int, height: Int, density: Float): DockedBounds {
            val panelHeight = ((TOP_BAR_HEIGHT_DP + KEY_ROW_COUNT * 50) * density)
                .roundToInt().coerceAtMost(height)
            return DockedBounds(height - panelHeight, width, panelHeight)
        }
    }
}
