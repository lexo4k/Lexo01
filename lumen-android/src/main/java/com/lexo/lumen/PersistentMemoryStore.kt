package com.lexo.lumen

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Durable expandable memory. Records grow until real device storage is exhausted. */
internal class PersistentMemoryStore private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "aurion_memory.db", null, 1) {
    companion object {
        @Volatile private var instance: PersistentMemoryStore? = null
        fun get(context: Context): PersistentMemoryStore =
            instance ?: synchronized(this) { instance ?: PersistentMemoryStore(context).also { instance = it } }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE memories (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            kind TEXT NOT NULL, title TEXT NOT NULL, content TEXT NOT NULL,
            fingerprint TEXT NOT NULL UNIQUE, created_at TEXT NOT NULL
        )""".trimIndent())
        db.execSQL("CREATE INDEX memories_kind_created ON memories(kind, id DESC)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    @Synchronized
    fun save(kind: String, title: String, content: String): Boolean {
        val cleanTitle = title.trim().take(240).ifBlank { kind }
        val cleanContent = content.trim().take(100_000)
        require(cleanContent.isNotBlank()) { "A memória precisa ter conteúdo." }
        val fingerprint = sha256(kind + "\u0000" + cleanTitle.lowercase(Locale.ROOT) + "\u0000" + cleanContent.lowercase(Locale.ROOT))
        val values = ContentValues().apply {
            put("kind", kind.take(32)); put("title", cleanTitle); put("content", cleanContent)
            put("fingerprint", fingerprint); put("created_at", now())
        }
        return writableDatabase.insertWithOnConflict("memories", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    @Synchronized
    fun search(query: String, limit: Int = 12): List<String> {
        val terms = query.lowercase(Locale.ROOT).split(Regex("\\W+")).filter { it.length > 2 }.distinct().take(16)
        if (terms.isEmpty()) return emptyList()
        val clauses = terms.joinToString(" OR ") { "(title LIKE ? OR content LIKE ?)" }
        val args = terms.flatMap { listOf("%$it%", "%$it%") }.toTypedArray()
        val rows = mutableListOf<Triple<Int, Long, String>>()
        readableDatabase.rawQuery("SELECT id, title, content FROM memories WHERE $clauses ORDER BY id DESC LIMIT 5000", args).use { cursor ->
            while (cursor.moveToNext()) {
                val title = cursor.getString(1) ?: ""
                val body = cursor.getString(2) ?: ""
                val score = terms.count { (title + " " + body).lowercase(Locale.ROOT).contains(it) }
                rows += Triple(score, cursor.getLong(0), "- $title: $body")
            }
        }
        return rows.sortedWith(compareByDescending<Triple<Int, Long, String>> { it.first }.thenByDescending { it.second })
            .take(limit.coerceIn(1, 50)).map { it.third }
    }

    @Synchronized
    fun deleteMatching(query: String): Int {
        val terms = query.lowercase(Locale.ROOT).split(Regex("\\W+")).filter { it.length > 2 }.distinct().take(16)
        if (terms.isEmpty()) return 0
        val where = terms.joinToString(" AND ") { "(title LIKE ? OR content LIKE ?)" }
        val args = terms.flatMap { listOf("%$it%", "%$it%") }.toTypedArray()
        return writableDatabase.delete("memories", where, args)
    }

    @Synchronized
    fun deleteAll(): Int = writableDatabase.delete("memories", null, null)

    @Synchronized
    fun recent(limit: Int = 30): List<String> {
        val rows = mutableListOf<String>()
        readableDatabase.rawQuery(
            "SELECT title, content FROM memories ORDER BY id DESC LIMIT ?",
            arrayOf(limit.coerceIn(1, 100).toString())
        ).use { cursor ->
            while (cursor.moveToNext()) rows += "- " + cursor.getString(0) + ": " + cursor.getString(1)
        }
        return rows
    }

    @Synchronized
    fun count(): Long = readableDatabase.rawQuery("SELECT COUNT(*) FROM memories", null).use {
        if (it.moveToFirst()) it.getLong(0) else 0L
    }

    @Synchronized
    fun importLegacy(serialized: String): Int {
        val array = try { JSONArray(serialized) } catch (_: Exception) { return 0 }
        var imported = 0
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val text = item.optString("text").ifBlank { item.optString("content") }
            if (text.isNotBlank() && save("legacy", item.optString("title", "Memória importada"), text)) imported++
        }
        return imported
    }

    private fun now(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.ROOT).format(Date())
    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
