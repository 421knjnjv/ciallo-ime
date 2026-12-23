package com.ciallo.ime

import com.ciallo.ime.input.PinyinEngine
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinyinEngineTest {
    private val engine = run {
        val assets = sequenceOf(File("src/main/assets"), File("app/src/main/assets")).first { it.isDirectory }
        PinyinEngine(
            assets.resolve("mandarin.tsv").readLines(),
            assets.resolve("phrases.tsv").readLines(),
            assets.resolve("predictions.tsv").readLines(),
        )
    }

    @Test fun convertsPhrasesAndWholeSentences() {
        assertEquals("你好", engine.candidates("nihao", emptySet(), true).first())
        assertEquals("今天天气很好", engine.candidates("jintiantianqihenhao", emptySet(), true).first())
        assertTrue(engine.candidates("mingtianji", emptySet(), true).contains("明天见面"))
        assertFalse(engine.candidates("mingtianji", emptySet(), false).contains("明天见面"))
        assertTrue(engine.predict("我们").contains("一起"))
    }

    @Test fun fuzzyAlternativesRespectTheirOwnSwitch() {
        val examples = listOf(
            Triple("zongguo", "中国", 0),
            Triple("ci", "吃", 1),
            Triple("si", "是", 2),
            Triple("jing", "今", 3),
            Triple("eng", "恩", 4),
            Triple("hang", "汉", 5),
        )
        examples.forEach { (code, text, index) ->
            assertTrue(code, engine.candidates(code, setOf(index), false).contains(text))
            assertFalse(code, engine.candidates(code, emptySet(), false).contains(text))
        }
    }
}
