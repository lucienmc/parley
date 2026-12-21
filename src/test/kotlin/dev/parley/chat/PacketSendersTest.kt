package dev.parley.chat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class PacketSendersTest {
    @BeforeEach
    fun clear() = PacketSenders.clear()

    @Test
    fun lineOfASenderIsTheirs() {
        PacketSenders.note("Bob", "gg wp", 1000)
        val l = PacketSenders.read("[VIP] Bob » gg wp", 1500)!!
        assertEquals("Bob", l.username)
        assertEquals("[VIP]", l.rank)
        assertEquals("gg wp", l.message)
    }

    @Test
    fun oneLinePerMessage() {
        PacketSenders.note("Bob", "hi", 0)
        assertEquals("Bob", PacketSenders.read("Bob: hi", 10)!!.username)
        assertNull(PacketSenders.read("Bob: hi", 20))
    }

    @Test
    fun otherLinesAreNotTaken() {
        PacketSenders.note("Bob", "hi", 0)
        assertNull(PacketSenders.read("Alice says hi", 10))
        assertNull(PacketSenders.read("Bob", 10))
    }

    @Test
    fun staleMessagesExpire() {
        PacketSenders.note("Bob", "hi", 0)
        assertNull(PacketSenders.read("Bob: hi", 60_000))
    }
}
