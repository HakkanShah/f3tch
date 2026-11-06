package com.f3tch.sources.accessibility

/**
 * Decides what text read from another app's screen may be kept.
 *
 * ### Default is to drop
 *
 * Every rule here excludes. There is no rule that includes text, because the
 * cost asymmetry is extreme: missing a searchable line is a mild annoyance,
 * while persisting someone's one-time code, card number or recovery phrase is
 * a security incident caused by a search feature.
 *
 * ### What is dropped, and why
 *
 *  * **Anything from an editable field.** Not a redaction rule so much as a
 *    design rule: f3tch indexes content the user is *reading*, never content
 *    they are *typing*. Capturing an in-progress field would make this a
 *    keylogger regardless of intent. Enforced at the node level in
 *    [ScreenTextExtractor], and again here as a backstop.
 *  * **Password fields**, via `AccessibilityNodeInfo.isPassword`.
 *  * **Digit runs long enough to be an account identifier** — card numbers,
 *    IBANs, long reference numbers.
 *  * **Short numeric strings in a verification context** — the OTP case. A
 *    bare "482913" next to the word "code" is exactly what must never be
 *    retained.
 *  * **Text containing credential vocabulary**, which catches the surrounding
 *    label as well as the value.
 *  * **Very short or purely punctuational strings**, which are UI chrome and
 *    pollute the index without ever being searched for.
 */
internal object ContentRedactor {

    /** Minimum useful length. Below this it is a label, a count or an icon. */
    private const val MIN_LENGTH = 8

    /** Beyond this a single node is a document body, not a searchable label. */
    private const val MAX_LENGTH = 400

    /**
     * 12 digits is past any plausible year, price, or item count, and is where
     * card and account numbers start.
     */
    private val longDigitRun = Regex("""\d[\d\s\-]{10,}\d""")

    /** A 4–8 digit group that stands alone: the shape of a verification code. */
    private val standaloneCode = Regex("""(?<!\d)\d{4,8}(?!\d)""")

    private val verificationContext = Regex(
        """\b(otp|code|verification|verify|2fa|one[\s\-]?time|passcode|token|pin)\b""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Words whose presence means the surrounding text is a credential prompt
     * or a credential itself.
     *
     * Built from a term list rather than written as one regex literal: the
     * literal form previously contained an alternation branch that could match
     * the empty string, which made the pattern match *every* input and
     * silently redacted everything. A list of terms cannot express that
     * mistake.
     */
    private val credentialTerms = listOf(
        "password", "passwd", "pwd",
        "cvv", "cvc", "pin code",
        "secret", "private key", "seed phrase", "recovery phrase", "mnemonic",
        "api key", "access token", "refresh token", "bearer token",
        "ssn", "social security",
        "sort code", "iban", "routing number", "account number",
        "security question", "security answer",
    )

    private val credentialVocabulary = Regex(
        credentialTerms.joinToString(separator = "|", prefix = "\\b(", postfix = ")\\b") { term ->
            // Allow a space, a hyphen or nothing between the words of a term,
            // so "seedphrase" and "seed-phrase" match as well as "seed phrase".
            term.split(' ').joinToString(separator = "[\\s-]?") { Regex.escape(it) }
        },
        RegexOption.IGNORE_CASE,
    )

    /** True when [text] may be indexed. */
    fun isIndexable(text: String, fromEditableField: Boolean, isPasswordField: Boolean): Boolean {
        if (fromEditableField || isPasswordField) return false
        val trimmed = text.trim()
        if (trimmed.length < MIN_LENGTH || trimmed.length > MAX_LENGTH) return false
        // Must contain at least some letters; pure numbers and symbols are not
        // things people search for by name.
        if (trimmed.none(Char::isLetter)) return false
        if (credentialVocabulary.containsMatchIn(trimmed)) return false
        if (longDigitRun.containsMatchIn(trimmed)) return false
        if (verificationContext.containsMatchIn(trimmed) && standaloneCode.containsMatchIn(trimmed)) {
            return false
        }
        return true
    }

    /**
     * Last-resort scrub of text that passed [isIndexable].
     *
     * Replaces any remaining digit run of 7+ with a placeholder. A line can be
     * legitimately indexable overall ("Order confirmed for 4532 1122 9087
     * 1234") while containing something that must not be stored, and dropping
     * the whole line would lose a genuinely useful result.
     */
    fun scrub(text: String): String =
        text.replace(Regex("""\d[\d\s\-]{5,}\d"""), "…").trim()
}
