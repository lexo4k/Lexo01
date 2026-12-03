package ai.aurion

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class ChatLine(val role: String, val text: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AurionScreen() }
    }
}

@Composable
private fun AurionScreen() {
    val context = LocalContext.current
    val store = remember { MemoryStore(context.applicationContext) }
    var input by remember { mutableStateOf("") }
    var lines by remember { mutableStateOf(listOf(ChatLine("aurion", "AURION iniciado. A memória local está ativa neste aparelho."))) }
    var memoryCount by remember { mutableIntStateOf(store.count()) }
    var searching by remember { mutableStateOf(false) }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Text("AURION", style = MaterialTheme.typography.headlineLarge)
                Text("Núcleo local • memória persistente", color = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.height(8.dp))
                Text("Memórias gravadas: $memoryCount", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(12.dp))
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), reverseLayout = true) {
                    items(lines.reversed()) { line ->
                        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Column(Modifier.padding(12.dp)) {
                                Text(if (line.role == "user") "VOCÊ" else "AURION", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.height(4.dp))
                                Text(line.text)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Escreva uma mensagem ou algo para guardar") },
                    minLines = 2
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val message = input.trim()
                        if (message.isNotEmpty()) {
                            store.save("user", message)
                            val reply = localReply(message, store)
                            store.save("aurion", reply)
                            lines = lines + ChatLine("user", message) + ChatLine("aurion", reply)
                            memoryCount = store.count()
                            input = ""
                        }
                    }, modifier = Modifier.weight(1f)) { Text("Enviar e guardar") }
                    OutlinedButton(onClick = { searching = !searching }) { Text("Memória") }
                }
                if (searching) {
                    Spacer(Modifier.height(8.dp))
                    Text("Para recuperar, escreva uma palavra-chave no campo e toque em Memória.")
                    OutlinedButton(onClick = {
                        val q = input.trim()
                        val found = store.search(q)
                        val answer = if (found.isEmpty()) "Não encontrei registros contendo: $q" else
                            found.joinToString("\n\n") { "• [${it.role}] ${it.text}" }
                        lines = lines + ChatLine("aurion", answer)
                    }, enabled = input.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Pesquisar memórias") }
                }
            }
        }
    }
}

private fun localReply(message: String, store: MemoryStore): String {
    val lower = message.lowercase()
    return when {
        lower.startsWith("lembre") || lower.startsWith("guarde") || lower.startsWith("anote") ->
            "Registrei essa informação no banco local do AURION. Ela permanece salva após fechar o aplicativo."
        lower.contains("o que você lembra") || lower.contains("minhas memórias") ->
            "Tenho ${store.count()} registros locais. Use Memória e pesquise por uma palavra-chave para recuperar conteúdo."
        else ->
            "Recebi e gravei sua mensagem na memória local. Este núcleo ainda não contém um modelo de linguagem offline; por enquanto, não vou fingir que gerei uma resposta inteligente. A próxima etapa é integrar um runtime de inferência compatível com o hardware."
    }
}
