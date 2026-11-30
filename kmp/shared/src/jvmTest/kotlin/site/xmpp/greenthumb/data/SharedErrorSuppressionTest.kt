package site.xmpp.greenthumb.data

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import site.xmpp.greenthumb.core.network.ApiClient
import site.xmpp.greenthumb.core.network.ApiError
import site.xmpp.greenthumb.core.storage.PendingMutationEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/**
 * ApiError.Unauthorized, Network и Timeout — общие data object на всё приложение.
 * Сбой отката после подтверждённого отказа не должен копиться в их suppressed:
 * иначе список растёт с каждым случаем и тянет за собой чужие исключения.
 * Тип ошибки, который видит вызывающий, не меняется.
 */
class SharedErrorSuppressionTest {

    private fun MockRequestHandleScope.unauthorized() =
        respond("""{"error":"no session"}""", HttpStatusCode.Unauthorized, JSON_HEADERS)

    @Test
    fun failed_rollback_after_a_401_write_leaves_the_shared_unauthorized_object_clean() = runBlocking<Unit> {
        val before = ApiError.Unauthorized.suppressed.size
        val box = openHarness { ok(plantsJson(listOf(overduePlant()))) }
        box.use {
            box.repo.refresh()
            box.repo.close()
            blockPendingDeletes(box)
            val (client2, repo2) = reopenRepository(box.databases, { request ->
                if (request.method == HttpMethod.Get) ok(plantsJson(listOf(overduePlant()))) else unauthorized()
            })
            try {
                assertFailsWith<ApiError.Unauthorized> { repo2.water("overdue") }
                // Откат действительно упал: строка журнала осталась.
                assertEquals(MutationType.WATER, repo2.pendingJournal().single().type)
            } finally {
                repo2.close()
                client2.close()
            }
        }
        assertEquals(before, ApiError.Unauthorized.suppressed.size, "ApiError.Unauthorized is shared app-wide")
    }

    /** Откат снимает строку журнала; триггер запрещает это, и откат падает с ошибкой SQLite. */
    private fun blockPendingDeletes(box: RepoHarness) {
        val connection = BundledSQLiteDriver().open(box.databases.absolutePath(USER))
        try {
            connection.execSQL(
                "CREATE TRIGGER block_pending_delete BEFORE DELETE ON pending_mutations " +
                    "BEGIN SELECT RAISE(ABORT, 'rollback blocked'); END",
            )
        } finally {
            connection.close()
        }
    }

    @Test
    fun failed_rollback_in_a_replayed_401_row_leaves_the_shared_unauthorized_object_clean() = runBlocking<Unit> {
        val before = ApiError.Unauthorized.suppressed.size
        val box = openHarness { ok(plantsJson(listOf(overduePlant()))) }
        box.use {
            box.repo.refresh()
            box.repo.close()
            box.databases.open(USER).let { db ->
                // Строка без снимка: откат после 401 не может восстановить растение и падает.
                db.pendingMutations().insert(
                    PendingMutationEntity(
                        id = "j-1",
                        type = MutationType.WATER,
                        plantId = "overdue",
                        payload = ApiClient.json.encodeToString(WaterPayload(TODAY)),
                        snapshotJson = null,
                        createdAt = 1L,
                    ),
                )
                db.close()
            }
            val (client2, repo2) = reopenRepository(box.databases, { request ->
                if (request.method == HttpMethod.Get) ok(plantsJson(listOf(overduePlant()))) else unauthorized()
            })
            try {
                val result = repo2.replayPending()
                val held = assertIs<ReplayResult.Held>(result)
                assertIs<IllegalArgumentException>(held.cause)
            } finally {
                repo2.close()
                client2.close()
            }
        }
        assertEquals(before, ApiError.Unauthorized.suppressed.size, "ApiError.Unauthorized is shared app-wide")
    }
}
