package com.ciallo.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.ciallo.ime.input.EditorInputPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorInputPolicyTest {
    @Test fun uriAllowsSwitchingToPinyinWithOrWithoutNoSuggestions() {
        for (flags in listOf(0, InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)) {
            val policy = policy(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or flags)
            assertFalse(policy.direct)
            assertFalse(policy.sensitive)
            assertFalse(policy.allowsSuggestions)
            assertFalse(policy.allowsLearning)
            assertFalse(policy.usesPinyin(english = true, caps = false))
            assertTrue(policy.usesPinyin(english = false, caps = false))
            assertFalse(policy.usesPinyin(english = false, caps = true))
        }
    }

    @Test fun emailStaysDirectAndPasswordStaysDirectAndSensitive() {
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)) {
            val email = policy(InputType.TYPE_CLASS_TEXT or variation)
            assertTrue(email.direct)
            assertFalse(email.sensitive)
            assertFalse(email.usesPinyin(english = false, caps = false))
        }
        for (variation in listOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        )) {
            val password = policy(InputType.TYPE_CLASS_TEXT or variation)
            assertTrue(password.direct)
            assertTrue(password.sensitive)
            assertFalse(password.allowsLearning)
            assertFalse(password.usesPinyin(english = false, caps = false))
        }
        val pin = policy(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        assertTrue(pin.direct)
        assertTrue(pin.sensitive)
    }

    @Test fun plainTextAllowsBothLanguagesAndRespectsSuggestionFlags() {
        val plain = policy(InputType.TYPE_CLASS_TEXT)
        assertTrue(plain.allowsSuggestions)
        assertTrue(plain.usesPinyin(english = false, caps = false))
        assertFalse(plain.usesPinyin(english = true, caps = false))

        val noSuggestions = policy(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        assertFalse(noSuggestions.allowsSuggestions)
        assertTrue(noSuggestions.usesPinyin(english = false, caps = false))

        val privateUri = policy(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
            EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING,
        )
        assertTrue(privateUri.sensitive)
        assertFalse(privateUri.allowsLearning)
        assertTrue(privateUri.usesPinyin(english = false, caps = false))
    }

    private fun policy(type: Int, options: Int = 0) = EditorInputPolicy.from(EditorInfo().apply {
        inputType = type
        imeOptions = options
    })
}
