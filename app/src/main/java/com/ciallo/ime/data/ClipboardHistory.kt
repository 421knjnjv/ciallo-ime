package com.ciallo.ime.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

internal object ClipboardHistory {
    const val SENSITIVE_FLAG = "android.content.extra.IS_SENSITIVE"
    const val LEGACY_SENSITIVE_FLAG = "android.content.extra.SENSITIVE"

    val enabled = booleanPreferencesKey("clipboard_history_enabled")
    private val lastTimestamp = longPreferencesKey("clipboard_history_timestamp")
    private val entries = List(10) { stringPreferencesKey("clipboard_history_$it") }

    fun plainText(
        sensitiveEditor: Boolean,
        flag: (String) -> Boolean,
        items: () -> Sequence<CharSequence?>,
    ): String? {
        if (sensitiveEditor || flag(SENSITIVE_FLAG) || flag(LEGACY_SENSITIVE_FLAG)) return null
        return items().filterNotNull().joinToString("\n").takeIf(String::isNotEmpty)
    }

    fun read(prefs: Preferences): List<String> = entries.mapNotNull { prefs[it] }

    fun record(prefs: MutablePreferences, text: String, timestamp: Long) {
        if (prefs[enabled] == false || text.isEmpty() || prefs[lastTimestamp] == timestamp) return
        val updated = (listOf(text) + read(prefs)).distinct().take(entries.size)
        entries.forEachIndexed { index, key ->
            val value = updated.getOrNull(index)
            if (value == null) prefs.remove(key) else prefs[key] = value
        }
        prefs[lastTimestamp] = timestamp
    }

    fun clear(prefs: MutablePreferences, currentTimestamp: Long? = null) {
        entries.forEach { prefs.remove(it) }
        // 打开面板时，不重新收录刚清除的当前剪贴板快照。
        if (currentTimestamp != null) prefs[lastTimestamp] = currentTimestamp
    }
}
