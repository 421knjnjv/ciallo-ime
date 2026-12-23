package com.ciallo.ime.keyboard

/** 键盘输入事件类型。 */
enum class KeyType { CHAR, SHIFT, BACKSPACE, SYMBOL, LANGUAGE, SPACE, PERIOD, ENTER, MORE_SYMBOLS, DIGIT_PAGE }

/**
 * 单个键定义。weight 用于行内相对宽度，所有行权重之和统一为 10。
 * 普通模式与单手模式复用同一份定义（方案 3.5）。
 */
data class KeySpec(
    val label: String,
    val type: KeyType,
    val weight: Float = 1f,
    val output: String = "",
)

data class KeyRow(
    val keys: List<KeySpec>,
    /** 行两侧额外留白，以“一个标准键宽（= 行总宽 / 10）”为单位。 */
    val sideInsetUnits: Float = 0f,
)

object KeyboardLayout {
    const val UNITS_PER_ROW = 10f

    private fun letter(c: Char, label: String = c.toString()) =
        KeySpec(label = label, type = KeyType.CHAR, output = c.toString())

    val row1 = KeyRow(
        keys = listOf('q', 'w', 'e', 'r', 't', 'y', 'u', 'i', 'o', 'p').map { letter(it, it.uppercaseChar().toString()) },
    )

    val row2 = KeyRow(
        keys = listOf('a', 's', 'd', 'f', 'g', 'h', 'j', 'k', 'l').map { letter(it, it.uppercaseChar().toString()) },
        sideInsetUnits = 0.5f,
    )

    val row3 = KeyRow(
        keys = listOf(
            KeySpec(label = "⇧", type = KeyType.SHIFT, weight = 1.5f),
        ) + listOf('z', 'x', 'c', 'v', 'b', 'n', 'm').map { letter(it, it.uppercaseChar().toString()) } + listOf(
            KeySpec(label = "⌫", type = KeyType.BACKSPACE, weight = 1.5f),
        ),
    )

    val row4 = KeyRow(
        keys = listOf(
            KeySpec(label = "?123", type = KeyType.SYMBOL, weight = 1.25f),
            KeySpec(label = "，", type = KeyType.CHAR, weight = 1f, output = "，"),
            KeySpec(label = "中/英", type = KeyType.LANGUAGE, weight = 1.25f),
            KeySpec(label = "空格", type = KeyType.SPACE, weight = 4f, output = " "),
            KeySpec(label = "。", type = KeyType.CHAR, weight = 1f, output = "。"),
            KeySpec(label = "换行", type = KeyType.ENTER, weight = 1.5f),
        ),
    )

    val rows: List<KeyRow> = listOf(row1, row2, row3, row4)

    private val moreSymbols = KeySpec("=\\<", KeyType.MORE_SYMBOLS, 1.5f)
    private val backspace = KeySpec("⌫", KeyType.BACKSPACE, 1.5f)
    private val returnToLetters = KeySpec("返回", KeyType.SYMBOL, 1.5f)
    private val symbolSpace = KeySpec("拼音", KeyType.SPACE, 4f, " ")
    private val enter = KeySpec("↵", KeyType.ENTER, 1.5f)

    val symbolRows = listOf(
        KeyRow("1234567890".map { letter(it) }),
        KeyRow("@#\$_&-+()/".map { letter(it) }),
        KeyRow(listOf(moreSymbols) + "`“”:;!?".map { letter(it) } + backspace),
        KeyRow(listOf(returnToLetters, letter(','), KeySpec("12\n34", KeyType.DIGIT_PAGE),
            symbolSpace, letter('.'), enter)),
    )

    val digitRows = listOf(
        KeyRow("123".map { letter(it).copy(weight = 2.5f) } + moreSymbols.copy(weight = 2.5f)),
        KeyRow("456".map { letter(it).copy(weight = 2.5f) } + backspace.copy(weight = 2.5f)),
        KeyRow("789".map { letter(it).copy(weight = 2.5f) } + letter('-').copy(weight = 2.5f)),
        KeyRow(listOf(returnToLetters, KeySpec("?123", KeyType.DIGIT_PAGE, 1.5f),
            letter('0').copy(weight = 2.5f), symbolSpace.copy(weight = 2f), letter('.'), enter)),
    )

    /** 26 个英文字母（小写输出）。 */
    val letters: List<Char> = listOf(
        'q', 'w', 'e', 'r', 't', 'y', 'u', 'i', 'o', 'p',
        'a', 's', 'd', 'f', 'g', 'h', 'j', 'k', 'l',
        'z', 'x', 'c', 'v', 'b', 'n', 'm',
    )
}
