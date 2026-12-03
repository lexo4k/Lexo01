package ai.aurion

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class MemoryEntry(val id: Long, val role: String, val text: String, val createdAt: Long)

class MemoryStore(context: Context) : SQLiteOpenHelper(context, "aurion_memory.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE memories (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                role TEXT NOT NULL,
                body TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX memories_created_at ON memories(created_at DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Future migrations must be additive; never silently erase user memories.
    }

    fun save(role: String, text: String): Long {
        require(role == "user" || role == "aurion")
        val values = ContentValues().apply {
            put("role", role)
            put("body", text.trim())
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insertOrThrow("memories", null, values)
    }

    fun recent(limit: Int = 100): List<MemoryEntry> {
        val result = mutableListOf<MemoryEntry>()
        readableDatabase.rawQuery(
            "SELECT id, role, body, created_at FROM memories ORDER BY created_at DESC LIMIT ?",
            arrayOf(limit.coerceIn(1, 500).toString())
        ).use { c ->
            while (c.moveToNext()) result += MemoryEntry(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3))
        }
        return result
    }

    fun search(query: String, limit: Int = 20): List<MemoryEntry> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val result = mutableListOf<MemoryEntry>()
        readableDatabase.rawQuery(
            "SELECT id, role, body, created_at FROM memories WHERE body LIKE ? ORDER BY created_at DESC LIMIT ?",
            arrayOf("%$clean%", limit.coerceIn(1, 100).toString())
        ).use { c ->
            while (c.moveToNext()) result += MemoryEntry(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3))
        }
        return result
    }

    fun count(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM memories", null).use {
        if (it.moveToFirst()) it.getInt(0) else 0
    }
}
