package dev.parley.chat

import org.sqlite.JDBC
import java.nio.file.Path
import java.sql.Connection
import java.util.Properties

/**
 * An account's history in one SQLite file: its chat's lines, its DMs, which DM tabs it had open. Not thread-safe:
 * one thread uses it.
 */
class HistoryStore(file: Path) : AutoCloseable {
    /** A DM as the chat showed it: chat component JSON. */
    data class Row(val time: Long, val json: String)

    /** A line of the chat as it came: [session] when its connection began, [reply] an answer to a command. */
    data class ChatRow(val time: Long, val session: Long, val reply: Boolean, val json: String)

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
                CREATE TABLE IF NOT EXISTS chat (
                  id INTEGER PRIMARY KEY,
                  time INTEGER NOT NULL,
                  session INTEGER NOT NULL,
                  reply INTEGER NOT NULL,
                  json TEXT NOT NULL)
                """.trimIndent(),
            )
            s.execute("CREATE INDEX IF NOT EXISTS chat_by_time ON chat (time)")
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

    fun addChat(rows: List<ChatRow>) {
        db.autoCommit = false
        try {
            db.prepareStatement("INSERT INTO chat (time, session, reply, json) VALUES (?, ?, ?, ?)").use { s ->
                for (r in rows) {
                    s.setLong(1, r.time)
                    s.setLong(2, r.session)
                    s.setInt(3, if (r.reply) 1 else 0)
                    s.setString(4, r.json)
                    s.executeUpdate()
                }
            }
            db.commit()
        } finally {
            db.autoCommit = true
        }
    }

    /** The chat's last [limit] lines, oldest first. */
    fun lastChat(limit: Int): List<ChatRow> {
        val rows = ArrayList<ChatRow>()
        db.prepareStatement("SELECT time, session, reply, json FROM chat ORDER BY id DESC LIMIT ?").use { s ->
            s.setInt(1, limit)
            s.executeQuery().use { r -> while (r.next()) rows += ChatRow(r.getLong(1), r.getLong(2), r.getInt(3) != 0, r.getString(4)) }
        }
        return rows.asReversed()
    }

    /** How many chat lines and DMs it holds. */
    fun counts(): Pair<Long, Long> = db.createStatement().use { s ->
        val chat = s.executeQuery("SELECT COUNT(*) FROM chat").use { it.next(); it.getLong(1) }
        val dms = s.executeQuery("SELECT COUNT(*) FROM messages").use { it.next(); it.getLong(1) }
        chat to dms
    }

    /** Chat lines older than [time] gone; DMs too if [dms]. The file shrinks to what is left. */
    fun forget(time: Long, dms: Boolean) {
        db.prepareStatement("DELETE FROM chat WHERE time < ?").use { it.setLong(1, time); it.executeUpdate() }
        if (dms) db.prepareStatement("DELETE FROM messages WHERE time < ?").use { it.setLong(1, time); it.executeUpdate() }
        db.createStatement().use {
            it.execute("PRAGMA wal_checkpoint(TRUNCATE)")
            it.execute("VACUUM")
        }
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
