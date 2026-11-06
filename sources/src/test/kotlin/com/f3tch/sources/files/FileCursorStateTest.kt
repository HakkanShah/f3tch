package com.f3tch.sources.files

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FileCursorStateTest {

    @Test
    fun `round trips through serialization`() {
        val state = FileCursorState(generation = 4821, lastModifiedSeconds = 1_799_000_000L)
        assertThat(FileCursorState.parse(state.serialize())).isEqualTo(state)
    }

    @Test
    fun `parsing a missing or malformed cursor yields null`() {
        // Null means "no usable cursor", which the source turns into a full
        // rebuild. Returning a zeroed state instead would silently skip files.
        listOf(null, "", "   ", "notacursor", "1", "1:2:3", "a:b")
            .forEach { assertThat(FileCursorState.parse(it)).isNull() }
    }

    @Test
    fun `a zero generation is valid and means pre-API-30`() {
        val parsed = FileCursorState.parse("0:1799000000")
        assertThat(parsed).isNotNull()
        assertThat(parsed!!.generation).isEqualTo(0L)
        assertThat(parsed.lastModifiedSeconds).isEqualTo(1_799_000_000L)
    }
}
