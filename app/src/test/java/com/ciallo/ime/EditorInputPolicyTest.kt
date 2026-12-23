package com.ciallo.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.ciallo.ime.input.EditorInputPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorInputPolicyTest {
    @Test fun uriAllowsOfflineEnglishAndSwitchingToPinyin() {
        for (flags in listOf(0, InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)) {
            val policy = policy(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or flags)
            assertFalse(policy.sensitive)
            assertOfflineEnglishOnly(policy)
            assertFalse(policy.usesPinyin(english = true, caps = false))
        }
    }

    @Test fun noSuggestionsAndNoPersonalizedLearningAllowOfflineEnglish() {
        val noSuggestions = policy(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        assertFalse(noSuggestions.sensitive)
        assertOfflineEnglishOnly(noSuggestions)

        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_NORMAL, InputType.TYPE_TEXT_VARIATION_URI)) {
            val privateText = policy(InputType.TYPE_CLASS_TEXT or variation, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
            assertTrue(privateText.sensitive)
            assertOfflineEnglishOnly(privateText)
        }
    }

    @Test fun passwordsStayDirectAndSensitive() {
        for (type in listOf(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
        )) {
            val password = policy(type)
            assertTrue(password.sensitive)
            assertFalse(password.allowsClipboardHistory)
            assertDirect(password)
        }
    }

    @Test fun emailsAndNonTextStayDirect() {
        for (type in listOf(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_CLASS_NUMBER,
            InputType.TYPE_CLASS_PHONE,
            InputType.TYPE_CLASS_DATETIME,
            InputType.TYPE_NULL,
        )) {
            val direct = policy(type)
            assertFalse(direct.sensitive)
            assertTrue(direct.allowsClipboardHistory)
            assertDirect(direct)
        }
    }

    @Test fun plainTextRetainsLearningOnlineSuggestionsAndBothLanguages() {
        val plain = policy(InputType.TYPE_CLASS_TEXT)
        assertTrue(plain.allowsLearning)
        assertTrue(plain.allowsOnlineSuggestions)
        assertTrue(plain.allowsClipboardHistory)
        assertTrue(plain.usesEnglishComposition(english = true, caps = false))
        assertFalse(plain.usesEnglishComposition(english = true, caps = true))
        assertTrue(plain.usesPinyin(english = false, caps = false))
        assertFalse(plain.usesPinyin(english = true, caps = false))
    }

    private fun assertOfflineEnglishOnly(policy: EditorInputPolicy) {
        assertFalse(policy.direct)
        assertTrue(policy.usesEnglishComposition(english = true, caps = false))
        assertFalse(policy.usesEnglishComposition(english = false, caps = false))
        assertFalse(policy.usesEnglishComposition(english = true, caps = true))
        assertFalse(policy.allowsOnlineSuggestions)
        assertFalse(policy.allowsLearning)
        assertFalse(policy.allowsClipboardHistory)
        assertTrue(policy.usesPinyin(english = false, caps = false))
        assertFalse(policy.usesPinyin(english = false, caps = true))
    }

    private fun assertDirect(policy: EditorInputPolicy) {
        assertTrue(policy.direct)
        assertFalse(policy.usesEnglishComposition(english = true, caps = false))
        assertFalse(policy.usesPinyin(english = false, caps = false))
        assertFalse(policy.allowsLearning)
        assertFalse(policy.allowsOnlineSuggestions)
    }

    private fun policy(type: Int, options: Int = 0) = EditorInputPolicy.from(EditorInfo().apply {
        inputType = type
        imeOptions = options
    })
}
