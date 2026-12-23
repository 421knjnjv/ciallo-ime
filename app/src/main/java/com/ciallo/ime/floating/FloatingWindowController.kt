package com.ciallo.ime.floating

import android.view.View
import com.ciallo.ime.R

/**
 * 把纯逻辑的 [PlacementController] 绑定到透明根布局与悬浮键盘面板：
 * 负责面板测量尺寸、translationX/Y 位置、单手模式切换、拖动，以及计算触摸区矩形。
 * 本身不持有任何 InputConnection。
 */
internal class FloatingWindowController(
    private val root: FloatingRootLayout,
    private val panel: View,
    private val density: Float,
    val form: KeyboardForm,
    private val onInsetsDirty: () -> Unit,
) {
    private val placement = PlacementController(density)
    private val docked = form == KeyboardForm.PHONE_DOCKED
    private var dockedOneHand = false

    val isLayoutReady: Boolean
        get() = if (docked) panel.isLaidOut else
            placement.viewportWidth > 0 && placement.panelWidth > 0 && placement.panelHeight > 0

    val mode: WindowMode
        get() = if (!docked) placement.mode else if (dockedOneHand) WindowMode.ONE_HAND else WindowMode.NORMAL

    init {
        root.panelSizeProvider = FloatingRootLayout.PanelSizeProvider { viewportWidth, viewportHeight ->
            if (docked) {
                val bounds = DockedBounds.fit(viewportWidth, viewportHeight, density, dockedOneHand)
                panel.translationX = bounds.left.toFloat()
                panel.translationY = bounds.top.toFloat()
                val barHeight = minOf((44 * density).toInt(), bounds.height / 5)
                panel.findViewById<View>(R.id.toolbar).layoutParams.height = barHeight
                panel.findViewById<View>(R.id.candidate_scroll).layoutParams.height = barHeight
                return@PanelSizeProvider bounds.width to bounds.height
            }
            placement.setViewport(viewportWidth, viewportHeight)
            applyTransform()
            if (placement.viewportWidth > 0 && placement.panelWidth > 0 && placement.panelHeight > 0) {
                placement.panelWidth to placement.panelHeight
            } else {
                null
            }
        }
    }

    fun currentSnapshot(): PlacementSnapshot = placement.currentSnapshot()

    fun restore(snapshot: PlacementSnapshot) {
        placement.restore(snapshot)
        applyTransform()
        root.requestLayout()
        onInsetsDirty()
    }

    /** 普通 <-> 单手切换；返回切换后的模式。 */
    fun toggleOneHand(): WindowMode {
        if (docked) {
            dockedOneHand = !dockedOneHand
        } else {
            placement.toggleOneHand()
            applyTransform()
        }
        // 宽度变化需要重新测量；requestLayout 同时触发下一帧的 insets 重算。
        root.requestLayout()
        onInsetsDirty()
        return mode
    }

    /** 拖动增量（像素）；返回是否实际移动。 */
    fun dragBy(dx: Float, dy: Float): Boolean {
        val moved = placement.dragBy(dx, dy)
        if (moved) {
            applyTransform()
            onInsetsDirty()
        }
        return moved
    }

    fun resizeBy(dx: Float, dy: Float) {
        placement.resizeBy(dx, dy)
        applyTransform()
        root.requestLayout()
    }

    /**
     * 计算面板当前在 IME 窗口坐标系中的 Insets 参数。
     *
     * 使用 panel.getLocationInWindow 的结果（已包含 translationX/Y 等视图变换），
     * 保证触摸区与实际绘制位置一致；此时面板未完成布局时返回空触摸区。
     */
    fun computeInsetsSpec(windowHeight: Int): InsetsSpec {
        val loc = IntArray(2)
        panel.getLocationInWindow(loc)
        return ImeInsetsCalculator.compute(
            windowHeight = windowHeight,
            panelLeft = loc[0],
            panelTop = loc[1],
            panelWidth = panel.width,
            panelHeight = panel.height,
            docked = docked,
        )
    }

    private fun applyTransform() {
        panel.translationX = placement.x
        panel.translationY = placement.y
    }
}
