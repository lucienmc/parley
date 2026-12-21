package dev.parley.server

import dev.parley.chat.ChatLine
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class GenericChatTest {
    private val players = setOf("Bob", "Alice_2", ".Steve")

    private fun parse(text: String) = GenericChat.parse(text) { it in players }

    @Test
    fun colonChat() {
        val l = parse("Bob: hello there")!!
        assertEquals(ChatLine(ChatLine.Type.CHAT, "Bob", null, "hello there", false), l)
    }

    @Test
    fun rankedChat() {
        val l = parse("[VIP] [Mod] Alice_2 » gg")!!
        assertEquals("Alice_2", l.username)
        assertEquals("[VIP] [Mod]", l.rank)
        assertEquals("gg", l.message)
    }

    @Test
    fun bedrockName() {
        assertEquals(".Steve", parse(".Steve: hi")!!.username)
    }

    @Test
    fun serverLinesStayTheServers() {
        assertNull(parse("Balance: \$12"))
        assertNull(parse("Tip: use /help"))
        assertNull(parse("[Info] Welcome to the server"))
    }

    @Test
    fun unknownSenderIsNoPlayer() {
        assertNull(parse("Mallory: hi"))
    }

    @Test
    fun dmReceived() {
        for (text in listOf("[Bob -> me] psst", "[From Bob] psst", "From Bob: psst", "Bob whispers: psst")) {
            val l = parse(text)!!
            assertEquals(ChatLine.Type.CHAT, l.type, text)
            assertEquals("Bob", l.username, text)
            assertEquals(true, l.dm, text)
            assertEquals("psst", l.message, text)
        }
    }

    @Test
    fun dmSent() {
        for (text in listOf("[me -> Bob] psst", "[To Bob] psst", "To Bob: psst")) {
            val l = parse(text)!!
            assertEquals(ChatLine.Type.SENT, l.type, text)
            assertEquals("Bob", l.username, text)
            assertEquals("psst", l.message, text)
        }
    }
}
