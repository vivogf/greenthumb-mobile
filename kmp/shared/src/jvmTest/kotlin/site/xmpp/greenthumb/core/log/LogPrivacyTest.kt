package site.xmpp.greenthumb.core.log

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * 0.9.4 VAL-APP-105: грепер приватности строк лога по исходникам main (не test).
 *
 * Находит каждый вызов `GtLog.info(…)` / `GtLog.warn(…)`, достаёт из аргумента все подстановки
 * (`$x` и `${…}`) и падает, если подстановка может нести секрет:
 *  - слово key / token / cookie / name / note / body / message / toString в выражении;
 *  - сама ошибка целиком (`$e`, `${error}`, `$t`, `$it` …): её toString — это тело ответа у ApiError.
 * Текст-литерал не проверяется: в нём нет данных. Разрешено: `::class.simpleName`,
 * `GtLog.describe(…)` (класс и HTTP-код), имя ключа хранилища `storeKey`.
 * Ложное срабатывание — переименуй переменную или добавь точное исключение в [ALLOWED], не ослабляй regex.
 */
class LogPrivacyTest {

    @Test
    fun log_lines_never_interpolate_secrets_or_raw_errors() {
        val calls = mainSources().flatMap { file -> logCalls(file.readText()).map { file to it } }
        assertTrue(calls.size >= 20, "грепер не нашёл вызовы GtLog (${calls.size}) — сломан путь или разбор")
        val violations = calls.flatMap { (file, argument) ->
            interpolations(argument).filter(::isUnsafe).map { "${file.path}: $it in $argument" }
        }
        if (violations.isNotEmpty()) fail("Небезопасные подстановки в строках лога:\n" + violations.joinToString("\n"))
    }

    @Test
    fun the_grep_catches_the_forbidden_shapes() {
        val bad = listOf(
            "\"x \$e\"", "\"x \${e}\"", "\"x \$error\"", "\"x \$t\"", "\"x \${recoveryKey}\"",
            "\"x \${plant.name}\"", "\"x \${error.message}\"", "\"x \${e.toString()}\"", "\"x \$fcmToken\"",
            "\"x \${row.notes}\"", "\"x \$cookie\"", "\"x \${response.body}\"",
        )
        bad.forEach { argument ->
            assertTrue(interpolations(argument).any(::isUnsafe), "должно быть нарушением: $argument")
        }
        val good = listOf(
            "\"x \${GtLog.describe(error)}\"", "\"x \${e::class.simpleName}\"", "\"x \$storeKey\"",
            "\"x row=\${entry.id} plant=\$plantId status=\${e.status}\"", "\"key change: \${outcome::class.simpleName}\"",
        )
        good.forEach { argument ->
            assertTrue(interpolations(argument).none(::isUnsafe), "ложное срабатывание: $argument")
        }
    }

    @Test
    fun all_greenthumb_lines_go_through_the_helper() {
        val stray = mainSources()
            .filter { !it.name.startsWith("GtLog") }
            .filter { "println(\"GreenThumb" in it.readText() }
        assertEquals(emptyList(), stray.map { it.path }, "println(\"GreenThumb: …\") только через GtLog")
    }

    private fun mainSources(): List<File> {
        // Рабочий каталог jvmTest — kmp/shared.
        val roots = listOf(File("src"), File("../androidApp/src"), File("../desktopApp/src"))
        return roots.filter { it.isDirectory }.flatMap { root ->
            root.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .filter { file -> file.path.split(File.separatorChar).none { it.endsWith("Test") || it == "test" } }
                .toList()
        }
    }

    private companion object {
        val CALL = Regex("""GtLog\.(info|warn)\(""")
        val UNSAFE_WORD = Regex("key|token|cookie|name|note|body|message|tostring", RegexOption.IGNORE_CASE)
        val RAW_ERROR = Regex("e|t|it|ex|[a-z]*(?:[Ee]rror|[Cc]ause|[Ff]ailure|[Tt]hrowable|[Ee]xception)|rejected|corruption|mapped")
        val ALLOWED = listOf("::class.simpleName", "storeKey")
        val DESCRIBE = Regex("""^GtLog\.describe\([A-Za-z_][A-Za-z0-9_]*\)$""")

        /** Аргумент каждого вызова GtLog: от открывающей до парной закрывающей скобки, строки учтены. */
        fun logCalls(source: String): List<String> = CALL.findAll(source).map { match ->
            val start = match.range.last + 1
            source.substring(start, closingParen(source, start))
        }.toList()

        /** Индекс парной `)`; внутри строк скобки не считаются, внутри `${…}` — снова код. */
        fun closingParen(s: String, from: Int): Int {
            var depth = 1
            var i = from
            // Стек режимов: true — внутри строки, false — код внутри ${…}.
            val modes = ArrayDeque<Boolean>()
            var braces = ArrayDeque<Int>()
            var inString = false
            while (i < s.length) {
                val c = s[i]
                if (inString) {
                    when {
                        c == '\\' -> i++
                        c == '"' -> inString = false
                        c == '$' && s.getOrNull(i + 1) == '{' -> {
                            modes.addLast(true); braces.addLast(0); inString = false; i++
                        }
                    }
                } else {
                    when (c) {
                        '"' -> inString = true
                        '{' -> if (braces.isNotEmpty()) braces[braces.lastIndex]++
                        '}' -> if (braces.isNotEmpty()) {
                            if (braces.last() == 0) {
                                braces.removeLast(); inString = modes.removeLast()
                            } else {
                                braces[braces.lastIndex]--
                            }
                        }
                        '(' -> depth++
                        ')' -> if (--depth == 0 && braces.isEmpty()) return i
                    }
                }
                i++
            }
            error("нет парной скобки для вызова GtLog с позиции $from")
        }

        /** Подстановки в строковых литералах аргумента: `$name` и содержимое `${…}`. */
        fun interpolations(argument: String): List<String> {
            val found = mutableListOf<String>()
            var i = 0
            var inString = false
            while (i < argument.length) {
                val c = argument[i]
                if (!inString) {
                    if (c == '"') inString = true
                    i++
                    continue
                }
                when {
                    c == '\\' -> i += 2
                    c == '"' -> { inString = false; i++ }
                    c == '$' && argument.getOrNull(i + 1) == '{' -> {
                        var depth = 1
                        var j = i + 2
                        while (j < argument.length && depth > 0) {
                            if (argument[j] == '{') depth++
                            if (argument[j] == '}') depth--
                            j++
                        }
                        found += argument.substring(i + 2, j - 1)
                        i = j
                    }
                    c == '$' && argument.getOrNull(i + 1)?.let { it.isLetter() || it == '_' } == true -> {
                        var j = i + 1
                        while (j < argument.length && (argument[j].isLetterOrDigit() || argument[j] == '_')) j++
                        found += argument.substring(i + 1, j)
                        i = j
                    }
                    else -> i++
                }
            }
            return found
        }

        fun isUnsafe(expression: String): Boolean {
            val trimmed = expression.trim()
            if (DESCRIBE.matches(trimmed)) return false
            if (RAW_ERROR.matches(trimmed)) return true
            val stripped = ALLOWED.fold(trimmed) { acc, allowed -> acc.replace(allowed, "") }
                .replace(Regex("""GtLog\.describe\([A-Za-z_][A-Za-z0-9_]*\)"""), "")
            return UNSAFE_WORD.containsMatchIn(stripped)
        }
    }
}
