package com.lexo.lumen

import java.text.Normalizer
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * AURION's first-party, deterministic offline cognition layer.
 *
 * This is not a language model. It handles a small, explicit set of intents locally
 * and returns null for requests that require generative language understanding.
 */
internal object OfflineCore {
    data class Reply(val text: String, val intent: String)

    fun respond(input: String, context: String = ""): Reply? {
        val raw = input.trim()
        if (raw.isEmpty()) return null
        val q = normalize(raw)

        if (q.matches(Regex("^(oi|ola|bom dia|boa tarde|boa noite|e ai|eae|opa|salve)[!. ]*$"))) {
            return Reply("Olá. Sou o AURION. Meu núcleo local está ativo. Posso conversar sobre operações básicas, fazer cálculos e informar o estado deste modo offline.", "greeting")
        }
        if (q.contains("quem e voce") || q == "o que e aurion" || q == "se apresente") {
            return Reply("Sou o AURION. Este aplicativo possui um núcleo local próprio para interpretar algumas solicitações, manter dados no aparelho e coordenar ferramentas. Para respostas abertas e complexas, ainda preciso de um modelo de linguagem local instalado. Não dependo de uma API para as funções básicas deste núcleo.", "identity")
        }
        if (q.contains("que horas") || q == "hora") {
            val now = LocalDateTime.now()
            return Reply("Agora são " + now.format(DateTimeFormatter.ofPattern("HH:mm:ss", Locale("pt", "BR"))) + ".", "time")
        }
        if (q.contains("que dia e hoje") || q.contains("qual a data") || q == "data de hoje") {
            val now = LocalDateTime.now()
            return Reply("Hoje é " + now.format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale("pt", "BR"))) + ".", "date")
        }
        if (q.contains("o que voce consegue fazer") || q == "ajuda" || q == "comandos") {
            return Reply("Neste núcleo local consigo responder saudações, informar data e hora, resolver expressões aritméticas e explicar meu estado. A memória e o histórico ficam no aparelho. Para redigir, analisar assuntos amplos e conversar livremente, instale e prepare um modelo GGUF compatível.", "capabilities")
        }
        if (q.contains("voce esta online") || q.contains("esta funcionando") || q == "status") {
            val modelStatus = if (context.contains("[LOCAL_MODEL_READY]")) "marcado como preparado." else "não confirmado nesta solicitação."
            return Reply("Núcleo local AURION: ativo. Motor determinístico: disponível. Modelo generativo GGUF: " + modelStatus + " Conexão externa não é necessária para as funções básicas.", "status")
        }

        val math = extractMath(raw)
        if (math != null) {
            return try {
                val value = ArithmeticParser(math).parse()
                val formatted = String.format(Locale("pt", "BR"), "%.10f", value)
                    .trimEnd('0').trimEnd(',')
            } catch (_: Exception) {
                return Reply("Não consegui resolver essa expressão. Confira os operadores e os parênteses.", "math_error")
            }.let { Reply("Resultado: $it", "arithmetic") }
        }

        // Retrieve a small matching memory/context excerpt for an explicit recall request.
        if (q.startsWith("o que voce sabe sobre ") || q.startsWith("o que lembra sobre ")) {
            val subject = q.substringAfter("sobre ").trim()
            val lines = context.lines().filter { line ->
                val normalizedLine = normalize(line)
                subject.split(' ').filter { it.length > 2 }.any { normalizedLine.contains(it) }
            }.take(4)
            if (lines.isNotEmpty()) return Reply("Encontrei isto no contexto salvo:\n" + lines.joinToString("\n"), "context_recall")
            return Reply("Não encontrei essa informação no contexto recebido. Não vou inventar uma lembrança.", "context_empty")
        }

        return null
    }

    private fun normalize(value: String): String = Normalizer.normalize(value.lowercase(Locale("pt", "BR")), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("[^a-z0-9+*/().,% -]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun extractMath(input: String): String? {
        val cleaned = normalize(input)
            .replace("quanto e", "").replace("calcule", "").replace("calcular", "")
            .replace("quanto da", "").replace("resolva", "").trim()
            .replace("vezes", "*").replace("multiplicado por", "*")
            .replace("dividido por", "/").replace("mais", "+").replace("menos", "-")
            .replace(" x ", "*").replace(",", ".")
        if (cleaned.isEmpty() || !cleaned.any { it.isDigit() }) return null
        if (!cleaned.matches(Regex("[0-9+*/().% -]+"))) return null
        if (!cleaned.any { it in "+*/%" } && !Regex("\\d\\s*-\\s*\\d").containsMatchIn(cleaned)) return null
        return cleaned
    }

    private class ArithmeticParser(private val source: String) {
        private var pos = 0
        fun parse(): Double {
            val value = expression()
            skipSpaces()
            require(pos == source.length) { "unexpected input" }
            require(value.isFinite()) { "non-finite result" }
            return value
        }
        private fun expression(): Double {
            var value = term()
            while (true) {
                skipSpaces()
                value = when {
                    take('+') -> value + term()
                    take('-') -> value - term()
                    else -> return value
                }
            }
        }
        private fun term(): Double {
            var value = factor()
            while (true) {
                skipSpaces()
                value = when {
                    take('*') -> value * factor()
                    take('/') -> {
                        val divisor = factor()
                        require(divisor != 0.0) { "division by zero" }
                        value / divisor
                    }
                    take('%') -> {
                        val divisor = factor()
                        require(divisor != 0.0) { "division by zero" }
                        value % divisor
                    }
                    else -> return value
                }
            }
        }
        private fun factor(): Double {
            skipSpaces()
            if (take('+')) return factor()
            if (take('-')) return -factor()
            if (take('(')) {
                val value = expression()
                skipSpaces()
                require(take(')')) { "missing closing parenthesis" }
                return value
            }
            val start = pos
            while (pos < source.length && (source[pos].isDigit() || source[pos] == '.')) pos++
            require(pos > start) { "number expected" }
            return source.substring(start, pos).toDouble()
        }
        private fun take(c: Char): Boolean {
            if (pos < source.length && source[pos] == c) { pos++; return true }
            return false
        }
        private fun skipSpaces() { while (pos < source.length && source[pos].isWhitespace()) pos++ }
    }
}
