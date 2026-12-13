package dev.parley.chat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class HistoryStoreTest {
    @Test
    fun keepsConversationsAndOpenTabs(@TempDir dir: Path) {
        val file = dir.resolve("history.db")
        HistoryStore(file).use { store ->
            for (i in 1..5) store.add("Lexi", i.toLong(), """{"text":"$i"}""")
            store.add("bob", 9, """{"text":"hi"}""")
            store.setOpen("Lexi", true, 1)
            store.setOpen("bob", true, 2)
            store.setOpen("LEXI", true, 3)
            store.setOpen("bob", false, 4)
        }
        // as on the next login
        HistoryStore(file).use { store ->
            val last = store.last("lexi", 3)
            assertEquals(listOf(3L, 4L, 5L), last.map { it.time })
            assertEquals("""{"text":"5"}""", last[2].json)
            assertEquals(listOf("Lexi"), store.openTabs())
        }
    }

    @Test
    fun keepsTheChatAndForgets(@TempDir dir: Path) {
        val file = dir.resolve("history.db")
        HistoryStore(file).use { store ->
            store.addChat((1..5).map { HistoryStore.ChatRow(it * 1000L, 7, it == 2, """{"text":"$it"}""") })
            store.add("Lexi", 1500, """{"text":"dm"}""")
        }
        HistoryStore(file).use { store ->
            val last = store.lastChat(2)
            assertEquals(listOf(4000L, 5000L), last.map { it.time })
            assertEquals(7L, last[0].session)
            assertEquals(true, store.lastChat(5)[1].reply)
            assertEquals(5L to 1L, store.counts())
            store.forget(3000, dms = false)
            assertEquals(3L to 1L, store.counts())
            store.forget(Long.MAX_VALUE, dms = true)
            assertEquals(0L to 0L, store.counts())
        }
    }
}
