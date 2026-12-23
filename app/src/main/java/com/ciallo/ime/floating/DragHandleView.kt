package com.ciallo.ime.floating

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration

/**
 * 顶部拖动把手（方案 3.3）。
 *
 * - 可见图形是居中的短横线，但整个视图都是命中区域（默认 32dp 高）；
 * - 超过 touchSlop 才进入拖动；
 * - 每帧通过 Choreographer 合并位移增量，避免一次 MOVE 多次更新。
 */
class DragHandleView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    interface Listener {
        fun onDragStart()
        fun onDragBy(dx: Float, dy: Float)
        fun onDragEnd()
    }

    var listener: Listener? = null

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF9CA3AF.toInt()
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 4f * density
    }

    private var activePointerId = -1
    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var dragging = false
    private var pendingDx = 0f
    private var pendingDy = 0f
    private var frameScheduled = false

    private val frameCallback = Choreographer.FrameCallback {
        frameScheduled = false
        flushPending()
    }

    init {
        isClickable = true
        isFocusable = false
        if (contentDescription == null) contentDescription = context.getString(com.ciallo.ime.R.string.drag_handle)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (id == com.ciallo.ime.R.id.resize_handle) {
            val right = width / 2f + 9 * density
            val bottom = height / 2f + 9 * density
            for (length in 4..18 step 7) {
                val offset = length * density
                canvas.drawLine(right - offset, bottom, right, bottom - offset, linePaint)
            }
            return
        }
        val lineWidth = 48f * density
        val cy = height / 2f
        canvas.drawLine((width - lineWidth) / 2f, cy, (width + lineWidth) / 2f, cy, linePaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                downRawX = event.rawX
                downRawY = event.rawY
                lastRawX = downRawX
                lastRawY = downRawY
                dragging = false
                pendingDx = 0f
                pendingDy = 0f
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.findPointerIndex(activePointerId) != 0) return true
                // 使用 raw 坐标，避免面板位移后局部坐标漂移。
                val rawX = event.rawX
                val rawY = event.rawY
                if (!dragging) {
                    val dx = rawX - downRawX
                    val dy = rawY - downRawY
                    if (dx * dx + dy * dy > touchSlop * touchSlop) {
                        dragging = true
                        lastRawX = rawX
                        lastRawY = rawY
                        listener?.onDragStart()
                        pendingDx = dx
                        pendingDy = dy
                        scheduleFrame()
                    }
                } else {
                    pendingDx += rawX - lastRawX
                    pendingDy += rawY - lastRawY
                    lastRawX = rawX
                    lastRawY = rawY
                    if (pendingDx != 0f || pendingDy != 0f) {
                        scheduleFrame()
                    }
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) == activePointerId) {
                    flushPending()
                    if (dragging) listener?.onDragEnd()
                    reset()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    flushPending()
                    listener?.onDragEnd()
                } else {
                    performClick()
                }
                reset()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    // 取消时不再移动，但仍通知控制器结束拖动状态。
                    pendingDx = 0f
                    pendingDy = 0f
                    listener?.onDragEnd()
                }
                reset()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun scheduleFrame() {
        if (!frameScheduled) {
            frameScheduled = true
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    private fun flushPending() {
        if (pendingDx != 0f || pendingDy != 0f) {
            val dx = pendingDx
            val dy = pendingDy
            pendingDx = 0f
            pendingDy = 0f
            listener?.onDragBy(dx, dy)
        }
    }

    private fun reset() {
        activePointerId = -1
        dragging = false
        pendingDx = 0f
        pendingDy = 0f
        if (frameScheduled) {
            Choreographer.getInstance().removeFrameCallback(frameCallback)
            frameScheduled = false
        }
    }

    override fun onDetachedFromWindow() {
        reset()
        super.onDetachedFromWindow()
    }
}
