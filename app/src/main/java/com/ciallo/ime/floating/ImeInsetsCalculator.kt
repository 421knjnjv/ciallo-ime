package com.ciallo.ime.floating

/**
 * 由键盘面板在 IME 窗口坐标系中的矩形计算 Insets 参数（方案 3.2 第二、三步）。
 *
 * - 底部键盘从面板顶边开始占位，悬浮键盘按窗口底边计算占位；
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
        docked: Boolean = false,
    ): InsetsSpec {
        val top = windowHeight.coerceAtLeast(0)
        if (panelWidth <= 0 || panelHeight <= 0) {
            return InsetsSpec(top, top, 0, 0, 0, 0)
        }
        val occupiedTop = if (docked) panelTop.coerceIn(0, top) else top
        return InsetsSpec(
            contentTop = occupiedTop,
            visibleTop = occupiedTop,
            regionLeft = panelLeft,
            regionTop = panelTop,
            regionRight = panelLeft + panelWidth,
            regionBottom = panelTop + panelHeight,
        )
    }
}
