package dev.parley.chat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class DmStoreTest {
    @Test
    fun keepsConversationsAndOpenTabs(@TempDir dir: Path) {
        val file = dir.resolve("dms.db")
        DmStore(file).use { store ->
            for (i in 1..5) store.add("Lexi", i.toLong(), """{"text":"$i"}""")
            store.add("bob", 9, """{"text":"hi"}""")
            store.setOpen("Lexi", true, 1)
            store.setOpen("bob", true, 2)
            store.setOpen("LEXI", true, 3)
            store.setOpen("bob", false, 4)
        }
        // as on the next login
        DmStore(file).use { store ->
            val last = store.last("lexi", 3)
            assertEquals(listOf(3L, 4L, 5L), last.map { it.time })
            assertEquals("""{"text":"5"}""", last[2].json)
            assertEquals(listOf("Lexi"), store.openTabs())
        }
    }
}
