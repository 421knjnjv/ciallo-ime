package com.ciallo.ime.input

import android.text.InputType
import android.view.inputmethod.EditorInfo

internal class EditorInputPolicy(
    val direct: Boolean = false,
    val sensitive: Boolean = false,
    val noSuggestions: Boolean = false,
    val uri: Boolean = false,
) {
    private val restricted: Boolean get() = sensitive || uri || noSuggestions
    val allowsClipboardHistory: Boolean get() = !restricted
    val allowsLearning: Boolean get() = !direct && !restricted
    val allowsOnlineSuggestions: Boolean get() = !direct && !restricted

    fun usesEnglishComposition(english: Boolean, caps: Boolean): Boolean = english && !caps && !direct

    fun usesPinyin(english: Boolean, caps: Boolean): Boolean = !caps && !english && !direct

    companion object {
        fun from(info: EditorInfo): EditorInputPolicy {
            val type = info.inputType and InputType.TYPE_MASK_CLASS
            val variation = info.inputType and InputType.TYPE_MASK_VARIATION
            val noSuggestions = type == InputType.TYPE_CLASS_TEXT &&
                info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0
            val privateField = when (type) {
                InputType.TYPE_CLASS_TEXT -> variation in setOf(
                    InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                )
                InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
                else -> false
            }
            val sensitive = privateField || info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
            val direct = privateField || type != InputType.TYPE_CLASS_TEXT || variation in setOf(
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            )
            val uri = type == InputType.TYPE_CLASS_TEXT && variation == InputType.TYPE_TEXT_VARIATION_URI
            return EditorInputPolicy(direct, sensitive, noSuggestions, uri)
        }
    }
}
