package com.ciallo.ime

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Paint
import android.os.Build
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

internal fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

internal fun ClipboardManager.clearText() {
    if (Build.VERSION.SDK_INT >= 28) clearPrimaryClip()
    else setPrimaryClip(ClipData.newPlainText("", ""))
}

internal class PanelContent(private val context: Context) {
    enum class Mode { KEYS, SYMBOLS, EMOJI, CLIPBOARD }

    private val symbols = linkedMapOf(
        "常用" to "， 。 、 ！ ？ ： ； …… —— · @ # % & _ + - /".split(' '),
        "中文标点" to "， 。 、 ！ ？ ： ； …… —— · 「 」 『 』 ‘ ’ “ ” 《 》 〈 〉".split(' '),
        "英文标点" to ", . ! ? : ; \" ' @ # % & * _ ~ ` / \\ | ^".split(' '),
        "数字" to ("0123456789 ０１２３４５６７８９ ①②③④⑤⑥⑦⑧⑨⑩ ¹²³⁴⁵⁶⁷⁸⁹⁰ ⅠⅡⅢⅣⅤⅥⅦⅧⅨⅩ"
            .filterNot(Char::isWhitespace).map(Char::toString)),
        "数学" to "+ − × ÷ = ≠ ≈ ≡ < > ≤ ≥ ± ∓ √ ∞ ∑ ∏ ∫ ∂ ∆ ∇ ∝ ∈ ∉ ∅ ∪ ∩ ⊆ ∀ ∃ π ∴ ∵".split(' '),
        "括号" to "( ) [ ] { } < > （ ） ［ ］ ｛ ｝ 【 】 〔 〕 〖 〗 〈 〉 《 》 「 」 『 』 « »".split(' '),
        "单位" to "℃ ℉ ° ′ ″ % ‰ ‱ μm mm cm m km ㎡ m² m³ mL L mg g kg t Hz kHz MHz W kW Pa kPa".split(' '),
        "货币" to "¥ ￥ $ ＄ € £ ₩ ₹ ₽ ₿ ₫ ฿ ₱ ₺ ₪ ₦ ¢ 元".split(' '),
        "箭头" to "← ↑ → ↓ ↔ ↕ ↖ ↗ ↘ ↙ ⇒ ⇐ ⇔ ⇧ ⇩ ↩ ↪ ↵ ⟶ ⟵ ⤴ ⤵".split(' '),
        "特殊符号" to "★ ☆ ◆ ◇ ■ □ ● ○ ◎ ▲ △ ▼ ▽ ✓ ✔ ✗ ✕ ※ § ¶ © ® ™ † ‡ ♠ ♣ ♥ ♦ ♪ ♫ ☀ ☁ ☂ ☑ ⚠ ⌘ ⌫".split(' '),
    )
    private val emoji = linkedMapOf(
        "笑脸" to listOf("😀", "😄", "😂", "🤣", "😊", "😍", "😘", "😎", "🤔", "😅", "😢", "😭", "😉", "😴", "🙄", "🥳", "😇", "🥰"),
        "手势" to listOf("👍", "👎", "👏", "🙌", "👋", "🙏", "👌", "🤝", "✌️", "💪", "👨‍👩‍👧‍👦", "👍🏽"),
        "动物" to listOf("🐶", "🐱", "🐭", "🐹", "🐰", "🦊", "🐻", "🐼", "🐨", "🐯", "🐸", "🐧"),
        "食物" to listOf("🍎", "🍌", "🍉", "🍓", "🍜", "🍚", "🍦", "🍰", "🎂", "🍕", "🍔", "☕"),
        "其他" to listOf("❤️", "💛", "💙", "💜", "💔", "🎉", "🎁", "⭐", "✨", "🔥", "🌈", "☀️", "🌙", "🚗", "✈️", "🏠"),
    )

    fun create(
        mode: Mode,
        category: String,
        recent: List<String>,
        sensitive: Boolean,
        clipboardText: String?,
        saveClipboardHistory: Boolean,
        onClearClipboardHistory: () -> Unit,
        onClearSystemClipboard: () -> Unit,
        onCategory: (String) -> Unit,
        onBack: () -> Unit,
        onInsert: (String) -> Unit,
    ): ScrollView {
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(context)
        list.addView(top)
        top.addView(button("ABC", onBack))
        if (mode == Mode.CLIPBOARD) {
            if (sensitive) {
                list.addView(clipboardLabel("敏感输入，剪贴板已隐藏"))
            } else {
                list.addView(clipboardLabel("系统剪贴板"))
                if (clipboardText != null) {
                    list.addView(clipboardEntry(clipboardText, onInsert))
                    list.addView(button("清空系统剪贴板", onClearSystemClipboard))
                } else {
                    list.addView(clipboardLabel("无可用文本"))
                }
                list.addView(clipboardLabel(if (saveClipboardHistory) "剪贴板历史" else "剪贴板历史 · 已暂停保存"))
                if (recent.isEmpty()) list.addView(clipboardLabel("暂无历史"))
                recent.forEach { list.addView(clipboardEntry(it, onInsert)) }
                if (recent.isNotEmpty()) list.addView(button("清空剪贴板历史", onClearClipboardHistory))
            }
        } else {
            val groups = if (mode == Mode.EMOJI) emoji else symbols
            val tabs = android.widget.HorizontalScrollView(context)
            val labels = LinearLayout(context)
            tabs.addView(labels)
            list.addView(tabs)
            (listOf("最近") + groups.keys).forEach { name ->
                labels.addView(button(name) { onCategory(name) }.apply { isEnabled = category != name })
            }
            val glyphs = Paint()
            val values = (if (category == "最近") recent else groups[category].orEmpty())
                .filter { mode != Mode.EMOJI || glyphs.hasGlyph(it) }
            if (values.isEmpty()) list.addView(TextView(context).apply { text = "暂无最近使用记录" })
            values.chunked(6).forEach { cells ->
                val row = LinearLayout(context)
                list.addView(row)
                cells.forEach { value ->
                    row.addView(button(value) { onInsert(value) }, LinearLayout.LayoutParams(0, context.dp(46), 1f))
                }
                repeat(6 - cells.size) {
                    row.addView(android.widget.Space(context), LinearLayout.LayoutParams(0, 1, 1f))
                }
            }
        }
        return ScrollView(context).apply { addView(list) }
    }

    private fun clipboardLabel(label: String) = TextView(context).apply {
        text = label
        setPadding(context.dp(10), context.dp(6), context.dp(10), context.dp(6))
    }

    private fun clipboardEntry(value: String, onInsert: (String) -> Unit) = clipboardLabel(
        if (value.length <= 180) value else value.take(180).trimEnd { it.isHighSurrogate() } + "…",
    ).apply {
        textSize = 16f
        minHeight = context.dp(44)
        maxLines = 3
        ellipsize = android.text.TextUtils.TruncateAt.END
        gravity = android.view.Gravity.CENTER_VERTICAL
        val background = android.util.TypedValue()
        if (context.theme.resolveAttribute(android.R.attr.selectableItemBackground, background, true)) {
            setBackgroundResource(background.resourceId)
        }
        setOnClickListener { onInsert(value) }
    }

    private fun button(label: String, action: () -> Unit) = Button(context).apply {
        text = label
        isAllCaps = false
        minWidth = 0
        minimumWidth = 0
        setPadding(context.dp(5), 0, context.dp(5), 0)
        setOnClickListener { action() }
    }
}
