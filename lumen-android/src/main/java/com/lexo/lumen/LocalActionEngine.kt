package com.lexo.lumen

import android.content.Context
import android.os.Build
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Small, auditable local tool surface for the AURION agent.
 * Only reversible/local actions are exposed here; no arbitrary shell, app control,
 * messaging, purchases, or network side effects.
 */
internal object LocalActionEngine {
    private const val PREFS = "aurion_agent_state"
    private const val MAX_TEXT = 8000
    private const val MAX_TASK_RECORDS = 250

    data class ToolCall(val name: String, val arguments: JSONObject)

    fun execute(context: Context, call: ToolCall): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return when (call.name) {
            "memory.remember" -> {
                val title = call.arguments.optString("title").trim().take(240)
                val content = call.arguments.optString("content").trim().take(100_000)
                require(content.isNotBlank()) { "A memória precisa ter conteúdo." }
                val saved = PersistentMemoryStore.get(context).save("fact", title, content)
                if (saved) "Memória salva no banco persistente do AURION."
                else "Essa informação já estava registrada na memória persistente."
            }
            "memory.search" -> {
                val query = call.arguments.optString("query").trim()
                require(query.isNotBlank()) { "Informe o que deseja recuperar." }
                val matches = PersistentMemoryStore.get(context).search(query, 20)
                if (matches.isEmpty()) "Nenhuma memória correspondeu à busca."
                else matches.joinToString("\n")
            }
            "memory.stats" -> "Memórias persistentes registradas: " + PersistentMemoryStore.get(context).count() + "."
            "task.create" -> {
                val title = call.arguments.optString("title").trim().take(180)
                val description = call.arguments.optString("description").trim().take(1200)
                require(title.isNotBlank()) { "A tarefa precisa de um título." }
                val tasks = read(prefs.getString("tasks", "[]"))
                val id = UUID.randomUUID().toString().take(8)
                tasks.put(JSONObject().put("id", id).put("title", title).put("description", description).put("status", "open").put("created_at", now()))
                prefs.edit().putString("tasks", trim(tasks).toString()).apply()
                "Tarefa criada localmente: [$id] $title"
            }
            "task.list" -> {
                val tasks = read(prefs.getString("tasks", "[]"))
                val openOnly = call.arguments.optBoolean("open_only", false)
                val selected = (0 until tasks.length()).map { tasks.getJSONObject(it) }
                    .filter { !openOnly || it.optString("status") == "open" }.takeLast(50)
                if (selected.isEmpty()) "Não há tarefas registradas."
                else selected.joinToString("\n") { "- [${it.optString("id")}] ${it.optString("title")} — ${it.optString("status")}" }
            }
            "task.complete" -> {
                val id = call.arguments.optString("id").trim()
                require(id.isNotBlank()) { "Informe o identificador da tarefa." }
                val tasks = read(prefs.getString("tasks", "[]"))
                var found = false
                for (i in 0 until tasks.length()) {
                    val item = tasks.getJSONObject(i)
                    if (item.optString("id") == id) {
                        item.put("status", "completed").put("completed_at", now())
                        found = true
                        break
                    }
                }
                if (found) prefs.edit().putString("tasks", tasks.toString()).apply()
                if (found) "Tarefa $id marcada como concluída." else "Não encontrei a tarefa $id."
            }
            "artifact.save" -> {
                val name = call.arguments.optString("name", "criacao-aurion.md")
                val content = call.arguments.optString("content").take(MAX_TEXT)
                ArtifactStore.save(context, name, content)
            }
            "system.time" -> "Data e hora local: ${now()}."
            "system.device" -> {
                val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                val memory = android.app.ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo)
                "Dispositivo Android ${Build.MANUFACTURER} ${Build.MODEL}; Android ${Build.VERSION.RELEASE}; RAM física ${memory.totalMem / 1_000_000_000.0} GB; RAM disponível ${memory.availMem / 1_000_000_000.0} GB; armazenamento de modelos: ${context.getExternalFilesDir("models")?.absolutePath ?: "interno"}."
            }
            else -> throw IllegalArgumentException("Ferramenta local não permitida: ${call.name}")
        }
    }

    fun parseToolCall(raw: String): ToolCall? {
        val trimmed = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return try {
            val json = JSONObject(trimmed.substring(start, end + 1))
            val name = json.optString("tool")
            val args = json.optJSONObject("arguments") ?: JSONObject()
            if (name.isBlank()) null else ToolCall(name, args)
        } catch (_: Exception) { null }
    }

    fun relevantMemories(context: Context, query: String, limit: Int = 8): String {
        val store = PersistentMemoryStore.get(context)
        val memoryPrefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val legacy = memoryPrefs.getString("memories", "[]")
        if (!memoryPrefs.getBoolean("legacy_memory_imported_v1", false)) {
            if (!legacy.isNullOrBlank() && legacy != "[]") store.importLegacy(legacy)
            memoryPrefs.edit().putBoolean("legacy_memory_imported_v1", true).apply()
        }
        val durable = store.search(query, limit).joinToString("\n")
        if (durable.isNotBlank()) return durable.take(8000)
        val terms = query.lowercase(Locale.ROOT).split(Regex("\\W+")).filter { it.length > 2 }.toSet()
        if (terms.isEmpty()) return ""
        val records = read(legacy)
        return (0 until records.length()).mapNotNull { index ->
            val item = records.optJSONObject(index) ?: return@mapNotNull null
            val title = item.optString("title")
            val content = item.optString("content")
            val searchable = (title + " " + content).lowercase(Locale.ROOT)
            val score = terms.count { searchable.contains(it) }
            if (score > 0) Triple(score, title, content) else null
        }.sortedByDescending { it.first }.take(limit)
            .joinToString("\n") { "- " + it.second + ": " + it.third }.take(8000)
    }

    private fun read(value: String?): JSONArray = try { JSONArray(value ?: "[]") } catch (_: Exception) { JSONArray() }
    private fun trim(array: JSONArray): JSONArray {
        val out = JSONArray()
        for (i in (array.length() - MAX_TASK_RECORDS).coerceAtLeast(0) until array.length()) out.put(array.getJSONObject(i))
        return out
    }
    private fun now(): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale("pt", "BR")).format(Date())
}
