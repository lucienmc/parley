package dev.parley.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PlayerRowsTest {
    @Test
    fun unknownPing() {
        assertEquals("?", PlayerRows.pingText(0))
        assertEquals("?", PlayerRows.pingText(-1))
    }

    @Test
    fun pingShownAsIs() {
        assertEquals("42", PlayerRows.pingText(42))
        assertEquals("9999", PlayerRows.pingText(9999))
    }

    @Test
    fun pingCapped() {
        assertEquals("9999+", PlayerRows.pingText(12000))
    }
}
