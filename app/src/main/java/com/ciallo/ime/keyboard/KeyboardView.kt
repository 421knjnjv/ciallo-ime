package com.ciallo.ime.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.ciallo.ime.floating.KeyboardForm
import kotlin.math.min

/**
 * 自绘键盘视图（原生 View + Canvas，方案 8.2）。
 */
class KeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    interface KeyListener {
        fun onKeyPressed(key: KeySpec)
    }

    var keyListener: KeyListener? = null

    var shiftLocked: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var english = false
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val scaledDensity = resources.displayMetrics.density * resources.configuration.fontScale

    private val keyBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val specialKeyBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE5E7EB.toInt() }
    private val pressedKeyBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFBFD4FF.toInt() }
    private val activeKeyBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF93C5FD.toInt() }
    var translucentKeys: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            keyBgPaint.alpha = if (value) 178 else 255
            specialKeyBgPaint.alpha = if (value) 166 else 255
            pressedKeyBgPaint.alpha = if (value) 224 else 255
            activeKeyBgPaint.alpha = if (value) 204 else 255
            invalidate()
        }

    internal var form = KeyboardForm.TABLET_FLOATING

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        color = 0xFFD0D5DD.toInt()
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF111827.toInt()
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT
    }

    private class LaidOutKey(
        val spec: KeySpec,
        val slot: RectF,
        val rect: RectF,
    )

    private val laidOutKeys = mutableListOf<LaidOutKey>()
    var rows: List<KeyRow> = KeyboardLayout.rows
        set(value) {
            if (field === value) return
            cancelGesture()
            field = value
            layoutKeys(width, height)
            invalidate()
        }
    private val cornerRadius = 6f * density
    private val rowGap = 4f * density
    private val keyGap = 4f * density

    private var pressedKey: LaidOutKey? = null
    private var activePointerId = -1
    private var repeated = false
    private val repeatDelete = object : Runnable {
        override fun run() {
            if (pressedKey?.spec?.type != KeyType.BACKSPACE || !isShown) return
            repeated = true
            pressedKey?.spec?.let(::dispatchKey)
            postDelayed(this, 65)
        }
    }

    fun cancelGesture() {
        removeCallbacks(repeatDelete)
        pressedKey = null
        activePointerId = -1
        invalidate()
    }

    override fun onDetachedFromWindow() {
        cancelGesture()
        super.onDetachedFromWindow()
    }

    init {
        isClickable = true
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        contentDescription = "Ciallo 键盘"
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutKeys(w, h)
    }

    private fun layoutKeys(width: Int, height: Int) {
        laidOutKeys.clear()
        if (width <= 0 || height <= 0) return
        val rowCount = rows.size
        val rowHeight = height.toFloat() / rowCount
        val verticalInset = min(rowGap / 2f, rowHeight / 4f)
        val horizontalGap = if (form == KeyboardForm.PHONE_DOCKED) 2f * density else keyGap
        rows.forEachIndexed { rowIndex, row ->
            val top = rowIndex * rowHeight
            val bottom = (rowIndex + 1) * rowHeight
            val units = row.keys.sumOf { it.weight.toDouble() }.toFloat() + 2 * row.sideInsetUnits
            val unitWidth = width / units
            val sideInset = row.sideInsetUnits * unitWidth
            var left = sideInset
            row.keys.forEach { key ->
                val slotLeft = left
                val slotRight = left + key.weight * unitWidth
                val keyRect = RectF(
                    slotLeft + horizontalGap / 2f,
                    top + verticalInset,
                    slotRight - horizontalGap / 2f,
                    bottom - verticalInset,
                )
                laidOutKeys += LaidOutKey(key, RectF(slotLeft, top, slotRight, bottom), keyRect)
                left = slotRight
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val maxTextSize = if (form == KeyboardForm.PHONE_DOCKED) 19f else 20f
        val heightRatio = if (form == KeyboardForm.TABLET_FLOATING) 0.42f else 0.48f
        val textSize = min(maxTextSize * scaledDensity, laidOutKeys.firstOrNull()?.rect?.height()?.times(heightRatio) ?: 0f)
        val size = textSize.coerceAtLeast(8f * scaledDensity)

        for (lk in laidOutKeys) {
            val isSpecial = lk.spec.type != KeyType.CHAR
            val bgPaint = when {
                lk === pressedKey -> pressedKeyBgPaint
                lk.spec.type == KeyType.SHIFT && shiftLocked -> activeKeyBgPaint
                lk.spec.type == KeyType.LANGUAGE && english -> activeKeyBgPaint
                isSpecial -> specialKeyBgPaint
                else -> keyBgPaint
            }
            canvas.drawRoundRect(lk.rect, cornerRadius, cornerRadius, bgPaint)
            canvas.drawRoundRect(lk.rect, cornerRadius, cornerRadius, strokePaint)

            val label = when {
                lk.spec.type == KeyType.SPACE && rows !== KeyboardLayout.rows -> if (english) "English" else "拼音"
                lk.spec.output == "，" && (english || shiftLocked) -> ","
                lk.spec.output == "。" && (english || shiftLocked) -> "."
                lk.spec.output.singleOrNull()?.let { it in 'a'..'z' } == true ->
                    if (shiftLocked) lk.spec.output.uppercase() else lk.spec.output
                else -> lk.spec.label
            }
            val lines = label.split('\n')
            textPaint.textSize = when {
                lines.size > 1 -> size * 0.68f
                label.length > 1 -> min(size, 15f * scaledDensity)
                else -> size
            }
            val maxWidth = (lk.rect.width() - 2 * density).coerceAtLeast(0f)
            val labelWidth = lines.maxOf { textPaint.measureText(it) }
            val labelHeight = textPaint.fontSpacing * lines.size
            val scale = minOf(1f, maxWidth / labelWidth, lk.rect.height() / labelHeight)
            textPaint.textSize *= scale
            val fm = textPaint.fontMetrics
            val lineHeight = fm.descent - fm.ascent
            val baseline = lk.rect.centerY() - (fm.ascent + fm.descent + (lines.size - 1) * lineHeight) / 2f
            lines.forEachIndexed { index, line ->
                canvas.drawText(line, lk.rect.centerX(), baseline + index * lineHeight, textPaint)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                pressedKey = findKey(event.x, event.y)
                repeated = false
                if (pressedKey?.spec?.type == KeyType.BACKSPACE) postDelayed(repeatDelete, 400)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(activePointerId)
                if (index >= 0) {
                    val next = findKey(event.getX(index), event.getY(index))
                    if (next !== pressedKey) {
                        removeCallbacks(repeatDelete)
                        pressedKey = next
                        invalidate()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val index = event.findPointerIndex(activePointerId)
                val upX = if (index >= 0) event.getX(index) else event.x
                val upY = if (index >= 0) event.getY(index) else event.y
                val key = pressedKey
                val target = findKey(upX, upY)
                cancelGesture()
                if (!repeated && key != null && key === target) {
                    performClick()
                    dispatchKey(key.spec)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                cancelGesture()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun findKey(x: Float, y: Float): LaidOutKey? {
        // 命中判定使用含间隙的 slot，避免按键之间出现死区。
        return laidOutKeys.firstOrNull { it.slot.contains(x, y) }
    }

    private fun dispatchKey(spec: KeySpec) {
        keyListener?.onKeyPressed(spec)
    }

    /** 供测试或外部查询当前按键数。 */
    fun keyCount(): Int = laidOutKeys.size

}

/** 计算按键数量（供单元测试校验布局定义）。 */
fun KeyboardLayout.totalKeyCount(): Int = rows.sumOf { it.keys.size }
