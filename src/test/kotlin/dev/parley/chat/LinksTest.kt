package dev.parley.chat

import dev.parley.compat.Game
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Optional

class LinksTest {
    private fun urls(text: String) = Links.find(text).map { it.url }

    /** Each piece of the component: its visible text, where it goes, whether it is underlined. */
    private fun pieces(c: Component): List<Triple<String, String?, Boolean>> {
        val out = ArrayList<Triple<String, String?, Boolean>>()
        c.visit<Unit>({ style, s ->
            out += Triple(s, Game.url(style), style.isUnderlined)
            Optional.empty()
        }, Style.EMPTY)
        return out
    }

    @Test
    fun findsAddresses() {
        assertEquals(listOf("https://example.com/a?b=c#d"), urls("look https://example.com/a?b=c#d now"))
        assertEquals(listOf("https://skyblock.net", "https://discord.gg/abc"), urls("skyblock.net or discord.gg/abc"))
        assertEquals(listOf("https://www.example.co.uk"), urls("www.example.co.uk"))
        assertEquals(listOf("https://youtu.be/xyz"), urls("youtu.be/xyz"))
    }

    @Test
    fun leavesTheSentenceOut() {
        assertEquals(listOf("https://example.com/a"), urls("(see https://example.com/a)."))
        assertEquals(listOf("https://en.wikipedia.org/wiki/Foo_(bar)"), urls("https://en.wikipedia.org/wiki/Foo_(bar)!"))
        assertEquals(listOf("https://example.com"), urls("is it example.com?"))
    }

    @Test
    fun notEveryDotIsALink() {
        for (text in listOf("ok...sure", "trust.me", "1.20.1", "hi.there", "$1.5k", "me@example.com", "file.common", "https://", "a.com.")) {
            assertEquals(if (text == "a.com.") listOf("https://a.com") else emptyList<String>(), urls(text), text)
        }
    }

    @Test
    fun marksOnlyTheAddress() {
        val out = Links.mark(Component.literal("§ago §lto https://example.com now"))
        assertEquals("go to https://example.com now", ChatFormatting.stripFormatting(out.string))
        assertEquals(
            listOf(Triple("§ago §lto ", null, false), Triple("https://example.com", "https://example.com", true), Triple("§a§l now", null, false)),
            pieces(out),
        )
    }

    @Test
    fun acrossPiecesAndOverTheServersClick() {
        val line = Component.empty().append(Component.literal("https://exam")).append(Component.literal("ple.com/x ok"))
        val out = pieces(Links.mark(line))
        assertEquals(listOf("https://exam", "ple.com/x", " ok"), out.map { it.first })
        assertEquals(listOf("https://example.com/x", "https://example.com/x", null), out.map { it.second })
    }

    @Test
    fun aServersLinkKeepsWhereItGoes() {
        val out = pieces(Links.mark(Component.literal("Click example.com").withStyle(Game.opens(Style.EMPTY, "https://other.net"))))
        assertEquals(listOf(Triple("Click example.com", "https://other.net", true)), out)
    }

    @Test
    fun readsAPagesHead() {
        val p = LinkPreviews.parse(
            """<html><head><title>Plain</title><meta property="og:title" content="Tom &amp; Jerry&#39;s">
            <meta content='A  "fine"
            page' name="description"></head>""",
        )
        assertEquals("Tom & Jerry's", p.title)
        assertEquals("A \"fine\" page", p.description)
        assertEquals("Plain", LinkPreviews.parse("<title> Plain\n</title>").title)
        assertNull(LinkPreviews.parse("nothing").title)
    }

    @Test
    fun neverThisNetwork() {
        for (host in listOf("127.0.0.1", "192.168.1.1", "10.0.0.2", "169.254.1.1", "100.64.0.1", "[::1]", "[fd00::1]")) assertFalse(LinkPreviews.public(host), host)
        assertTrue(LinkPreviews.public("93.184.216.34"))
    }
}
