package com.ciallo.ime.input

internal class EnglishSuggestions(frequencies: List<String>, phrases: List<String>) {
    private val words = frequencies.map { it.substringBefore(' ') }
    private val vocabulary = words.toHashSet()
    private val nextWords = phrases.associate { line ->
        line.substringBefore('\t') to line.substringAfter('\t').split(' ')
    }

    fun complete(prefix: String, previous: String): List<String> {
        if (prefix.length > 32) return emptyList()
        val exact = if (prefix in vocabulary || prefix.length == 1) listOf(prefix) else emptyList()
        val contextual = nextWords[previous].orEmpty().filter { it.startsWith(prefix) }
        val common = words.asSequence().filter { it.startsWith(prefix) }.take(10).toList()
        val phrases = nextWords[prefix].orEmpty().take(3).map { "$prefix $it" }
        val preferred = if (prefix.length > 1) contextual + exact else exact + contextual
        return (preferred + common.take(2) + phrases + common).distinct().take(10)
    }

    fun predict(previous: String): List<String> =
        nextWords[previous] ?: listOf("and", "is", "to", "the")
}
