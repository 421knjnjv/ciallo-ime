package com.ciallo.ime.floating

import kotlin.math.roundToInt

internal enum class KeyboardForm {
    PHONE_DOCKED,
    TABLET_FLOATING;

    companion object {
        fun select(smallestWidthDp: Int, widthDp: Int): KeyboardForm {
            val width = if (smallestWidthDp > 0) smallestWidthDp else widthDp
            return if (width >= 600) TABLET_FLOATING else PHONE_DOCKED
        }
    }
}

internal data class DockedBounds(val left: Int, val top: Int, val width: Int, val height: Int) {
    companion object {
        fun fit(width: Int, height: Int, density: Float, oneHand: Boolean): DockedBounds {
            val panelWidth = if (oneHand) (width * 0.75f).roundToInt() else width
            // 横屏保留四排按键所需的高度，长屏则限制键盘继续增高。
            val panelHeight = (height * 0.40f).roundToInt()
                .coerceIn((164 * density).roundToInt(), (288 * density).roundToInt())
                .coerceAtMost(height)
            return DockedBounds(width - panelWidth, height - panelHeight, panelWidth, panelHeight)
        }
    }
}
