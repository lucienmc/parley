package dev.parley.skyblock

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlayerListsTest {
    private val lists = SkyblockNet.lists

    @Test
    fun readsSkyblockNetsShape() {
        val body = """{"name":"economy","playerCount":2,"players":["a-b","c-d"],"updateTs":1796226048,"uptime":7324,""" +
            """"metrics":{"tps":[13.8,14.1,14.6]}}"""
        val l = lists.read(body)
        assertTrue("c-d" in l.uuids)
        assertEquals(1796226048000L, l.updatedAt)
    }

    @Test
    fun aListWithoutTimeOrPlayers() {
        val l = lists.read("""{"name":"economy"}""")
        assertTrue(l.uuids.isEmpty())
        assertNull(l.updatedAt)
    }
}
