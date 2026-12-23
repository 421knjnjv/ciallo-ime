package com.ciallo.ime

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.ciallo.ime.data.ClipboardHistory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

class ClipboardHistoryTest {
    @Test fun keepsLatestTenAndMovesRecopiedTextToFront() {
        val prefs = mutablePreferencesOf()
        repeat(12) { ClipboardHistory.record(prefs, "text $it", it.toLong()) }
        assertEquals((11 downTo 2).map { "text $it" }, ClipboardHistory.read(prefs))
        ClipboardHistory.record(prefs, "text 4", 12L)
        assertEquals(listOf("text 4") + (11 downTo 2).filter { it != 4 }.map { "text $it" },
            ClipboardHistory.read(prefs))
    }

    @Test fun skipsProtectedContentBeforeReadingItems() {
        assertNull(ClipboardHistory.plainText(true, { false }) { error("Read in sensitive editor") })
        listOf(ClipboardHistory.SENSITIVE_FLAG, ClipboardHistory.LEGACY_SENSITIVE_FLAG).forEach { key ->
            assertNull(ClipboardHistory.plainText(false, { it == key }) { error("Read sensitive clip") })
        }
        assertNull(ClipboardHistory.plainText(false, { false }) { sequenceOf(null) })
        assertEquals("你好\n👋", ClipboardHistory.plainText(false, { false }) { sequenceOf("你好", null, "👋") })
    }

    @Test fun persistsFullTextAndOrderingAcrossStoreReopen() = runBlocking {
        val directory = Files.createTempDirectory(Path.of("build").toAbsolutePath(), "clipboard-test-")
        val file = directory.resolve("test.preferences_pb").toFile()
        val fullText = "你好👋\n".repeat(100)
        try {
            val writer = Job()
            try {
                val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + writer)) { file }
                store.edit {
                    ClipboardHistory.record(it, "older", 1)
                    ClipboardHistory.record(it, fullText, 2)
                }
            } finally {
                writer.cancelAndJoin()
            }
            val reader = Job()
            try {
                val reopened = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + reader)) { file }
                assertEquals(listOf(fullText, "older"), ClipboardHistory.read(reopened.data.first()))
            } finally {
                reader.cancelAndJoin()
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
        Unit
    }

    @Test fun clearSuppressesCurrentClipAndSwitchPausesSaving() {
        val prefs = mutablePreferencesOf()
        ClipboardHistory.record(prefs, "current", 1)
        ClipboardHistory.clear(prefs)
        ClipboardHistory.record(prefs, "current", 1)
        assertEquals(emptyList<String>(), ClipboardHistory.read(prefs))
        prefs[ClipboardHistory.enabled] = false
        ClipboardHistory.record(prefs, "current", 2)
        assertEquals(emptyList<String>(), ClipboardHistory.read(prefs))
        prefs[ClipboardHistory.enabled] = true
        ClipboardHistory.record(prefs, "current", 2)
        assertEquals(listOf("current"), ClipboardHistory.read(prefs))
    }
}
