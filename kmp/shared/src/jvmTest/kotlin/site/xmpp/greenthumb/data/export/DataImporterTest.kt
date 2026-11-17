package site.xmpp.greenthumb.data.export

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import site.xmpp.greenthumb.core.network.ApiError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Импорт по контракту сервера: итог, повтор без дублей, обрыв и доделка (VAL-XPORT-016/020/021). */
class DataImporterTest {

    private fun file() = importFileOf(sampleManifest(), SAMPLE_FILES)

    private suspend fun runOnce(server: FakeImportServer, plan: ImportPlan = samplePlan()): ImportSummary {
        val ledger = ImportLedger(plan)
        val end = DataImporter(server.sink).run(plan, file(), ledger)
        return ledger.summary(end)
    }

    @Test
    fun freshAccountGetsEverythingWithOriginalDates() = runTest {
        val server = FakeImportServer()
        val summary = runOnce(server)
        assertEquals(ImportTally(2, 0, 0), summary.plants)
        assertEquals(ImportTally(4, 0, 0), summary.entries)
        assertEquals(ImportTally(2, 0, 0), summary.photos)
        assertTrue(summary.complete)
        assertEquals(1, server.plantBodies.size)
        val sent = server.plantBodies.single().getValue("plants").jsonArray.first().jsonObject
        assertEquals("2026-01-02T03:04:05.123Z", sent.getValue("created_at").jsonPrimitive.content)
        assertEquals("2026-11-19", sent.getValue("snoozed_until").jsonPrimitive.content)
        // Обложка и два фото дневника; фото с записью `photo` несёт её export_id и время.
        assertEquals(3, server.photoBodies.size)
        val linked = server.photoBodies.single { it["export_id"]?.jsonPrimitive?.content == uid(21) }
        assertEquals(uid(14), linked.getValue("event").jsonObject.getValue("export_id").jsonPrimitive.content)
        assertEquals("2026-10-04T08:00:00.654321Z", linked.getValue("created_at").jsonPrimitive.content)
        assertTrue(linked.getValue("photo").jsonPrimitive.content.startsWith("data:image/jpeg;base64,"))
        val png = server.photoBodies.single { it["export_id"]?.jsonPrimitive?.content == uid(22) }
        assertTrue(png.getValue("photo").jsonPrimitive.content.startsWith("data:image/png;base64,"))
        val cover = server.photoBodies.single { it["cover"] == JsonPrimitive(true) }
        assertEquals(setOf("plant_id", "photo", "cover"), cover.keys)
    }

    @Test
    fun secondImportAddsNothing() = runTest {
        val server = FakeImportServer()
        runOnce(server)
        val photosBefore = server.photoBodies.size
        val again = runOnce(server)
        assertEquals(ImportTally(0, 2, 0), again.plants)
        assertEquals(ImportTally(0, 4, 0), again.entries)
        assertEquals(ImportTally(0, 2, 0), again.photos)
        assertTrue(again.complete)
        assertEquals(photosBefore, server.photoBodies.size)
        assertEquals(2, server.plants.size)
    }

    @Test
    fun importBackIntoSourceAccountAddsNothing() = runTest {
        val ids = setOf(uid(1), uid(2), uid(11), uid(12), uid(13), uid(15), uid(21), uid(22))
        val server = FakeImportServer(known = ids).apply { covers += setOf(uid(1)) }
        val summary = runOnce(server)
        assertEquals(ImportTally(0, 2, 0), summary.plants)
        assertEquals(ImportTally(0, 4, 0), summary.entries)
        assertEquals(ImportTally(0, 2, 0), summary.photos)
        assertTrue(server.photoBodies.isEmpty())
    }

    @Test
    fun offlineMidPhotosLeavesRestFailedAndRerunCompletesWithoutDuplicates() = runTest {
        val server = FakeImportServer().apply { failPhoto[uid(21)] = ApiError.Network }
        val first = runOnce(server)
        assertEquals(ImportEnd.Offline, first.end)
        assertFalse(first.complete)
        assertEquals(4, first.entries.added)
        assertEquals(2, first.photos.failed)
        server.failPhoto.clear()
        val second = runOnce(server)
        assertTrue(second.complete)
        assertEquals(ImportTally(0, 2, 0), second.plants)
        assertEquals(ImportTally(0, 4, 0), second.entries)
        assertEquals(ImportTally(2, 0, 0), second.photos)
        assertEquals(setOf(uid(21), uid(22)), server.photos)
        assertEquals(1, server.covers.size)
    }

    @Test
    fun stopBeforeCoverCountsPlantAsFailed() = runTest {
        val server = FakeImportServer().apply { photoGate = CompletableDeferred() }
        val plan = samplePlan()
        val ledger = ImportLedger(plan)
        val job = async { DataImporter(server.sink).run(plan, file(), ledger) }
        server.photoStarted.await()
        job.cancel()
        yield()
        val summary = ledger.summary(ImportEnd.Stopped)
        assertEquals(1, summary.plants.failed)
        assertEquals(1, summary.plants.added)
        assertEquals(2, summary.photos.failed)
        assertEquals(4, summary.entries.added)
    }

    @Test
    fun rejectedPhotoIsFailedAndRunContinues() = runTest {
        val server = FakeImportServer().apply { failPhoto[uid(21)] = ApiError.Client(400, "bad photo") }
        val summary = runOnce(server)
        assertEquals(ImportEnd.Completed, summary.end)
        assertEquals(ImportTally(1, 0, 1), summary.photos)
        assertFalse(summary.complete)
    }

    @Test
    fun failedCoverCountsPlantAsFailed() = runTest {
        val server = FakeImportServer().apply { failPhoto["cover:${uid(1)}"] = ApiError.Client(413, "too big") }
        val summary = runOnce(server)
        assertEquals(ImportTally(1, 0, 1), summary.plants)
    }

    @Test
    fun serverErrorOnPlantsStopsAsFailed() = runTest {
        val server = FakeImportServer().apply { failPlantsCall = 0 to ApiError.Server(500, "boom") }
        val summary = runOnce(server)
        assertEquals(ImportEnd.Failed, summary.end)
        assertEquals(ImportTally(0, 0, 2), summary.plants)
        assertEquals(ImportTally(0, 0, 4), summary.entries)
        assertEquals(ImportTally(0, 0, 2), summary.photos)
        assertTrue(server.photoBodies.isEmpty())
    }

    @Test
    fun answerWithoutPhotosNeededDoesNotClaimPhotosPresent() = runTest {
        val real = FakeImportServer()
        val sink = object : ImportSink by real.sink {
            override suspend fun importPlants(body: JsonObject): JsonObject {
                val answer = real.sink.importPlants(body)
                val plants = answer.getValue("plants").jsonArray.map { p ->
                    JsonObject(p.jsonObject.filterKeys { it != "photos_needed" })
                }
                return buildJsonObject { put("plants", kotlinx.serialization.json.JsonArray(plants)) }
            }
        }
        val plan = samplePlan()
        val ledger = ImportLedger(plan)
        val summary = ledger.summary(DataImporter(sink).run(plan, file(), ledger))
        assertEquals(2, summary.photos.failed)
    }

    @Test
    fun answerWithoutCoverNeededDoesNotClaimPlantWithCoverRestored() = runTest {
        val real = FakeImportServer()
        val sink = object : ImportSink by real.sink {
            override suspend fun importPlants(body: JsonObject): JsonObject {
                val answer = real.sink.importPlants(body)
                val plants = answer.getValue("plants").jsonArray.map { p ->
                    JsonObject(p.jsonObject.filterKeys { it != "cover_needed" })
                }
                return buildJsonObject { put("plants", kotlinx.serialization.json.JsonArray(plants)) }
            }
        }
        val plan = samplePlan()
        val ledger = ImportLedger(plan)
        val end = DataImporter(sink).run(plan, file(), ledger)
        val summary = ledger.summary(end)
        // У первого растения в файле есть обложка: без cover_needed о ней ничего не известно.
        assertEquals(ImportTally(1, 0, 1), summary.plants)
        assertTrue(real.covers.isEmpty())
    }

    @Test
    fun largeFilesAreSplitWithinServerLimitsAndEverythingSentOnce() = runTest {
        val events = (1..2500).joinToString(",") { i ->
            """{"export_id":"${uid(100_000 + i)}","type":"note","occurred_on":"2026-01-01","created_at":"2026-01-01T00:00:00Z","note":"${"ж".repeat(1000)}"}"""
        }
        val plants = (1..120).joinToString(",") { i ->
            val ev = if (i == 1) events else ""
            """{"export_id":"${uid(i)}","name":"P$i","water_frequency_days":3,"last_watered_date":"2026-01-01","events":[$ev],"photos":[]}"""
        }
        val manifest = """{"format":"greenthumb-export","version":1,"plants":[$plants]}"""
        val plan = ImportManifest.parse(manifest.encodeToByteArray(), setOf(ImportManifest.MANIFEST))
        val server = FakeImportServer()
        val ledger = ImportLedger(plan)
        val end = DataImporter(server.sink).run(plan, importFileOf(manifest), ledger)
        assertEquals(ImportEnd.Completed, end)
        val summary = ledger.summary(end)
        assertEquals(ImportTally(120, 0, 0), summary.plants)
        assertEquals(ImportTally(2500, 0, 0), summary.entries)
        for (body in server.plantBodies) {
            val list = body.getValue("plants").jsonArray
            assertTrue(list.size <= 50)
            assertTrue(list.sumOf { it.jsonObject.getValue("events").jsonArray.size } <= 2000)
            assertTrue(kotlinx.serialization.json.Json.encodeToString(JsonObject.serializer(), body).encodeToByteArray().size <= 12 * 1024 * 1024)
            val ids = list.map { it.jsonObject.getValue("export_id").jsonPrimitive.content }
            assertEquals(ids.size, ids.toSet().size)
        }
        val sentEvents = server.plantBodies.flatMap { b -> b.getValue("plants").jsonArray.flatMap { it.jsonObject.getValue("events").jsonArray } }
        assertEquals(2500, sentEvents.size)
        assertEquals(120, server.plants.size)
    }
}
