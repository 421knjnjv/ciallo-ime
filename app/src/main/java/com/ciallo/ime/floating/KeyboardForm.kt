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
internal const val PHONE_LANDSCAPE_DRAG_HEIGHT_DP = 20
internal const val PHONE_LANDSCAPE_RESIZE_HEIGHT_DP = 24

internal data class DockedBounds(
    val top: Int,
    val width: Int,
    val height: Int,
    val bottomPadding: Int,
) {
    companion object {
        fun fit(width: Int, height: Int, density: Float): DockedBounds {
            val contentHeight = ((TOP_BAR_HEIGHT_DP + KEY_ROW_COUNT * 43) * density)
                .roundToInt().coerceAtMost(height)
            val bottomPadding = (16 * density).roundToInt().coerceAtMost(height - contentHeight)
            val panelHeight = contentHeight + bottomPadding
            return DockedBounds(height - panelHeight, width, panelHeight, bottomPadding)
        }
    }
}
