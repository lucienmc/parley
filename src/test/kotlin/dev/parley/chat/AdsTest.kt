package dev.parley.chat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class AdsTest {
    @TempDir
    lateinit var dir: Path

    @BeforeEach
    fun clean() = Ads.reset(dir.resolve("ads.json"))

    @Test
    fun numbersAndSignsDontMatter() {
        assertEquals(
            Ads.fingerprint("SELLING 64 iron blocks!! /is warp bob"),
            Ads.fingerprint("selling 32 iron blocks - /is warp bob"),
        )
    }

    @Test
    fun chatterIsTooShort() {
        assertNull(Ads.fingerprint("gg"))
        assertNull(Ads.fingerprint("lol ty 123"))
    }

    @Test
    fun onePlayerTwice() {
        val key = Ads.fingerprint("Selling spawners cheap at /is warp shop")!!
        assertFalse(Ads.learn(key, "Bob", 0))
        assertTrue(Ads.learn(key, "bob", 60_000))
    }

    @Test
    fun threePlayersOnce() {
        val key = Ads.fingerprint("join our island we have free kits")!!
        assertFalse(Ads.learn(key, "a", 0))
        assertFalse(Ads.learn(key, "b", 1))
        assertTrue(Ads.learn(key, "c", 2))
        // known from then on, even said once by someone new
        assertTrue(Ads.learn(key, "d", 3))
    }

    @Test
    fun anHourApartIsNotRepeating() {
        val key = Ads.fingerprint("anyone selling iron blocks right now")!!
        assertFalse(Ads.learn(key, "bob", 0))
        assertFalse(Ads.learn(key, "bob", 2 * 60 * 60_000L))
    }

    @Test
    fun rememberedAcrossSessions() {
        val key = Ads.fingerprint("Selling spawners cheap at /is warp shop")!!
        Ads.learn(key, "bob", System.currentTimeMillis())
        Ads.learn(key, "bob", System.currentTimeMillis())
        Ads.reset(dir.resolve("ads.json"))
        assertTrue(Ads.learn(key, "amy", System.currentTimeMillis()))
    }
}
