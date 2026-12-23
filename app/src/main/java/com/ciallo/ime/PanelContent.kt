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

internal fun ClipboardManager.visibleText(): String? {
    val clip = primaryClip ?: return null
    if (clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true ||
        clip.description.extras?.getBoolean("android.content.extra.SENSITIVE") == true) return null
    return (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).text }
        .joinToString("\n").takeIf { it.isNotEmpty() }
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
        onCategory: (String) -> Unit,
        onBack: () -> Unit,
        onInsert: (String) -> Unit,
    ): ScrollView {
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(context)
        list.addView(top)
        top.addView(button("ABC", onBack))
        if (mode == Mode.CLIPBOARD) {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            var text = if (sensitive) null else clipboard.visibleText()
            val preview = TextView(context).apply {
                this.text = when {
                    sensitive -> "敏感输入，剪贴板已隐藏"
                    text == null -> "剪贴板为空、无文本或内容已隐藏"
                    else -> text?.take(300)
                }
                setPadding(context.dp(10), context.dp(8), context.dp(10), context.dp(8))
                textSize = 16f
            }
            if (!sensitive) {
                val paste = button("粘贴") { text?.let(onInsert) }.apply { isEnabled = text != null }
                top.addView(paste)
                top.addView(button("清空") {
                    clipboard.clearText()
                    text = null
                    paste.isEnabled = false
                    preview.text = "剪贴板已清空"
                })
            }
            list.addView(preview)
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

    private fun button(label: String, action: () -> Unit) = Button(context).apply {
        text = label
        isAllCaps = false
        minWidth = 0
        minimumWidth = 0
        setPadding(context.dp(5), 0, context.dp(5), 0)
        setOnClickListener { action() }
    }
}
