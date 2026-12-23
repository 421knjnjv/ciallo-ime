package com.ciallo.ime

import com.ciallo.ime.input.EnglishSuggestions
import com.ciallo.ime.input.OnlineSuggestions
import com.ciallo.ime.keyboard.KeyboardLayout
import com.ciallo.ime.keyboard.KeyType
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EnglishAndSymbolTest {
    @Test fun bundledEnglishDataSupportsFrequencyCompletionAndPhrases() {
        val assets = sequenceOf(File("src/main/assets"), File("app/src/main/assets")).first { it.isDirectory }
        val frequencies = assets.resolve("english-frequencies.txt").readLines()
        assertTrue(frequencies.size > 40_000)
        assertTrue(frequencies.map { it.substringAfter(' ').toInt() }.zipWithNext().all { (a, b) -> a >= b })
        val english = EnglishSuggestions(frequencies, assets.resolve("english-predictions.tsv").readLines())
        assertEquals(listOf("help", "hello"), english.complete("hel", "").filterNot { it == "hel" }.take(2))
        assertEquals("good", english.complete("good", "").first())
        assertTrue("good morning" in english.complete("good", ""))
        assertEquals("morning", english.predict("good").first())
        assertEquals("morning", english.complete("mor", "good").first())
        assertTrue(english.complete("zzzzzz", "").isEmpty())
    }

    @Test fun networkResultsRespectTheActiveLanguage() {
        val results = listOf("Hello there", "hello语音", "helpful", "unrelated", "hel\nlo", "helpful")
        assertEquals(listOf("Hello there", "helpful"), OnlineSuggestions.matching(results.asSequence(), "hel", true))
        assertEquals(listOf("hello语音"), OnlineSuggestions.matching(results.asSequence(), "hel", false))
    }

    @Test fun symbolPagesHaveTheRequestedRowsAndControls() {
        val rows = KeyboardLayout.symbolRows
        assertEquals("1234567890", rows[0].keys.joinToString("") { it.output })
        assertEquals("@#\$_&-+()/", rows[1].keys.joinToString("") { it.output })
        assertEquals(listOf("=\\<", "`", "“", "”", ":", ";", "!", "?", "⌫"), rows[2].keys.map { it.label })
        assertEquals(listOf("返回", ",", "12\n34", "拼音", ".", "↵"), rows[3].keys.map { it.label })
        assertEquals(KeyType.DIGIT_PAGE, rows[3].keys[2].type)
        assertEquals(KeyType.DIGIT_PAGE, KeyboardLayout.digitRows[3].keys[1].type)
        (rows + KeyboardLayout.digitRows).forEach { row ->
            assertEquals(10.0, row.keys.sumOf { it.weight.toDouble() }, 0.001)
        }
    }
}
