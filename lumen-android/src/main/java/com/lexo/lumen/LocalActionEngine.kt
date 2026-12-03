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
    private const val MAX_RECORDS = 250
    private const val MAX_TEXT = 8000

    data class ToolCall(val name: String, val arguments: JSONObject)

    fun execute(context: Context, call: ToolCall): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return when (call.name) {
            "memory.remember" -> {
                val title = call.arguments.optString("title").trim().take(120)
                val content = call.arguments.optString("content").trim().take(MAX_TEXT)
                require(content.isNotBlank()) { "A memória precisa ter conteúdo." }
                val records = read(prefs.getString("memories", "[]"))
                val fingerprint = content.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
                if ((0 until records.length()).any { i -> records.optJSONObject(i)?.optString("content")?.lowercase(Locale.ROOT)?.replace(Regex("\\s+"), " ") == fingerprint }) {
                    "Essa memória já estava registrada."
                } else {
                    records.put(JSONObject().put("id", UUID.randomUUID().toString()).put("title", title).put("content", content).put("created_at", now()))
                    prefs.edit().putString("memories", trim(records).toString()).apply()
                    "Memória salva no armazenamento local do AURION."
                }
            }
            "memory.search" -> {
                val query = call.arguments.optString("query").trim().lowercase(Locale.ROOT)
                require(query.isNotBlank()) { "Informe o que deseja recuperar." }
                val terms = query.split(Regex("\\W+")).filter { it.length > 1 }.toSet()
                val memoryRecords = read(prefs.getString("memories", "[]"))
                val matches = (0 until memoryRecords.length()).mapNotNull { index ->
                    val item = memoryRecords.optJSONObject(index) ?: return@mapNotNull null
                    val body = (item.optString("title") + " " + item.optString("content")).lowercase(Locale.ROOT)
                    val score = terms.count { body.contains(it) }
                    if (score > 0) score to item else null
                }.sortedByDescending { it.first }.take(8)
                if (matches.isEmpty()) "Nenhuma memória local correspondeu à busca."
                else matches.joinToString("\\n") { (_, item) -> "- ${item.optString("title")}: ${item.optString("content")}" }
            }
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
                else selected.joinToString("\\n") { "- [${it.optString("id")}] ${it.optString("title")} — ${it.optString("status")}" }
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

    fun relevantMemories(context: Context, query: String, limit: Int = 5): String {
        val terms = query.lowercase(Locale.ROOT).split(Regex("\\W+")).filter { it.length > 2 }.toSet()
        if (terms.isEmpty()) return ""
        val records = read(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("memories", "[]"))
        return (0 until records.length()).mapNotNull { index ->
            val item = records.optJSONObject(index) ?: return@mapNotNull null
            val title = item.optString("title")
            val content = item.optString("content")
            val searchable = (title + " " + content).lowercase(Locale.ROOT)
            val score = terms.count { searchable.contains(it) }
            if (score > 0) Triple(score, title, content) else null
        }.sortedByDescending { it.first }.take(limit)
            .joinToString("\\n") { "- ${it.second}: ${it.third}" }
            .take(4000)
    }

    private fun read(value: String?): JSONArray = try { JSONArray(value ?: "[]") } catch (_: Exception) { JSONArray() }
    private fun trim(array: JSONArray): JSONArray {
        val out = JSONArray()
        for (i in (array.length() - MAX_RECORDS).coerceAtLeast(0) until array.length()) out.put(array.getJSONObject(i))
        return out
    }
    private fun now(): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale("pt", "BR")).format(Date())
}
