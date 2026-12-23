package com.ciallo.ime.floating

/**
 * 由键盘面板在 IME 窗口坐标系中的矩形计算 Insets 参数（方案 3.2 第二、三步）。
 *
 * - contentTopInsets / visibleTopInsets 设为 IME 窗口底边（窗口高度），使目标应用
 *   得到的 IME 占位高度趋近于 0，不被顶起；
 * - 可触摸区域仅包含键盘面板当前所在矩形，其余透明区域触摸透传给宿主应用。
 */
data class InsetsSpec(
    val contentTop: Int,
    val visibleTop: Int,
    val regionLeft: Int,
    val regionTop: Int,
    val regionRight: Int,
    val regionBottom: Int,
)

object ImeInsetsCalculator {
    fun compute(
        windowHeight: Int,
        panelLeft: Int,
        panelTop: Int,
        panelWidth: Int,
        panelHeight: Int,
    ): InsetsSpec {
        val top = windowHeight.coerceAtLeast(0)
        if (panelWidth <= 0 || panelHeight <= 0) {
            return InsetsSpec(top, top, 0, 0, 0, 0)
        }
        return InsetsSpec(
            contentTop = top,
            visibleTop = top,
            regionLeft = panelLeft,
            regionTop = panelTop,
            regionRight = panelLeft + panelWidth,
            regionBottom = panelTop + panelHeight,
        )
    }
}
