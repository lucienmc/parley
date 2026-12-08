package dev.parley.chat

import org.sqlite.JDBC
import java.nio.file.Path
import java.sql.Connection
import java.util.Properties

/** An account's DMs, and which tabs it had open, in a small SQLite file. Not thread-safe: one thread uses it. */
class DmStore(file: Path) : AutoCloseable {
    /** A DM as the chat showed it: chat component JSON. */
    data class Row(val time: Long, val json: String)

    // straight from the driver: DriverManager may not see it through the game's class loader
    private val db: Connection = JDBC().connect("jdbc:sqlite:" + file.toAbsolutePath(), Properties())

    init {
        db.createStatement().use { s ->
            s.execute("PRAGMA journal_mode=WAL")
            s.execute(
                """
                CREATE TABLE IF NOT EXISTS messages (
                  id INTEGER PRIMARY KEY,
                  partner TEXT NOT NULL COLLATE NOCASE,
                  time INTEGER NOT NULL,
                  json TEXT NOT NULL)
                """.trimIndent(),
            )
            s.execute("CREATE INDEX IF NOT EXISTS messages_by_partner ON messages (partner, id)")
            s.execute(
                """
                CREATE TABLE IF NOT EXISTS open_tabs (
                  name TEXT PRIMARY KEY COLLATE NOCASE,
                  opened INTEGER NOT NULL)
                """.trimIndent(),
            )
        }
    }

    fun add(partner: String, time: Long, json: String) {
        db.prepareStatement("INSERT INTO messages (partner, time, json) VALUES (?, ?, ?)").use { s ->
            s.setString(1, partner)
            s.setLong(2, time)
            s.setString(3, json)
            s.executeUpdate()
        }
    }

    /** The last [limit] messages with that player, oldest first. */
    fun last(partner: String, limit: Int): List<Row> {
        val rows = ArrayList<Row>()
        db.prepareStatement("SELECT time, json FROM messages WHERE partner = ? ORDER BY id DESC LIMIT ?").use { s ->
            s.setString(1, partner)
            s.setInt(2, limit)
            s.executeQuery().use { r -> while (r.next()) rows += Row(r.getLong(1), r.getString(2)) }
        }
        return rows.asReversed()
    }

    fun setOpen(name: String, open: Boolean, time: Long) {
        val sql = if (open) {
            "INSERT OR IGNORE INTO open_tabs (name, opened) VALUES (?, ?)"
        } else {
            "DELETE FROM open_tabs WHERE name = ?"
        }
        db.prepareStatement(sql).use { s ->
            s.setString(1, name)
            if (open) s.setLong(2, time)
            s.executeUpdate()
        }
    }

    /** The tabs open when last played, in the order they opened. */
    fun openTabs(): List<String> {
        val names = ArrayList<String>()
        db.createStatement().use { s ->
            s.executeQuery("SELECT name FROM open_tabs ORDER BY opened, rowid").use { r ->
                while (r.next()) names += r.getString(1)
            }
        }
        return names
    }

    override fun close() = db.close()
}
