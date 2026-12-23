package com.ciallo.ime.floating

import kotlin.math.min
import kotlin.math.roundToInt

/** 悬浮键盘的窗口模式（方案 3.5 / 7.1）。 */
enum class WindowMode { NORMAL, ONE_HAND }

/** 单手模式下键盘靠向哪一侧。 */
enum class OneHandSide { LEFT, RIGHT }

/** 可持久化的窗口位置/尺寸快照，位置使用归一化坐标（0..1）。 */
data class PlacementSnapshot(
    val normalWidthDp: Float,
    val normalHeightDp: Float,
    val normalPosX: Float,
    val normalPosY: Float,
    val oneHandSide: OneHandSide,
    val oneHandScale: Float,
    val oneHandPosX: Float,
    val oneHandPosY: Float,
    val windowMode: WindowMode,
    /** 是否已经记录过单手模式位置；为 false 时首次进入单手模式保留当前纵向位置并靠边。 */
    val oneHandPlacementSaved: Boolean = false,
) {
    companion object {
        fun default(): PlacementSnapshot = PlacementSnapshot(
            normalWidthDp = 600f,
            normalHeightDp = 320f,
            normalPosX = 0.5f,
            normalPosY = 1f,
            oneHandSide = OneHandSide.RIGHT,
            oneHandScale = 0.75f,
            oneHandPosX = 1f,
            oneHandPosY = 1f,
            windowMode = WindowMode.NORMAL,
        )
    }
}

/** 尺寸与约束参数，全部以 dp / 比例表示，不写死物理像素。 */
data class PlacementConfig(
    val normalWidthFraction: Float = 0.55f,
    val oneHandScale: Float = 0.75f,
    val edgeMarginDp: Float = 12f,
    val minWidthDp: Float = 280f,
    val minHeightDp: Float = 272f,
    val defaultPlacement: PlacementSnapshot = PlacementSnapshot.default(),
) {
    companion object {
        private const val PHONE_LANDSCAPE_CHROME_HEIGHT_DP =
            PHONE_LANDSCAPE_DRAG_HEIGHT_DP + TOP_BAR_HEIGHT_DP + PHONE_LANDSCAPE_RESIZE_HEIGHT_DP

        internal val phoneLandscape = PlacementConfig(
            normalWidthFraction = 0.67f,
            edgeMarginDp = 0f,
            minHeightDp = (PHONE_LANDSCAPE_CHROME_HEIGHT_DP + KEY_ROW_COUNT * 34).toFloat(),
            defaultPlacement = PlacementSnapshot.default().copy(
                normalWidthDp = 0f, // 0 表示按可用宽度比例计算。
                normalHeightDp = (PHONE_LANDSCAPE_CHROME_HEIGHT_DP + KEY_ROW_COUNT * 38).toFloat(),
                normalPosX = 1f,
            ),
        )
    }
}

/**
 * 悬浮键盘位置/尺寸/模式的纯逻辑控制器。
 *
 * 不依赖 Android Framework 类，便于在 JVM 单元测试中验证归一化坐标、
 * 边界约束以及单手模式切换与恢复。
 */
class PlacementController(
    private val density: Float,
    private val config: PlacementConfig = PlacementConfig(),
) {
    var viewportWidth: Int = 0
        private set
    var viewportHeight: Int = 0
        private set
    var snapshot: PlacementSnapshot = config.defaultPlacement
        private set
    var panelWidth: Int = 0
        private set
    var panelHeight: Int = 0
        private set
    var x: Float = 0f
        private set
    var y: Float = 0f
        private set

    val mode: WindowMode get() = snapshot.windowMode
    val oneHandSide: OneHandSide get() = snapshot.oneHandSide

    fun restore(newSnapshot: PlacementSnapshot) {
        snapshot = clampSnapshot(newSnapshot)
        updatePanelSize()
        applyStoredPosition()
    }

    fun setViewport(width: Int, height: Int) {
        val w = width.coerceAtLeast(0)
        val h = height.coerceAtLeast(0)
        if (w == viewportWidth && h == viewportHeight) return
        viewportWidth = w
        viewportHeight = h
        updatePanelSize()
        applyStoredPosition()
    }

    /**
     * 普通模式 <-> 单手模式切换。
     * 进入单手：宽度约为普通宽度的 75%，靠向 oneHandSide（默认右侧），保留纵向位置；
     * 离开单手：恢复普通模式保存的位置与尺寸。
     */
    fun toggleOneHand() {
        if (viewportWidth <= 0 || viewportHeight <= 0) {
            snapshot = snapshot.copy(
                windowMode = if (mode == WindowMode.NORMAL) WindowMode.ONE_HAND else WindowMode.NORMAL,
            )
            return
        }
        writeCurrentPositionToSnapshot()
        if (mode == WindowMode.NORMAL) {
            if (snapshot.oneHandPlacementSaved) {
                // 再次进入：恢复上次单手模式下拖动到的位置。
                snapshot = snapshot.copy(windowMode = WindowMode.ONE_HAND)
                updatePanelSize()
                applyStoredPosition()
            } else {
                // 首次进入：约 75% 宽，靠向默认侧（右侧），保留当前纵向位置。
                val oldY = y
                snapshot = snapshot.copy(windowMode = WindowMode.ONE_HAND)
                updatePanelSize()
                val margin = dp(config.edgeMarginDp)
                val targetX = if (snapshot.oneHandSide == OneHandSide.RIGHT) {
                    viewportWidth - panelWidth - margin
                } else {
                    margin
                }
                x = clampX(targetX)
                y = clampY(oldY)
                snapshot = snapshot.copy(oneHandPlacementSaved = true)
                writeCurrentPositionToSnapshot()
            }
        } else {
            snapshot = snapshot.copy(windowMode = WindowMode.NORMAL)
            updatePanelSize()
            applyStoredPosition()
        }
    }

    /** 拖动增量（像素）。返回位置是否发生变化。 */
    fun dragBy(dx: Float, dy: Float): Boolean {
        if (panelWidth <= 0 || panelHeight <= 0) return false
        val nx = clampX(x + dx)
        val ny = clampY(y + dy)
        val moved = nx != x || ny != y
        x = nx
        y = ny
        writeCurrentPositionToSnapshot()
        return moved
    }

    fun resizeBy(dx: Float, dy: Float) {
        if (viewportWidth <= 0 || viewportHeight <= 0) return
        val scale = if (mode == WindowMode.ONE_HAND) snapshot.oneHandScale else 1f
        val maxWidth = (viewportWidth - 2 * dp(config.edgeMarginDp)).coerceAtLeast(1f)
        val width = ((panelWidth + dx) / scale).coerceIn(min(dp(config.minWidthDp), maxWidth), maxWidth)
        val height = (panelHeight + dy).coerceIn(min(dp(config.minHeightDp), viewportHeight.toFloat()), viewportHeight.toFloat())
        snapshot = snapshot.copy(normalWidthDp = width / density, normalHeightDp = height / density)
        updatePanelSize()
        x = clampX(x)
        y = clampY(y)
        writeCurrentPositionToSnapshot()
    }

    /** 当前完整快照（包含两种模式各自的位置与模式标识）。 */
    fun currentSnapshot(): PlacementSnapshot = snapshot

    private fun updatePanelSize() {
        if (viewportWidth <= 0 || viewportHeight <= 0) {
            panelWidth = 0
            panelHeight = 0
            return
        }
        val margin = dp(config.edgeMarginDp)
        val availW = (viewportWidth - 2f * margin).coerceAtLeast(1f)
        val widthByViewport = viewportWidth * config.normalWidthFraction
        val desiredNormal = when (snapshot.normalWidthDp) {
            0f -> widthByViewport
            config.defaultPlacement.normalWidthDp -> min(widthByViewport, dp(snapshot.normalWidthDp))
            else -> dp(snapshot.normalWidthDp)
        }
        var w = desiredNormal.coerceIn(min(dp(config.minWidthDp), availW), availW)
        if (mode == WindowMode.ONE_HAND) {
            w *= snapshot.oneHandScale
        }
        val h = dp(snapshot.normalHeightDp).coerceIn(
            min(dp(config.minHeightDp), viewportHeight.toFloat()).coerceAtLeast(1f),
            viewportHeight.toFloat(),
        )
        panelWidth = w.roundToInt().coerceAtLeast(1)
        panelHeight = h.roundToInt().coerceAtLeast(1)
    }

    private fun applyStoredPosition() {
        if (viewportWidth <= 0 || viewportHeight <= 0 || panelWidth <= 0 || panelHeight <= 0) {
            x = 0f
            y = 0f
            return
        }
        val nx = if (mode == WindowMode.NORMAL) snapshot.normalPosX else snapshot.oneHandPosX
        val ny = if (mode == WindowMode.NORMAL) snapshot.normalPosY else snapshot.oneHandPosY
        x = clampX(nx * spanX())
        y = clampY(ny * spanY())
    }

    private fun writeCurrentPositionToSnapshot() {
        val nx = currentNormalizedX()
        val ny = currentNormalizedY()
        snapshot = if (mode == WindowMode.NORMAL) {
            snapshot.copy(normalPosX = nx, normalPosY = ny)
        } else {
            snapshot.copy(
                oneHandPlacementSaved = true,
                oneHandPosX = nx,
                oneHandPosY = ny,
                oneHandSide = if (viewportWidth > 0 && x + panelWidth / 2f < viewportWidth / 2f) {
                    OneHandSide.LEFT
                } else {
                    OneHandSide.RIGHT
                },
            )
        }
    }

    private fun currentNormalizedX(): Float {
        val span = spanX()
        return if (span > 0f) (x / span).coerceIn(0f, 1f) else 0f
    }

    private fun currentNormalizedY(): Float {
        val span = spanY()
        return if (span > 0f) (y / span).coerceIn(0f, 1f) else 0f
    }

    private fun spanX(): Float = (viewportWidth - panelWidth).coerceAtLeast(0).toFloat()

    private fun spanY(): Float = (viewportHeight - panelHeight).coerceAtLeast(0).toFloat()

    private fun clampX(value: Float): Float =
        value.coerceIn(0f, (viewportWidth - panelWidth).coerceAtLeast(0).toFloat())

    private fun clampY(value: Float): Float =
        value.coerceIn(0f, (viewportHeight - panelHeight).coerceAtLeast(0).toFloat())

    private fun dp(value: Float): Float = value * density

    private fun clampSnapshot(s: PlacementSnapshot): PlacementSnapshot = s.copy(
        normalWidthDp = if (s.normalWidthDp == 0f) 0f else s.normalWidthDp.coerceIn(config.minWidthDp, 1200f),
        normalHeightDp = s.normalHeightDp.coerceIn(config.minHeightDp, 900f),
        normalPosX = s.normalPosX.coerceIn(0f, 1f),
        normalPosY = s.normalPosY.coerceIn(0f, 1f),
        oneHandScale = s.oneHandScale.coerceIn(0.6f, 0.9f),
        oneHandPosX = s.oneHandPosX.coerceIn(0f, 1f),
        oneHandPosY = s.oneHandPosY.coerceIn(0f, 1f),
    )
}
