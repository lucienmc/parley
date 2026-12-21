package dev.parley.chat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ChannelOrderTest {
    private val natural = listOf("Local", "Server", "Arena", "Spam")

    @Test
    fun untouched() = assertEquals(natural, ChannelOrder.arrange(natural, emptyList()))

    @Test
    fun asDragged() = assertEquals(listOf("Spam", "Local", "Server", "Arena"), ChannelOrder.arrange(natural, listOf("Spam", "Local", "Server", "Arena")))

    @Test
    fun aNewChannelComesAfterTheOneBeforeIt() =
        assertEquals(listOf("Spam", "Server", "Arena", "Local"), ChannelOrder.arrange(natural, listOf("Spam", "Server", "Local")))

    @Test
    fun aChannelNotHereIsLeftOut() = assertEquals(listOf("Spam", "Local"), ChannelOrder.arrange(listOf("Local", "Spam"), listOf("Spam", "Arena", "Local")))

    @Test
    fun movedDownAndUp() {
        assertEquals(listOf("Server", "Arena", "Local", "Spam"), ChannelOrder.moved(natural, emptyList(), 0, 3))
        assertEquals(listOf("Server", "Arena", "Spam", "Local"), ChannelOrder.moved(natural, emptyList(), 0, 4))
        assertEquals(listOf("Spam", "Local", "Server", "Arena"), ChannelOrder.moved(natural, emptyList(), 3, 0))
    }

    @Test
    fun droppedWhereItWas() {
        assertEquals(natural, ChannelOrder.moved(natural, emptyList(), 1, 1))
        assertEquals(natural, ChannelOrder.moved(natural, emptyList(), 1, 2))
    }

    @Test
    fun oneHiddenKeepsItsPlace() =
        assertEquals(listOf("Spam", "Local", "Arena", "Server"), ChannelOrder.moved(listOf("Local", "Server", "Spam"), listOf("Local", "Arena", "Server", "Spam"), 2, 0))
}
