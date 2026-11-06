package com.f3tch.core.common.text

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TextNormalizerTest {

    @Test
    fun `strips diacritics so accented and plain spellings collide`() {
        // The point: someone typing "pokemon" must find "Pokémon".
        assertThat(TextNormalizer.normalize("Pokémon")).isEqualTo("pokemon")
        assertThat(TextNormalizer.normalize("Café Zoë")).isEqualTo("cafe zoe")
    }

    @Test
    fun `collapses punctuation to single spaces`() {
        assertThat(TextNormalizer.normalize("Wi-Fi  &  Bluetooth!")).isEqualTo("wi fi bluetooth")
        assertThat(TextNormalizer.normalize("report_final.v2.pdf")).isEqualTo("report final v2 pdf")
    }

    @Test
    fun `normalizing empty or punctuation-only input yields empty`() {
        assertThat(TextNormalizer.normalize("")).isEmpty()
        assertThat(TextNormalizer.normalize("   ")).isEmpty()
        assertThat(TextNormalizer.normalize("--- ...")).isEmpty()
    }

    @Test
    fun `splits camel case into separate words`() {
        assertThat(TextNormalizer.splitCamelCase("WhatsApp")).containsExactly("whats", "app")
        assertThat(TextNormalizer.splitCamelCase("PlayStore")).containsExactly("play", "store")
        // Consecutive capitals followed by lowercase split at the right place.
        assertThat(TextNormalizer.splitCamelCase("PDFReader")).containsExactly("pdf", "reader")
    }

    @Test
    fun `initials require at least two words`() {
        assertThat(TextNormalizer.initials("Google Play Store")).isEqualTo("gps")
        assertThat(TextNormalizer.initials("Maps")).isEmpty()
    }

    @Test
    fun `index terms include whole, tokens, camel splits and initials`() {
        val terms = TextNormalizer.indexTerms("Google Play Store")
        assertThat(terms).containsAtLeast("google play store", "google", "play", "store", "gps")
    }

    @Test
    fun `index terms are deduplicated`() {
        val terms = TextNormalizer.indexTerms("Maps Maps")
        assertThat(terms).containsNoDuplicates()
    }

    @Test
    fun `prefix query stars only the final token`() {
        // Earlier tokens are complete words the user has committed to; only
        // the one being typed should match as a prefix.
        assertThat(TextNormalizer.prefixQuery("goog")).isEqualTo("goog*")
        assertThat(TextNormalizer.prefixQuery("google pl")).isEqualTo("google pl*")
        assertThat(TextNormalizer.prefixQuery("")).isEmpty()
    }
}
