package site.xmpp.greenthumb.core.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.cookies.AcceptAllCookiesStorage
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.cookies.CookiesStorage
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.utils.unwrapCancellationException
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import site.xmpp.greenthumb.core.log.GtLog

/**
 * Метка контекста вызывающего: его отмена отменяет и запрос в полёте. Без метки запрос
 * доживает до ответа или таймаута, даже если вызывающий уже отменён (так ведут себя все
 * прежние вызовы). Экспорт данных ставит метку, чтобы отмена не ждала загрузку фото.
 */
public object FollowCallerCancellation : AbstractCoroutineContextElement(FollowCallerCancellationKey)

private object FollowCallerCancellationKey : CoroutineContext.Key<FollowCallerCancellation>

/**
 * Базовый URL API; значение из RN `lib/constants.ts:1`.
 * Override для desktop-харнесса/тестовых прогонов: env `GT_BASE_URL`
 * (читается в jvmMain-инициализаторе; common-дефолт — прод-RN-значение).
 */
expect val API_BASE_URL: String

/**
 * Дедлайн запроса, мс; дефолт `baseFetch` (`lib/api.ts:40`),
 * ни один вызов его не переопределяет.
 */
const val REQUEST_TIMEOUT_MILLIS: Long = 10_000L

/**
 * Обёртка над Ktor HttpClient; порт `lib/api.ts` (baseFetch/apiRequest/apiFetch).
 *
 * Конфигурация — architecture.md §5, дословно из плана Stage 2 п.2:
 *  - `defaultRequest` на [API_BASE_URL] — вызывающие передают только путь `/api/...`;
 *  - таймаут [REQUEST_TIMEOUT_MILLIS] (HttpTimeout);
 *  - `HttpCookies(AcceptAllCookiesStorage())` — cookie-сессии ТОЛЬКО в памяти,
 *    как cookie RN в памяти (`lib/api.ts:26-28`); новый клиент = новая сессия;
 *  - `ContentNegotiation(Json { ignoreUnknownKeys = true })`;
 *  - `expectSuccess = false` — статусы обрабатываем сами, не через ClientRequestException;
 *  - `Logging` при debugLogging — только desktop-харнесс (отладка агентом).
 *
 * Два уровня доступа (смешивать нельзя — architecture.md §5):
 *  - [raw] возвращает [HttpResponse] НЕ бросая на не-OK статус — поведение `baseFetch`,
 *    на которое опирается initSession (401 → пробуем recovery key; иной не-OK → ничего
 *    не делаем и ключ храним; `contexts/AuthContext.tsx:53-66`). Транспортные сбои
 *    (сеть/таймаут) он, как и `baseFetch`, бросает — но уже как [ApiError];
 *  - [request] бросает [ApiError] по правилам `lib/api.ts:19-29` — поведение
 *    `apiRequest`/`apiFetch` (`lib/api.ts:86-102`).
 *
 * Восстановление сессии на 401 (Stage 2 п.7, осознанное улучшение относительно RN,
 * где 401 в рантайме не обрабатывался): 401 на любой запрос → одна попытка re-login
 * сохранённым recovery key ([SessionRecoveryProvider]) + повтор исходного запроса;
 * второй 401 — сброс сессии, экран входа. Это не retry: повторов по сетевым ошибкам
 * нет (`retry: false` в RN `lib/queryClient.ts:32,35` сохраняется), восстановление
 * срабатывает только на 401.
 *
 * Движки: okhttp в androidMain, cio в jvmMain (пин Ktor 3.5.2).
 */
class ApiClient(
    debugLogging: Boolean,
    engineFactory: HttpClientEngineFactory<*>,
    recoveryProvider: SessionRecoveryProvider,
    private val session: AccountSession = AccountSession(),
) {
    constructor(
        engineFactory: HttpClientEngineFactory<*>,
        recoveryProvider: SessionRecoveryProvider,
    ) : this(debugLogging = false, engineFactory = engineFactory, recoveryProvider = recoveryProvider)

    constructor(
        engineFactory: HttpClientEngineFactory<*>,
        recoveryProvider: SessionRecoveryProvider,
        session: AccountSession,
    ) : this(
        debugLogging = false,
        engineFactory = engineFactory,
        recoveryProvider = recoveryProvider,
        session = session,
    )

    constructor(engineFactory: HttpClientEngineFactory<*>) : this(engineFactory, NoSessionRecoveryProvider)

    /**
     * Тестовый конструктор: готовый движок (MockEngine в jvmTest) вместо фабрики.
     * Прода не пользуется; фабрика-обёртка отдаёт движок как есть.
     */
    internal constructor(engine: io.ktor.client.engine.HttpClientEngine) :
        this(debugLogging = false, engineFactory = EngineInstanceFactory(engine), recoveryProvider = NoSessionRecoveryProvider)

    internal constructor(
        engine: io.ktor.client.engine.HttpClientEngine,
        recoveryProvider: SessionRecoveryProvider,
    ) : this(debugLogging = false, engineFactory = EngineInstanceFactory(engine), recoveryProvider = recoveryProvider)

    internal constructor(
        engine: io.ktor.client.engine.HttpClientEngine,
        recoveryProvider: SessionRecoveryProvider,
        session: AccountSession,
    ) : this(
        debugLogging = false,
        engineFactory = EngineInstanceFactory(engine),
        recoveryProvider = recoveryProvider,
        session = session,
    )

    private val cookies = ResettableCookieStorage()

    /** Родитель запросов. [endSession] отменяет детей, не сам supervisor. */
    private val requests = SupervisorJob()

    val client: HttpClient = HttpClient(engineFactory) { configureCommon(debugLogging, cookies = cookies) }

    /** Восстановление сессии на 401 (Stage 2 п.7): провайдер ключа + сериализация попыток. */
    private val recoveryProvider: SessionRecoveryProvider = recoveryProvider
    private val recoveryMutex = Mutex()

    /**
     * Базовый запрос; НЕ бросает на не-OK статус — поведение `baseFetch`.
     * 401 запускает восстановление сессии: одна попытка re-login сохранённым
     * ключом ([recoverAndRetry]) + повтор исходного запроса; второй 401 — сброс
     * сессии ([SessionRecoveryProvider.onSessionReset]) и 401 наверх. Сам
     * `/api/auth/login-recovery` от восстановления исключён: 401 на него —
     * «явный 401» для initSession/экрана входа (M3), повтор чужим ключом был бы
     * ошибкой. Транспортный сбой (сеть/таймаут) бросается как
     * [ApiError.Network]/[ApiError.Timeout]; чистая отмена корутины
     * ([CancellationException] без причины) пробрасывается как есть.
     */
    suspend fun raw(
        method: HttpMethod,
        path: String,
        body: String? = null,
        timeoutMillis: Long? = null,
        headers: Map<String, String> = emptyMap(),
    ): HttpResponse {
        val stamp = session.current()
        val caller = currentCoroutineContext()
        val context = requests + CookieEpoch(stamp)
        if (caller[FollowCallerCancellationKey] == null) {
            return withContext(context) { exchange(method, path, body, timeoutMillis, headers) }
        }
        // Job запроса — ребёнок [requests], поэтому отмена вызывающего сама до него не доходит:
        // вызывающий ждёт ответа отменяемо и при своей отмене отменяет запрос.
        val call = CoroutineScope(context + (caller[ContinuationInterceptor] ?: EmptyCoroutineContext)).async {
            exchange(method, path, body, timeoutMillis, headers)
        }
        try {
            return call.await()
        } catch (cancellation: CancellationException) {
            call.cancel(cancellation)
            throw cancellation
        }
    }

    private suspend fun exchange(
        method: HttpMethod,
        path: String,
        body: String?,
        timeoutMillis: Long?,
        headers: Map<String, String>,
    ): HttpResponse {
        val first = requestMapped(method, path, body, timeoutMillis, headers)
        if (first.status.value != 401 || path == LOGIN_RECOVERY_PATH) return first

        // Восстановление сессии (только на 401): re-login сохранённым ключом,
        // затем повтор исходного запроса. Не retry — сетевые ошибки сюда не входят.
        return recoverAndRetry(method, path, body, timeoutMillis, headers) ?: first
    }

    /**
     * Бросающий уровень: не-OK статус → [ApiError.fromStatus] (тело ответа — в
     * [ApiError.Client.body]/[ApiError.Server.body], как `toApiError` в `lib/api.ts:16-29`);
     * транспорт/таймаут уже промаплены в [raw]. 401 наверх — значит восстановление
     * не состоялось (ключа нет или сессия не ожила). Поведение `apiRequest`/`apiFetch`.
     */
    suspend fun request(
        method: HttpMethod,
        path: String,
        body: String? = null,
        timeoutMillis: Long? = null,
        headers: Map<String, String> = emptyMap(),
    ): HttpResponse {
        val response = raw(method, path, body, timeoutMillis, headers)
        val status = response.status.value
        if (status in 200..299) return response
        throw ApiError.fromStatus(status, response.bodyOrEmpty())
    }

    /**
     * Смена сессии (Stage 4 п.5): новый session-id, отмена чужих запросов,
     * пустое cookie-хранилище. Текущий вызов (401-сброс изнутри [raw]) не
     * отменяется — иначе восстановление сессии не смогло бы вернуть 401.
     */
    suspend fun endSession() {
        val next = session.advance()
        cancelOtherRequests(currentCoroutineContext()[Job])
        cookies.openFor(next)
    }

    fun close() {
        requests.cancel()
        client.close()
        cookies.close()
    }

    /**
     * Отменяет запросы, кроме того, изнутри которого вызван сброс (401).
     * Job запроса — ребёнок [requests], не job вызывающего: отмена не
     * срывает корутину, которая сама меняет сессию.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun cancelOtherRequests(caller: Job?) {
        requests.children.toList().forEach { child ->
            if (caller == null || (caller != child && !caller.isChildOf(child))) {
                child.cancel(SessionSuperseded())
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun Job.isChildOf(ancestor: Job): Boolean {
        var current: Job? = this
        while (current != null) {
            if (current == ancestor) return true
            current = current.parent
        }
        return false
    }

    /**
     * Одна попытка восстановления сессии (Stage 2 п.7) + повтор исходного запроса.
     * POST /api/auth/login-recovery сохранённым ключом; 200 — cookie обновлена
     * ([retryAfterRelogin]); явный 401 — «второй 401»: сброс сессии
     * ([SessionRecoveryProvider.onSessionReset]) без повторного входа — экран входа;
     * прочие сбои — ключ НЕ трогается (parity initSession: только явный 401 чистит
     * ключ). Concurrent 401 сериализуются mutex-ом: каждый запрос делает ровно одну
     * свою попытку re-login.
     *
     * @return результат повтора исходного запроса либо null, если повтора не было
     *   (ключа нет или re-login дал 401) — тогда caller отдаёт исходный 401.
     * @throws ApiError транспортный сбой или не-401 статус любого из шагов
     *   (в т.ч. повтора) — parity `baseFetch`: сеть/таймаут/серверный сбой
     *   бросаются, не «съедаются».
     */
    private suspend fun recoverAndRetry(
        method: HttpMethod,
        path: String,
        body: String?,
        timeoutMillis: Long?,
        headers: Map<String, String>,
    ): HttpResponse? = recoveryMutex.withLock {
        // Every held key in order (confirmed, then pending); the next one only after a 401.
        val keys = recoveryProvider.getRecoveryKeys()
        // Строки лога: путь без query и число слотов, сами ключи — никогда.
        val logPath = path.substringBefore('?')
        val slots = keys.size
        if (keys.isEmpty()) return@withLock null
        GtLog.info("relogin after 401 on $logPath: slots=$slots")
        for ((slot, key) in keys.withIndex()) {
            val login = requestMapped(HttpMethod.Post, LOGIN_RECOVERY_PATH, json.encodeToString(RecoveryKeyRequest(key)))
            when (login.status.value) {
                in 200..299 -> {
                    // A pending key that worked is the account's key now (the manager promotes it).
                    recoveryProvider.onReloginSucceeded(key)
                    GtLog.info("relogin slot=$slot ok, retrying $logPath")
                    val retry = retryAfterRelogin(method, path, body, timeoutMillis, headers)
                    if (retry.status.value == 401) {
                        GtLog.warn("relogin slot=$slot: retry of $logPath got 401 again, session ends")
                        // Второй 401 (вторая ветка): re-login удался, но повтор снова
                        // 401 — сессия не ожила. The server just accepted the key, so only the
                        // session ends; the key stays (erased only on a 401 from login-recovery).
                        recoveryProvider.onSessionLost()
                    }
                    return@withLock retry
                }
                401 -> {
                    GtLog.info("relogin slot=$slot rejected: 401")
                    continue
                }
                else -> {
                    GtLog.warn("relogin slot=$slot failed on $logPath: status=${login.status.value}")
                    // Не-401 сбой re-login (4xx/5xx): ключ НЕ трогается; наверх уходит
                    // ошибка re-login («сервис недоступен»), НЕ исходный 401 — иначе
                    // серверный сбой выглядел бы как «неверный ключ» (пarity-ловушка
                    // квот Neon; только явный 401 = неверный ключ).
                    throw ApiError.fromStatus(login.status.value, login.bodyOrEmpty())
                }
            }
        }
        // Второй 401 на каждый ключ: сброс сессии, экран входа; сам re-login не рекурсивен.
        GtLog.warn("relogin: all $slots slots rejected, signing out")
        recoveryProvider.onRecoveryKeysRejected(keys)
        null
    }

    /** Повтор исходного запроса после успешного re-login (уже внутри mutex). */
    private suspend fun retryAfterRelogin(
        method: HttpMethod,
        path: String,
        body: String?,
        timeoutMillis: Long?,
        headers: Map<String, String>,
    ): HttpResponse = requestMapped(method, path, body, timeoutMillis, headers)

    /**
     * Один запрос через [client] с маппингом транспорта ([transportFailure]): сеть/таймаут →
     * [ApiError.Network]/[ApiError.Timeout]. Чистая отмена корутины пробрасывается как есть
     * ([mapTransportException] возвращает её саму); отмена с сетевой причиной маппится.
     */
    private suspend fun requestMapped(
        method: HttpMethod,
        path: String,
        body: String? = null,
        timeoutMillis: Long? = null,
        headers: Map<String, String> = emptyMap(),
    ): HttpResponse = try {
        requestVia(client, method, path, body, timeoutMillis, headers)
    } catch (cause: Throwable) {
        throw transportFailure(method, path, cause)
    }

    /** Тело ответа для [ApiError.fromStatus] или пустая строка, если его не прочитать. */
    private suspend fun HttpResponse.bodyOrEmpty(): String =
        try {
            bodyAsText()
        } catch (_: Throwable) {
            ""
        }

    /**
     * [mapTransportException] плюс строка лога (0.9.4, VAL-APP-104), если вышла сетевая
     * ошибка: метод, путь без query, Network|Timeout и класс корневой причины.
     * Чистая отмена корутины в лог не идёт.
     */
    private fun transportFailure(method: HttpMethod, path: String, cause: Throwable): Throwable {
        val mapped = mapTransportException(cause)
        if (mapped === ApiError.Network || mapped === ApiError.Timeout) {
            GtLog.warn(
                "http ${method.value} ${path.substringBefore('?')}: ${GtLog.describe(mapped)}" +
                    " root=${rootCause(cause)::class.simpleName}",
            )
        }
        return mapped
    }

    companion object {
        /** Путь re-login для восстановления сессии (та же таблица контракта). */
        internal const val LOGIN_RECOVERY_PATH: String = "/api/auth/login-recovery"

        /** Тело re-login (GreenThumbApi использует свою приватную копию того же формата). */
        @kotlinx.serialization.Serializable
        internal data class RecoveryKeyRequest(
            @kotlinx.serialization.SerialName("recoveryKey") val recoveryKey: String,
        )

        /**
         * Единый Json-инстанс: тот же формат, что установлен в ContentNegotiation.
         * `encodeDefaults = false` — механизм «Absent не пишется» в [Patch] (VAL-NET-005):
         * поле-дефолт `Patch.Absent` не попадает в провод, `Value`/`Null` — попадают.
         * `ignoreUnknownKeys = true` — сервер добавляет новые поля без слома клиента.
         * `explicitNulls = false` — nullability-дефолты (PlantDto-конверты) тоже
         * не пишутся; явные `null` приходят через Patch.Null (пишется декодером).
         */
        val json: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
            explicitNulls = false
        }

        /** Фабрика-обёртка готового движка (тестовый путь MockEngine). */
        internal class EngineInstanceFactory(
            private val engine: io.ktor.client.engine.HttpClientEngine,
        ) : HttpClientEngineFactory<io.ktor.client.engine.HttpClientEngineConfig> {
            override fun create(block: io.ktor.client.engine.HttpClientEngineConfig.() -> Unit): io.ktor.client.engine.HttpClientEngine = engine
        }

        /** Общая конфигурация; вынесена для переиспользования в тестах. */
        internal fun HttpClientConfig<*>.configureCommon(
            debugLogging: Boolean,
            requestTimeoutMillisOverride: Long? = null,
            cookies: CookiesStorage = AcceptAllCookiesStorage(),
        ) {
            expectSuccess = false
            defaultRequest {
                url(API_BASE_URL)
            }
            install(HttpTimeout) {
                requestTimeoutMillis = requestTimeoutMillisOverride ?: REQUEST_TIMEOUT_MILLIS
            }
            install(HttpCookies) {
                storage = cookies
            }
            install(ContentNegotiation) {
                json(ApiClient.json)
            }
            if (debugLogging) {
                install(Logging) {
                    level = LogLevel.ALL
                }
            }
        }

        /** Единая механика запроса поверх готового [HttpClient] (для raw и тестов). */
        internal suspend fun requestVia(
            client: HttpClient,
            method: HttpMethod,
            path: String,
            body: String? = null,
            timeoutMillis: Long? = null,
            headers: Map<String, String> = emptyMap(),
        ): HttpResponse = client.request { applyRequest(method, path, body, timeoutMillis, headers) }

        /**
         * Маппинг транспортных исключений в [ApiError] — порт catch-блока `baseFetch`
         * (`lib/api.ts:57-64`: AbortError → timeout, TypeError → network).
         *
         * Осознанное отличие от RN (план Stage 2 п.1): `CancellationException` наверх
         * как ApiError не идёт — в Ktor отмена корутины не есть таймаут. Чистая отмена
         * (без причины) пробрасывается как есть; отмена-таймаут (HttpTimeout отменяет
         * job запроса с [HttpRequestTimeoutException] в причине) мапится в
         * [ApiError.Timeout]. Connect/socket-таймауты движка мапятся по факту типа;
         * прочее (в т.ч. DNS-отказ) — [ApiError.Network].
         */
        internal fun mapTransportException(cause: Throwable): Throwable {
            if (cause is ApiError) return cause
            if (cause is CancellationException) {
                val root = cause.unwrapCancellationException()
                if (root is CancellationException) return cause
                return asTimeoutOrNetwork(root)
            }
            return asTimeoutOrNetwork(cause)
        }

        /** Самая глубокая причина цепочки (для строки лога: только её класс). */
        private fun rootCause(cause: Throwable): Throwable {
            var current = cause
            while (true) {
                val next = current.cause ?: return current
                if (next === current) return current
                current = next
            }
        }

        private fun asTimeoutOrNetwork(cause: Throwable): Throwable =
            if (hasTimeoutCause(cause)) ApiError.Timeout else ApiError.Network

        private fun hasTimeoutCause(cause: Throwable): Boolean {
            var current: Throwable? = cause
            while (current != null) {
                if (current is HttpRequestTimeoutException ||
                    current is ConnectTimeoutException ||
                    current is SocketTimeoutException
                ) {
                    return true
                }
                current = current.cause
            }
            return false
        }

        /**
         * Общая механика запроса: метод, путь (URL сливается с базой в DefaultRequest),
         * тело и Content-Type. Выделена, чтобы raw/request и тесты не расходились.
         * [timeoutMillis] replaces the default deadline for this one request. It also
         * sets the socket timeout: OkHttp's own 10 s read timeout would otherwise cut
         * a slow response first.
         */
        internal fun HttpRequestBuilder.applyRequest(
            method: HttpMethod,
            path: String,
            body: String?,
            timeoutMillis: Long? = null,
            headers: Map<String, String> = emptyMap(),
        ) {
            this.method = method
            url(path)
            headers.forEach { (name, value) -> this.headers.append(name, value) }
            if (timeoutMillis != null) {
                timeout {
                    requestTimeoutMillis = timeoutMillis
                    socketTimeoutMillis = timeoutMillis
                }
            }
            if (body != null) {
                setBody(body)
                contentType(ContentType.Application.Json)
            }
        }
    }
}
