package com.ciallo.ime.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import org.json.JSONArray
import org.json.JSONObject

val Context.imePreferences by preferencesDataStore("ime_preferences")

object ImePreferences {
    val transparentKeyboard = booleanPreferencesKey("transparent_keyboard")
    val caps = booleanPreferencesKey("caps")
    val english = booleanPreferencesKey("english")
    val englishSuggestions = booleanPreferencesKey("english_suggestions")
    val online = booleanPreferencesKey("online_suggestions")
    val learning = booleanPreferencesKey("learning")
    val learningReset = intPreferencesKey("learning_reset")
    val prediction = booleanPreferencesKey("prediction")
    val completion = booleanPreferencesKey("completion")
    val fuzzy = List(6) { booleanPreferencesKey("fuzzy_$it") }
    val symbols = stringPreferencesKey("symbols")
    val emoji = stringPreferencesKey("emoji")

    fun history(prefs: Preferences, key: Preferences.Key<String>): List<String> {
        val array = JSONArray(prefs[key] ?: "[]")
        return List(array.length()) { array.getString(it) }
    }

    suspend fun remember(context: Context, key: Preferences.Key<String>, value: String) {
        context.imePreferences.edit {
            it[key] = JSONArray((listOf(value) + history(it, key)).distinct().take(40)).toString()
        }
    }
}

class PersonalPhraseStore(private val context: Context) {
    fun candidates(prefs: Preferences, code: String, english: Boolean = false): List<String> =
        ranked(prefs, if (english) englishWords else words, code)
    fun predict(prefs: Preferences, previous: String, english: Boolean = false): List<String> =
        ranked(prefs, if (english) englishPairs else pairs, previous)

    suspend fun record(code: String, previous: String, word: String, reset: Int, english: Boolean = false) {
        context.imePreferences.edit { prefs ->
            if (prefs[ImePreferences.learning] == false || (prefs[ImePreferences.learningReset] ?: 0) != reset) return@edit
            if (code.isNotEmpty()) increment(prefs, if (english) englishWords else words, code, word)
            if (previous.isNotEmpty()) increment(prefs, if (english) englishPairs else pairs, previous, word)
        }
    }

    suspend fun clear() {
        val updated = context.imePreferences.edit {
            it.remove(words)
            it.remove(pairs)
            it.remove(englishWords)
            it.remove(englishPairs)
            it[ImePreferences.learningReset] = (it[ImePreferences.learningReset] ?: 0) + 1
        }
        com.ciallo.ime.input.RimeEngine.clearLearning(context, updated[ImePreferences.learningReset] ?: 0)
    }

    private fun ranked(prefs: Preferences, key: Preferences.Key<String>, input: String): List<String> {
        val values = JSONObject(prefs[key] ?: "{}").optJSONObject(input) ?: return emptyList()
        return values.keys().asSequence().sortedByDescending { values.getInt(it) }.take(8).toList()
    }

    private fun increment(prefs: androidx.datastore.preferences.core.MutablePreferences,
                          key: Preferences.Key<String>, input: String, value: String) {
        val entries = JSONObject(prefs[key] ?: "{}")
        if (!entries.has(input) && entries.length() >= 400) entries.remove(entries.keys().next())
        val values = entries.optJSONObject(input) ?: JSONObject()
        if (!values.has(value) && values.length() >= 12) values.remove(values.keys().next())
        values.put(value, (values.optInt(value) + 1).coerceAtMost(10000))
        entries.put(input, values)
        prefs[key] = entries.toString()
    }

    private companion object {
        val englishWords = stringPreferencesKey("learned_english_words")
        val englishPairs = stringPreferencesKey("learned_english_pairs")
        val words = stringPreferencesKey("learned_words")
        val pairs = stringPreferencesKey("learned_pairs")
    }
}
