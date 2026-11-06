package com.f3tch.sources.people

import com.f3tch.sources.people.CallLogSource.Companion.identityKey
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ContactIdentityTest {

    @Test
    fun `the same number in different formats collapses to one person`() {
        // A real call log contains all of these for one contact. Treating
        // them as three people is both wrong and visible to the user.
        val formats = listOf(
            "+44 20 7946 0958",
            "020 7946 0958",
            "00442079460958",
            "+442079460958",
        )
        val keys = formats.mapNotNull(::identityKey).toSet()
        assertThat(keys).hasSize(1)
    }

    @Test
    fun `genuinely different numbers stay separate`() {
        assertThat(identityKey("+442079460958")).isNotEqualTo(identityKey("+442079460959"))
    }

    @Test
    fun `withheld and short-code numbers are rejected`() {
        listOf("", "   ", "-", "unknown", "123")
            .forEach { assertThat(identityKey(it)).isNull() }
    }

    @Test
    fun `short codes above the floor are kept as-is`() {
        assertThat(identityKey("12345")).isEqualTo("12345")
    }

    @Test
    fun `monogram uses first and last initials`() {
        assertThat(monogramFor("Ada Lovelace")).isEqualTo("AL")
        assertThat(monogramFor("Ada Byron King Lovelace")).isEqualTo("AL")
        assertThat(monogramFor("Prince")).isEqualTo("P")
        assertThat(monogramFor("  ")).isEqualTo("?")
    }
}
