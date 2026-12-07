package site.xmpp.greenthumb.data

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import site.xmpp.greenthumb.core.log.RecordingLogSink
import site.xmpp.greenthumb.core.network.ApiError
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** 0.9.4 B1/B6 (VAL-APP-104): строки лога досылки журнала — id строки, тип, растение, класс, HTTP-код, итог. */
class ReplayLogTest {
    private val log = RecordingLogSink().install()

    @AfterTest
    fun restore() = log.restore()

    @Test
    fun server_refusal_of_a_row_logs_row_type_plant_class_and_status_but_not_the_body() = runBlocking<Unit> {
        var mode = "list"
        val harness = openHarness { request ->
            when {
                request.method == HttpMethod.Get -> ok(plantsJson(listOf(overduePlant())))
                mode == "offline" -> throw IllegalStateException("offline")
                else -> respond("""{"error":"Ficus secret note"}""", HttpStatusCode.Conflict, JSON_HEADERS)
            }
        }
        harness.use { box ->
            box.repo.refresh()
            mode = "offline"
            assertFailsWith<ApiError.Network> { box.repo.water("overdue") }
            val row = box.repo.pendingJournal().single().id
            mode = "reject"

            assertIs<ReplayResult.Converged>(box.repo.replayPending())

            val warnings = log.warnings()
            assertTrue(
                "replay row=$row type=water plant=overdue rejected: Client 409" in warnings,
                "отказ сервера по строке: $warnings",
            )
            assertTrue("replay Converged rows=1" in log.infos(), "итог досылки: ${log.infos()}")
            assertFalse(log.events.any { "secret" in it || "Ficus" in it }, "тело ответа в лог не идёт: ${log.events}")
        }
    }

    @Test
    fun replay_held_on_network_logs_held_with_row_count() = runBlocking<Unit> {
        var online = true
        val harness = openHarness { request ->
            if (request.method == HttpMethod.Get) {
                ok(plantsJson(listOf(overduePlant())))
            } else {
                if (!online) throw IllegalStateException("offline")
                ok(plantJson(overduePlant()))
            }
        }
        harness.use { box ->
            box.repo.refresh()
            online = false
            assertFailsWith<ApiError.Network> { box.repo.water("overdue") }

            assertIs<ReplayResult.Held>(box.repo.replayPending())

            assertTrue("replay Held rows=1: Network" in log.infos(), "итог досылки: ${log.infos()}")
        }
    }

    @Test
    fun empty_journal_logs_idle() = runBlocking<Unit> {
        openHarness { ok(plantsJson(emptyList())) }.use { box ->
            assertIs<ReplayResult.Idle>(box.repo.replayPending())
            assertTrue("replay Idle rows=0" in log.infos())
        }
    }
}
