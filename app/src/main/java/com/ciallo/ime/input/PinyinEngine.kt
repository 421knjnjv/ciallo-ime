package com.ciallo.ime.input

class PinyinEngine(
    readings: List<String>,
    phraseRows: List<String>,
    predictionRows: List<String>,
) {
    private data class Word(val code: String, val text: String, val weight: Int)
    private data class Match(val text: String, val score: Int)
    private val frequent = "的一是在不了有和人这中大为上个国我你他她它们好要会能就来去到说也很还对和以可时出看着想做知道过得给把让用吗呢啊吧什怎哪多天明今新先没开关日月年周万小少长发家工学见里回吃喝谢再请问行重乐都和爱同下前后东西南北中文输入键盘汉航杭英应迎深身生真正重成风封峰分饮音因"
    private val characters = readings.mapNotNull { row ->
        val fields = row.split('\t', limit = 2)
        if (fields.size != 2 || row.startsWith('#')) return@mapNotNull null
        val text = fields[1]
        val values = generateSequence(0) { offset ->
            (offset + Character.charCount(text.codePointAt(offset))).takeIf { it < text.length }
        }.map { String(Character.toChars(text.codePointAt(it))) }.toList()
        fields[0] to values.sortedBy { frequent.indexOf(it).takeIf { index -> index >= 0 } ?: Int.MAX_VALUE }
    }.toMap()
    private val phrases = phraseRows.mapNotNull { row ->
        val parts = row.split('\t', limit = 2)
        if (parts.size == 2) Word(parts[0].replace(" ", ""), parts[1], 20 + parts[0].count { it == ' ' } * 6)
        else null
    }
    private val exact = (phrases + characters.flatMap { (code, values) ->
        values.take(90).mapIndexed { index, text -> Word(code, text, 9 - index.coerceAtMost(12)) }
    }).groupBy { it.code }
    private val prefix = buildMap<String, List<Word>> {
        val buckets = mutableMapOf<String, MutableList<Word>>()
        for (word in phrases) for (length in 2 until word.code.length) {
            buckets.getOrPut(word.code.take(length), ::mutableListOf).add(word)
        }
        putAll(buckets)
    }
    private val predictions = predictionRows.mapNotNull {
        val parts = it.split('\t', limit = 2)
        if (parts.size == 2) parts[0] to parts[1] else null
    }.groupBy({ it.first }, { it.second })

    fun predict(previous: String): List<String> = predictions[previous].orEmpty()

    fun completePhrases(code: String, fuzzy: Set<Int>): List<String> =
        variants(code, fuzzy).keys.asSequence()
            .flatMap { prefix[it].orEmpty() }.map { it.text }.distinct().take(6).toList()

    fun candidates(code: String, fuzzy: Set<Int>, completion: Boolean): List<String> {
        if (code.isEmpty()) return emptyList()
        val results = mutableListOf<Match>()
        val best = arrayOfNulls<Match>(code.length + 1)
        best[0] = Match("", 0)
        for (start in code.indices) {
            val head = best[start] ?: continue
            for (end in start + 1..minOf(start + 32, code.length)) {
                val part = code.substring(start, end)
                for ((variant, penalty) in variants(part, fuzzy)) {
                    val words = exact[variant] ?: continue
                    for (word in if (start == 0 && end == code.length) words else words.take(2)) {
                        val match = Match(head.text + word.text, head.score + word.weight - penalty - 10)
                        if (end == code.length) results += match
                        if (match.score > (best[end]?.score ?: Int.MIN_VALUE)) best[end] = match
                    }
                }
            }
        }
        if (completion) {
            for ((variant, penalty) in variants(code, fuzzy)) {
                prefix[variant].orEmpty().forEach { results += Match(it.text, -15 - penalty) }
            }
            characters.entries.asSequence().filter { it.key.startsWith(code) && it.key != code }
                .take(12).forEach { (_, values) -> values.take(3).forEach { results += Match(it, -30) } }
        }
        return results.sortedByDescending { it.score }.map { it.text }.distinct().take(64)
    }

    private fun variants(code: String, enabled: Set<Int>): Map<String, Int> {
        val choices = linkedMapOf(code to 0)
        for ((index, pair) in fuzzyPairs.withIndex()) {
            if (index !in enabled) continue
            val (short, long) = pair
            for ((value, score) in choices.toList()) {
                val start = index < 3
                val alternate = when {
                    start && value.startsWith(long) -> short + value.drop(long.length)
                    start && value.startsWith(short) -> long + value.drop(short.length)
                    !start && value.endsWith(long) -> value.dropLast(long.length) + short
                    !start && value.endsWith(short) -> value.dropLast(short.length) + long
                    else -> continue
                }
                choices.putIfAbsent(alternate, score + 8)
            }
        }
        return choices
    }

    companion object {
        val fuzzyPairs = listOf("z" to "zh", "c" to "ch", "s" to "sh", "in" to "ing", "en" to "eng", "an" to "ang")
    }
}
