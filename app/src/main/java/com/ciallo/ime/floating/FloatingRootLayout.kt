package com.ciallo.ime.floating

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout

/**
 * 透明根布局：始终占满 IME 窗口提供的整个可用区域，作为悬浮面板的定位参照。
 *
 * Android 的默认测量可能按内容收缩（wrap_content），这里强制使用父级给出的可用宽高，
 * 并通过 [panelSizeProvider] 让控制器在测量阶段决定悬浮面板的像素尺寸，
 * 避免在布局过程中修改 LayoutParams 触发二次布局。
 */
class FloatingRootLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    fun interface PanelSizeProvider {
        /** 返回面板应占的 (宽, 高) 像素；返回 null 时退回父级可用空间。 */
        fun onPanelMeasure(viewportWidth: Int, viewportHeight: Int): Pair<Int, Int>?
    }

    internal var keyboardForm = KeyboardForm.TABLET_FLOATING

    var panelSizeProvider: PanelSizeProvider? = null

    init {
        // 把状态栏/导航栏/刘海等系统栏区域留给系统，悬浮面板只在安全可用区域内移动与布局。
        addOnAttachStateChangeListener(object : OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                requestApplyInsets()
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        })
    }

    @Suppress("DEPRECATION")
    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        var left = insets.systemWindowInsetLeft
        var top = insets.systemWindowInsetTop
        var right = insets.systemWindowInsetRight
        var bottom = insets.systemWindowInsetBottom
        if (keyboardForm != KeyboardForm.TABLET_FLOATING && android.os.Build.VERSION.SDK_INT >= 28) {
            insets.displayCutout?.let {
                left = maxOf(left, it.safeInsetLeft)
                top = maxOf(top, it.safeInsetTop)
                right = maxOf(right, it.safeInsetRight)
                bottom = maxOf(bottom, it.safeInsetBottom)
            }
        }
        if (paddingLeft != left || paddingTop != top || paddingRight != right || paddingBottom != bottom) {
            setPadding(left, top, right, bottom)
            requestLayout()
        }
        return super.onApplyWindowInsets(insets)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val heightMode = MeasureSpec.getMode(heightMeasureSpec)
        if (widthMode == MeasureSpec.UNSPECIFIED || heightMode == MeasureSpec.UNSPECIFIED) {
            setMeasuredDimension(
                MeasureSpec.getSize(widthMeasureSpec),
                MeasureSpec.getSize(heightMeasureSpec),
            )
            return
        }
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
        val contentWidth = (width - paddingLeft - paddingRight).coerceAtLeast(0)
        val contentHeight = (height - paddingTop - paddingBottom).coerceAtLeast(0)

        val provider = panelSizeProvider
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            val custom = provider?.onPanelMeasure(contentWidth, contentHeight)
            if (custom != null && custom.first > 0 && custom.second > 0) {
                child.measure(
                    MeasureSpec.makeMeasureSpec(custom.first, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(custom.second, MeasureSpec.EXACTLY),
                )
            } else {
                val lp = child.layoutParams
                val cw = if (lp.width > 0) lp.width else contentWidth
                val ch = if (lp.height > 0) lp.height else contentHeight
                child.measure(
                    MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY),
                )
            }
        }
    }
}
