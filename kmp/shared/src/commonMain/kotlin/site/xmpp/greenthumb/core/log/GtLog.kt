package site.xmpp.greenthumb.core.log

import site.xmpp.greenthumb.core.network.ApiError

/**
 * Единственный хелпер строк лога приложения (0.9.4, VAL-APP-104).
 *
 * Куда идут строки: Android — `android.util.Log` с тегом [TAG] (logcat),
 * JVM и iOS — stdout строкой `GreenThumb: …`. Crashlytics строки НЕ получает:
 * отчёты о сбоях не связаны с аккаунтом (docs/privacy.html, решение Ray 2026-12-07).
 *
 * Что можно писать: класс ошибки (`e::class.simpleName`), HTTP-код, метод и путь без query,
 * id растений и строк очереди, счётчики, имена ключей хранилища. Что нельзя никогда:
 * ключ восстановления, cookie/сессию, push-токены, имена/заметки растений, тела ответов
 * и `ApiError.toString()` (в нём тело). Правило проверяет `LogPrivacyTest` по исходникам main.
 *
 * Сбой самого приёмника глотается: строка лога не должна ронять приложение.
 */
object GtLog {
    const val TAG = "GreenThumb"

    enum class Level { INFO, WARN }

    /** Приёмник строк. Тесты подменяют его через [sink] и возвращают [platformLogSink]. */
    fun interface Sink {
        fun write(level: Level, event: String)
    }

    /** Текущий приёмник; по умолчанию платформенный. Меняют только тесты. */
    var sink: Sink = platformLogSink()

    /**
     * Безопасная подпись ошибки для строки лога: класс и, для [ApiError.Client]/[ApiError.Server],
     * HTTP-код. Тело ответа и `toString()` ошибки сюда не попадают никогда.
     */
    fun describe(error: Throwable): String = when (error) {
        is ApiError.Client -> "Client ${error.status}"
        is ApiError.Server -> "Server ${error.status}"
        else -> error::class.simpleName ?: "Throwable"
    }

    fun info(event: String) = emit(Level.INFO, event)

    fun warn(event: String) = emit(Level.WARN, event)

    private fun emit(level: Level, event: String) {
        try {
            sink.write(level, event)
        } catch (_: Throwable) {
            // Лог — не путь данных: сбой приёмника не должен менять поведение приложения.
        }
    }
}

/** Платформенный приёмник: Android → logcat, JVM/iOS → stdout. */
expect fun platformLogSink(): GtLog.Sink
