package site.xmpp.greenthumb.core.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import site.xmpp.greenthumb.core.log.RecordingLogSink
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 0.9.4 B2/B3 (VAL-APP-104): строки лога сетевой ошибки и повторного входа по 401. */
class NetworkLogTest {
    private val log = RecordingLogSink().install()

    @AfterTest
    fun restore() = log.restore()

    private val json = headersOf("Content-Type", "application/json")

    @Test
    fun transport_failure_logs_method_path_without_query_kind_and_root_class() = runTest {
        val engine = MockEngine { throw RuntimeException("wrap", java.io.IOException("host secret-host")) }
        val client = ApiClient(engine, NoSessionRecoveryProvider)

        assertFailsWith<ApiError.Network> { client.request(HttpMethod.Get, "/api/plants?token=abc") }

        assertEquals(listOf("http GET /api/plants: Network root=IOException"), log.warnings())
        assertFalse(log.events.any { "abc" in it || "secret" in it || "?" in it }, "${log.events}")
        client.close()
    }

    /** Ключи в слотах; login-recovery отвечает [loginStatus] на каждый, GET /api/plants всегда 401. */
    private fun reloginClient(loginStatus: HttpStatusCode, keys: List<String>): ApiClient {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                ApiClient.LOGIN_RECOVERY_PATH -> respond("""{"error":"body-secret"}""", loginStatus, json)
                else -> respond("no session", HttpStatusCode.Unauthorized, json)
            }
        }
        val provider = object : SessionRecoveryProvider {
            override suspend fun getRecoveryKey(): String? = keys.firstOrNull()
            override suspend fun getRecoveryKeys(): List<String> = keys
            override suspend fun onSessionReset() {}
        }
        return ApiClient(engine, provider)
    }

    @Test
    fun all_keys_rejected_logs_each_slot_and_the_sign_out_without_the_keys() = runTest {
        val client = reloginClient(HttpStatusCode.Unauthorized, listOf("KEY-AAAA", "KEY-BBBB"))

        assertFailsWith<ApiError.Unauthorized> { client.request(HttpMethod.Get, "/api/plants") }

        assertEquals(
            listOf("relogin after 401 on /api/plants: slots=2", "relogin slot=0 rejected: 401", "relogin slot=1 rejected: 401"),
            log.infos(),
        )
        assertEquals(listOf("relogin: all 2 slots rejected, signing out"), log.warnings())
        assertFalse(log.events.any { "KEY-" in it }, "ключ в лог не идёт: ${log.events}")
        client.close()
    }

    @Test
    fun non_401_relogin_failure_logs_slot_path_and_status_without_body() = runTest {
        val client = reloginClient(HttpStatusCode.ServiceUnavailable, listOf("KEY-AAAA"))

        assertFailsWith<ApiError.Server> { client.request(HttpMethod.Get, "/api/plants") }

        assertEquals(listOf("relogin slot=0 failed on /api/plants: status=503"), log.warnings())
        assertFalse(log.events.any { "body-secret" in it || "KEY-" in it }, "${log.events}")
        client.close()
    }

    @Test
    fun retry_still_401_after_relogin_is_logged() = runTest {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                ApiClient.LOGIN_RECOVERY_PATH -> respond(
                    """{"user":{"id":7,"name":null,"recovery_key":"x","created_at":"2026-09-20T10:00:00.000Z"}}""",
                    HttpStatusCode.OK,
                    json,
                )
                else -> respond("no session", HttpStatusCode.Unauthorized, json)
            }
        }
        val provider = object : SessionRecoveryProvider {
            override suspend fun getRecoveryKey(): String? = "KEY-AAAA"
            override suspend fun onSessionReset() {}
        }
        val client = ApiClient(engine, provider)

        assertFailsWith<ApiError.Unauthorized> { client.request(HttpMethod.Get, "/api/plants") }

        assertTrue("relogin slot=0 ok, retrying /api/plants" in log.infos(), "${log.infos()}")
        assertEquals(listOf("relogin slot=0: retry of /api/plants got 401 again, session ends"), log.warnings())
        client.close()
    }
}
