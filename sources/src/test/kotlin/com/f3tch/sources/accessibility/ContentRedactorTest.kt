package com.f3tch.sources.accessibility

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The most security-relevant tests in the project.
 *
 * Everything here asserts that something is *not* retained. A regression in
 * this class means f3tch persisting credentials or one-time codes read off
 * another app's screen, so the cases are written as the concrete strings that
 * must never make it into the index.
 */
class ContentRedactorTest {

    @Test
    fun `ordinary content is indexable`() {
        assertThat(ContentRedactor.isIndexable("Lunch at the usual place tomorrow", false, false))
            .isTrue()
        assertThat(ContentRedactor.isIndexable("Q3 revenue summary attached", false, false))
            .isTrue()
    }

    @Test
    fun `text from an editable field is never indexable`() {
        // f3tch indexes what the user reads, never what they are typing.
        assertThat(
            ContentRedactor.isIndexable(
                "a perfectly ordinary sentence",
                fromEditableField = true,
                isPasswordField = false,
            ),
        ).isFalse()
    }

    @Test
    fun `password fields are never indexable`() {
        assertThat(
            ContentRedactor.isIndexable("hunter2hunter2", false, isPasswordField = true),
        ).isFalse()
    }

    @Test
    fun `credential vocabulary is dropped`() {
        listOf(
            "Your password is correct",
            "Enter your CVV to continue",
            "Recovery phrase: write this down",
            "API key generated successfully",
            "Your social security number on file",
            "Account number ending in",
        ).forEach { text ->
            assertThat(ContentRedactor.isIndexable(text, false, false)).isFalse()
        }
    }

    @Test
    fun `long digit runs are dropped`() {
        listOf(
            "Card 4532 1122 9087 1234 charged",
            "Reference 998877665544332211 confirmed",
            "GB29 NWBK 6016 1331 9268 19",
        ).forEach { text ->
            assertThat(ContentRedactor.isIndexable(text, false, false)).isFalse()
        }
    }

    @Test
    fun `verification codes are dropped`() {
        listOf(
            "Your code is 482913",
            "482913 is your verification code",
            "Use one-time passcode 55213 to sign in",
            "OTP: 9921",
        ).forEach { text ->
            assertThat(ContentRedactor.isIndexable(text, false, false)).isFalse()
        }
    }

    @Test
    fun `a bare number in a harmless context is not treated as a code`() {
        // Over-redaction has a cost too: these are legitimate content.
        assertThat(ContentRedactor.isIndexable("Invoice total was 1250 dollars", false, false))
            .isTrue()
        assertThat(ContentRedactor.isIndexable("Meeting moved to 1430 on Friday", false, false))
            .isTrue()
    }

    @Test
    fun `chrome and fragments are dropped`() {
        listOf("OK", "...", "12", "   ", "3", "Next")
            .forEach { assertThat(ContentRedactor.isIndexable(it, false, false)).isFalse() }
    }

    @Test
    fun `purely numeric or symbolic text is dropped`() {
        assertThat(ContentRedactor.isIndexable("1234567890", false, false)).isFalse()
        assertThat(ContentRedactor.isIndexable("###########", false, false)).isFalse()
    }

    @Test
    fun `oversized blobs are dropped`() {
        assertThat(ContentRedactor.isIndexable("x".repeat(5_000), false, false)).isFalse()
    }

    @Test
    fun `scrub removes residual digit runs from otherwise indexable text`() {
        // Belt and braces: a line can pass the gate overall yet still contain
        // something that must not be stored verbatim.
        val scrubbed = ContentRedactor.scrub("Delivery for order 123456789 is on its way")
        assertThat(scrubbed).doesNotContain("123456789")
        assertThat(scrubbed).contains("Delivery")
    }

    @Test
    fun `scrub leaves short numbers alone`() {
        assertThat(ContentRedactor.scrub("Table 12 at 7pm")).isEqualTo("Table 12 at 7pm")
    }
}
