package dev.parley

import dev.parley.server.PlayerLists
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlayerListsTest {
    private val lists = PlayerLists("https://example.net/servers/{server}", listOf("a", "b"), "players", "updateTs")

    @Test
    fun readsTheListAndItsTime() {
        val l = lists.read("""{"name":"a","playerCount":2,"players":["a-b","c-d"],"updateTs":1796226048,"metrics":{"tps":[13.8]}}""")
        assertTrue("c-d" in l.uuids)
        assertEquals(1796226048000L, l.updatedAt)
    }

    @Test
    fun aListWithoutTimeOrPlayers() {
        val l = lists.read("""{"name":"a"}""")
        assertTrue(l.uuids.isEmpty())
        assertNull(l.updatedAt)
    }

    @Test
    fun noTimeKeyMeansNoTime() {
        val l = PlayerLists("u/{server}", listOf("a")).read("""{"players":["x"],"updateTs":5}""")
        assertNull(l.updatedAt)
    }
}
