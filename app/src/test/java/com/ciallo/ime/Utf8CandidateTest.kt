package com.ciallo.ime

import com.ciallo.ime.input.OnlineSuggestions
import com.ciallo.ime.input.PinyinEngine
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Utf8CandidateTest {
    private val assets = sequenceOf(File("src/main/assets"), File("app/src/main/assets"))
        .first { it.isDirectory }

    private fun readUtf8(name: String): String =
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(assets.resolve(name).readBytes())).toString()

    @Test fun dictionaryAssetsAreStrictUtf8AndCommonPhrasesSurviveParsing() {
        val readings = readUtf8("mandarin.tsv")
        val phrases = readUtf8("phrases.tsv")
        val predictions = readUtf8("predictions.tsv")
        val essay = readUtf8("essay-predictions.tsv")
        for (name in listOf("rime/luna_pinyin.dict.yaml", "rime/essay.txt")) {
            val source = readUtf8(name)
            assertFalse(name, '\uFFFD' in source || '\u0000' in source)
        }
        val engine = PinyinEngine(readings.lines(), phrases.lines(), (predictions + essay).lines())
        val examples = mapOf(
            "nihao" to "你好", "jintian" to "今天", "mingtian" to "明天",
            "xiawu" to "下午", "kaihui" to "开会", "shurufa" to "输入法", "pingban" to "平板",
        )
        examples.forEach { (code, expected) ->
            val words = engine.candidates(code, emptySet(), true)
            assertTrue(code, expected in words)
            assertFalse(code, words.any { '\uFFFD' in it || '\u0000' in it })
        }
        assertTrue("法" in engine.predict("输入"))
    }

    @Test fun onlineResponseDecodesUtf8GbkAndSupplementaryCharacters() {
        val unicode = """["shurufa",["输入法","𠮷野"] ]"""
        val legacy = """["shurufa",["输入法","平板"] ]"""
        val gbk = Charset.forName("GBK")
        assertEquals(unicode, OnlineSuggestions.decode(unicode.toByteArray(), "text/javascript; charset=UTF-8"))
        assertEquals(legacy, OnlineSuggestions.decode(legacy.toByteArray(gbk), null))
        assertEquals(legacy, OnlineSuggestions.decode(legacy.toByteArray(gbk), "text/javascript; charset=GBK"))
    }
}
