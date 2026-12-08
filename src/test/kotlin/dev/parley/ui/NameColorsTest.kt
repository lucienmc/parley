package dev.parley.ui

import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class NameColorsTest {
    private val green = 0xFF55FF55.toInt()

    @Test
    fun colorOfTheNameItself() {
        assertEquals(green, NameColors.at(Component.literal("§7[§aVIP§7] §aBob"), "Bob"))
        val styled = Component.literal("[VIP] ").withStyle(ChatFormatting.GOLD).append(Component.literal("Bob").withStyle(ChatFormatting.GREEN))
        assertEquals(green, NameColors.at(styled, "Bob"))
    }

    @Test
    fun recolorsOnlyTheName() {
        val line = Component.literal("§7[VIP] §fBob§7: hi Bob")
        val out = NameColors.recolor(line, "Bob", intArrayOf(green))
        assertEquals("[VIP] Bob: hi Bob", ChatFormatting.stripFormatting(out.string))
        assertEquals(green, NameColors.at(out, "Bob"))
    }

    @Test
    fun gradientLetterByLetter() {
        val line = Component.empty()
        val shades = intArrayOf(0xFF007F, 0xDF0270, 0xBF0361, 0x9F0552)
        for ((i, part) in listOf("G", "i", "z", "li").withIndex()) {
            line.append(Component.literal(part).withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(shades[i])))
        }
        line.append(Component.literal(": hi"))
        val colors = NameColors.colorsIn(line, "Gizli")!!
        assertEquals(listOf(0xFFFF007F, 0xFFDF0270, 0xFFBF0361, 0xFF9F0552, 0xFF9F0552).map { it.toInt() }, colors.toList())
        val out = NameColors.recolor(Component.literal("§7Gizli§7: hi"), "Gizli", colors)
        assertEquals("Gizli: hi", ChatFormatting.stripFormatting(out.string))
        assertEquals(colors.toList(), NameColors.colorsIn(out, "Gizli")!!.toList())
    }

    @Test
    fun nickInTheListGivesItsColors() {
        val entry = Component.literal("[Ultra] ").withStyle(ChatFormatting.WHITE)
        val shades = intArrayOf(0xFF5555, 0xEE4444, 0xDD3333, 0xCC2222)
        for ((i, part) in listOf("Ino", "cci", "cic", "le").withIndex()) {
            entry.append(Component.literal(part).withStyle(net.minecraft.network.chat.Style.EMPTY.withColor(shades[i])))
        }
        val colors = NameColors.listColors(entry, "Inocciduus")!!
        assertEquals(10, colors.size)
        assertEquals(0xFFFF5555.toInt(), colors.first())
        assertEquals(0xFFCC2222.toInt(), colors.last())
    }
}
