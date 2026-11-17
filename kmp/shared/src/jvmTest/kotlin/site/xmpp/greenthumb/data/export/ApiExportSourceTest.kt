package site.xmpp.greenthumb.data.export

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import site.xmpp.greenthumb.core.network.ApiClient
import site.xmpp.greenthumb.core.network.GreenThumbApi
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.TimeSource

/** Экспорт читает живой API как есть, а его отмена останавливает и запрос в полёте. */
class ApiExportSourceTest {

    private val json = headersOf("Content-Type", "application/json")

    @Test
    fun readsRawJsonAndAsksForPostponesWithTheCursor() = runBlocking {
        val urls = CopyOnWriteArrayList<String>()
        val client = ApiClient(
            MockEngine { request ->
                urls += request.url.toString()
                when (request.url.encodedPath) {
                    "/api/plants" -> respond("""[{"id":7,"user_id":"2","notes":null}]""", HttpStatusCode.OK, json)
                    "/api/plants/p1/events" -> respond("""{"events":[{"id":"e1"}],"nextCursor":"next"}""", HttpStatusCode.OK, json)
                    "/api/plants/p1/photos" -> respond("""{"photos":[{"id":"ph","caption":null}]}""", HttpStatusCode.OK, json)
                    else -> respond(byteArrayOf(9, 8, 7), HttpStatusCode.OK, headersOf("Content-Type", "image/jpeg"))
                }
            },
        )
        val source = ApiExportSource(GreenThumbApi(client))
        val plants = source.plants()
        assertEquals("7", plants.single().jsonObject.getValue("id").jsonPrimitive.content)
        assertEquals(JsonNull, plants.single().jsonObject["notes"])
        val page = source.eventsPage("p1", "c1")
        assertEquals("next", page.getValue("nextCursor").jsonPrimitive.content)
        assertEquals(JsonNull, source.photos("p1").single().jsonObject["caption"])
        assertContentEquals(byteArrayOf(9, 8, 7), source.photoBytes("http://10.0.2.2:5100/photos/x.jpg"))
        assertEquals("https://greenthumb.xmpp.site/api/plants/p1/events?limit=100&before=c1&include=postpone", urls[1])
        assertEquals("http://10.0.2.2:5100/photos/x.jpg", urls[3])
        client.close()
    }

    @Test
    fun cancellingTheExportCancelsTheDownloadInFlightWithinTwoSeconds() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val serverSawCancel = CompletableDeferred<Unit>()
        val client = ApiClient(
            MockEngine {
                started.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    serverSawCancel.complete(Unit)
                }
            },
        )
        val source = ApiExportSource(GreenThumbApi(client))
        val run = launch(Dispatchers.Default) { source.photoBytes("http://10.0.2.2:5100/photos/slow.jpg") }
        try {
            withTimeout(5_000) { started.await() }
            val mark = TimeSource.Monotonic.markNow()
            withTimeout(5_000) { run.cancelAndJoin() }
            withTimeout(5_000) { serverSawCancel.await() }
            val elapsed = mark.elapsedNow().inWholeMilliseconds
            assertTrue(elapsed < 2_000, "cancel took $elapsed ms")
        } finally {
            // Без связи с вызывающим запрос пережил бы отмену; закрытие клиента его завершает.
            client.close()
        }
    }

    @Test
    fun photosAnswerWithoutAPhotoListFailsTheExportAndDropsTheArchive() = runBlocking {
        for (body in listOf("""{"error":"partial"}""", """{"photos":null}""")) {
            val client = ApiClient(
                MockEngine { request ->
                    when (request.url.encodedPath) {
                        "/api/plants" -> respond("""[{"id":"p1","name":"Fern"}]""", HttpStatusCode.OK, json)
                        "/api/plants/p1/events" -> respond("""{"events":[],"nextCursor":null}""", HttpStatusCode.OK, json)
                        else -> respond(body, HttpStatusCode.OK, json)
                    }
                },
            )
            val archive = MemoryArchive()
            assertFailsWith<IncompleteExportException>(body) {
                DataExporter(ApiExportSource(GreenThumbApi(client)), appVersion = "t").export(archive)
            }
            assertTrue(archive.discarded, body)
            assertEquals(null, archive.manifest, body)
            client.close()
        }
    }

    @Test
    fun requestWithoutTheMarkOutlivesItsCancelledCaller() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val served = CompletableDeferred<Boolean>()
        val client = ApiClient(
            MockEngine {
                started.complete(Unit)
                try {
                    release.await()
                    served.complete(true)
                } catch (cancelled: Throwable) {
                    served.complete(false)
                    throw cancelled
                }
                respond("""{"photos":[]}""", HttpStatusCode.OK, json)
            },
        )
        try {
            // Обычный вызов API без метки FollowCallerCancellation — так ходят все мутации приложения.
            val caller = launch(Dispatchers.Default) { GreenThumbApi(client).listPhotosJson("p1") }
            withTimeout(5_000) { started.await() }
            caller.cancel()
            // Вызывающий ждёт свой запрос и после отмены: запрос не должен оборваться вместе с ним.
            delay(300)
            assertFalse(served.isCompleted, "request ended together with its caller")
            release.complete(Unit)
            assertTrue(withTimeout(5_000) { served.await() }, "request was cancelled with its caller")
            withTimeout(5_000) { caller.join() }
            assertTrue(caller.isCancelled)
        } finally {
            client.close()
        }
    }
}
