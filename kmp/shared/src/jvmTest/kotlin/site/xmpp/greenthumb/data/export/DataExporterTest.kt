package site.xmpp.greenthumb.data.export

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import site.xmpp.greenthumb.core.network.ApiError
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Manifest v1 экспорта (architecture §5, §9 Q1/Q4), собранный из ответов сервера. */
class DataExporterTest {

    private val now = Instant.parse("2026-11-17T10:00:00Z")

    private val coverA = "http://10.0.2.2:5100/photos/aaaa.jpg"
    private val timelineB = "http://10.0.2.2:5100/photos/bbbb.jpg"
    private val sharedC = "http://10.0.2.2:5100/photos/cccc.jpg"
    private val dataBytes = byteArrayOf(-1, -40, -1, -32, 1, 2, 3, 4, 5)
    private val dataUrl = "data:image/jpeg;base64," + Base64.encode(dataBytes)

    private val fullPlant =
        """{"id":"p1","user_id":"7","client_request_id":"req-1","name":"Fern","location":"Kitchen",""" +
            """"photo_url":"$coverA","water_frequency_days":5,"last_watered_date":"2026-11-01",""" +
            """"fertilize_frequency_days":30,"last_fertilized_date":"2026-10-01","repot_frequency_months":12,""" +
            """"last_repotted_date":"2026-01-01","prune_frequency_months":6,"last_pruned_date":"2026-06-01",""" +
            """"notes":"line1\nline2 🌿","created_at":"2026-01-02T03:04:05.123Z","species_id":"s-42",""" +
            """"species_name":"Nephrolepis","snoozed_until":"2026-11-20"}"""
    private val barePlant =
        """{"id":"p2","user_id":"7","client_request_id":null,"name":"Bare","location":"","photo_url":"",""" +
            """"water_frequency_days":7,"last_watered_date":"2026-11-10","fertilize_frequency_days":null,""" +
            """"last_fertilized_date":null,"repot_frequency_months":null,"last_repotted_date":null,""" +
            """"prune_frequency_months":null,"last_pruned_date":null,"notes":null,""" +
            """"created_at":"2026-02-02T00:00:00.001Z","species_id":null,"species_name":null,"snoozed_until":null}"""
    private val sharedCoverPlant =
        """{"id":"p3","user_id":"7","name":"Ficus","location":"Hall","photo_url":"$sharedC",""" +
            """"water_frequency_days":9,"last_watered_date":"2026-11-05","notes":"",""" +
            """"created_at":"2026-03-03T00:00:00.000Z","snoozed_until":null}"""
    private val dataCoverPlant =
        """{"id":"p4","user_id":"7","name":"Legacy","location":"Desk","photo_url":"$dataUrl",""" +
            """"water_frequency_days":3,"last_watered_date":"2026-11-12","notes":"",""" +
            """"created_at":"2026-04-04T00:00:00.000Z","snoozed_until":null}"""

    private fun event(id: String, type: String, extra: String = "") =
        """{"id":"$id","plant_id":"p1","user_id":"7","type":"$type","occurred_on":"2026-10-0${id.last()}",""" +
            """"note":null,"photo_id":null,"created_at":"2026-10-0${id.last()}T08:00:00.123456Z"$extra}"""

    private fun fixture(): FakeExportSource = FakeExportSource(
        plantsJson = "[$fullPlant,$barePlant,$sharedCoverPlant,$dataCoverPlant]",
        eventPages = mutableMapOf(
            "p1" to mapOf(
                null to """{"events":[${event("e1", "water")},${event("e2", "note")}],"nextCursor":"c1"}""",
                "c1" to """{"events":[${event("e3", "postpone", ""","postpone_days":2,"soil_moist":true""")},""" +
                    """${event("e5", "postpone", ""","postpone_days":1,"soil_moist":null""")}],"nextCursor":"c2"}""",
                "c2" to """{"events":[${event("e4", "photo").replace("\"photo_id\":null", "\"photo_id\":\"ph1\"")}],"nextCursor":null}""",
            ),
        ),
        photosJson = mutableMapOf(
            "p1" to """[{"id":"ph1","url":"$timelineB","taken_on":"2026-10-04","caption":null,""" +
                """"created_at":"2026-10-04T08:00:00.654321Z"}]""",
            "p3" to """[{"id":"ph3","url":"$sharedC","taken_on":"2026-09-01","caption":"New leaf",""" +
                """"created_at":"2026-09-01T09:00:00.000001Z"}]""",
        ),
        bytes = mutableMapOf(
            coverA to byteArrayOf(1, 1, 1),
            timelineB to byteArrayOf(2, 2, 2, 2),
            sharedC to byteArrayOf(3, 3),
        ),
    )

    private fun runExport(source: FakeExportSource, archive: MemoryArchive, progress: MutableList<ExportProgress> = mutableListOf()) =
        runBlocking { DataExporter(source.source, appVersion = "0.8.2-debug", clock = { now }).export(archive) { progress += it } }

    private fun plant(manifest: JsonObject, exportId: String): JsonObject =
        manifest.getValue("plants").jsonArray.map { it.jsonObject }.single { it["export_id"] == JsonPrimitive(exportId) }

    @Test
    fun manifestHeaderAndPlantsCarryServerIdsAsExportIds() {
        val archive = MemoryArchive()
        runExport(fixture(), archive)
        val manifest = archive.manifestJson()
        assertEquals("greenthumb-export", manifest.getValue("format").jsonPrimitive.content)
        assertEquals(1, manifest.getValue("version").jsonPrimitive.int)
        assertEquals("2026-11-17T10:00:00Z", manifest.getValue("exported_at").jsonPrimitive.content)
        assertEquals("0.8.2-debug", manifest.getValue("app_version").jsonPrimitive.content)
        val ids = manifest.getValue("plants").jsonArray.map { it.jsonObject.getValue("export_id").jsonPrimitive.content }
        assertEquals(listOf("p1", "p2", "p3", "p4"), ids)
        assertFalse(archive.discarded)
    }

    @Test
    fun plantFieldsAreCopiedVerbatimAndNullsStayNull() {
        val archive = MemoryArchive()
        runExport(fixture(), archive)
        val manifest = archive.manifestJson()
        val source = Json.parseToJsonElement(fullPlant).jsonObject
        val bare = Json.parseToJsonElement(barePlant).jsonObject
        for (key in PLANT_FIELDS) {
            assertEquals(source.getValue(key), plant(manifest, "p1").getValue(key), "p1 $key")
            assertEquals(bare.getValue(key), plant(manifest, "p2")[key], "p2 $key")
        }
        // Ключи, которых нет в ответе сервера, всё равно пишутся — как null.
        assertEquals(JsonNull, plant(manifest, "p3")["species_id"])
        assertEquals(JsonNull, plant(manifest, "p3")["last_pruned_date"])
        // created_at растения сохраняет строку сервера с миллисекундами.
        assertEquals("2026-01-02T03:04:05.123Z", plant(manifest, "p1").getValue("created_at").jsonPrimitive.content)
    }

    @Test
    fun noUserIdClientRequestIdOrRawUrlsAnywhere() {
        val archive = MemoryArchive()
        runExport(fixture(), archive)
        val keys = archive.manifestJson().allKeys().toSet()
        for (forbidden in listOf("user_id", "client_request_id", "id", "plant_id", "photo_url", "url", "photo_id")) {
            assertFalse(forbidden in keys, "manifest has key $forbidden")
        }
        val text = archive.manifest!!.decodeToString()
        assertFalse("10.0.2.2" in text, "manifest leaks a server url")
    }

    @Test
    fun eventsFollowEveryCursorIncludingPostpones() {
        val source = fixture()
        val archive = MemoryArchive()
        runExport(source, archive)
        assertEquals(listOf(null, "c1", "c2"), source.eventCalls.filter { it.first == "p1" }.map { it.second })
        val events = plant(archive.manifestJson(), "p1").getValue("events").jsonArray.map { it.jsonObject }
        assertEquals(listOf("e1", "e2", "e3", "e5", "e4"), events.map { it.getValue("export_id").jsonPrimitive.content })
        val postpone = events.single { it["export_id"] == JsonPrimitive("e3") }
        assertEquals("postpone", postpone.getValue("type").jsonPrimitive.content)
        assertEquals(2, postpone.getValue("postpone_days").jsonPrimitive.int)
        assertEquals(JsonPrimitive(true), postpone["soil_moist"])
        assertEquals("2026-10-03", postpone.getValue("occurred_on").jsonPrimitive.content)
        assertEquals("2026-10-03T08:00:00.123456Z", postpone.getValue("created_at").jsonPrimitive.content)
        assertNull(events.single { it["export_id"] == JsonPrimitive("e5") }["soil_moist"])
        assertEquals(JsonPrimitive("ph1"), events.single { it["export_id"] == JsonPrimitive("e4") }["photo"])
        assertNull(events.single { it["export_id"] == JsonPrimitive("e1") }["note"])
        assertEquals(emptyList(), plant(archive.manifestJson(), "p2").getValue("events").jsonArray.toList())
    }

    @Test
    fun noteTextIsKeptByteForByte() {
        val note = "x".repeat(1000)
        val emoji = "Полил 🌿\nвторая строка"
        val source = fixture()
        source.eventPages["p2"] = mapOf(
            null to """{"events":[""" +
                """{"id":"n1","type":"note","occurred_on":"2026-10-01","note":${JsonPrimitive(note)},"created_at":"2026-10-01T00:00:00.1Z"},""" +
                """{"id":"n2","type":"note","occurred_on":"2026-10-01","note":${JsonPrimitive(emoji)},"created_at":"2026-10-01T00:00:00.2Z"}""" +
                """],"nextCursor":null}""",
        )
        val archive = MemoryArchive()
        runExport(source, archive)
        val notes = plant(archive.manifestJson(), "p2").getValue("events").jsonArray.map { it.jsonObject.getValue("note").jsonPrimitive.content }
        assertEquals(listOf(note, emoji), notes)
    }

    @Test
    fun photosAndCoversAreWrittenOnceWithTheirExactBytes() {
        val source = fixture()
        val archive = MemoryArchive()
        runExport(source, archive)
        val manifest = archive.manifestJson()
        val p1 = plant(manifest, "p1")
        val photo = p1.getValue("photos").jsonArray.single().jsonObject
        assertEquals("ph1", photo.getValue("export_id").jsonPrimitive.content)
        assertEquals("2026-10-04", photo.getValue("taken_on").jsonPrimitive.content)
        assertEquals(JsonNull, photo["caption"])
        assertEquals("2026-10-04T08:00:00.654321Z", photo.getValue("created_at").jsonPrimitive.content)
        val photoFile = photo.getValue("file").jsonPrimitive.content
        assertTrue(Regex("photos/[0-9a-f-]{36}\\.jpg").matches(photoFile), photoFile)
        assertContentEquals(byteArrayOf(2, 2, 2, 2), archive.photos.getValue(photoFile))

        val p1Cover = p1.getValue("cover").jsonPrimitive.content
        assertContentEquals(byteArrayOf(1, 1, 1), archive.photos.getValue(p1Cover))
        assertNotEquals(photoFile, p1Cover)
        assertEquals(JsonNull, plant(manifest, "p2")["cover"])

        // Обложка, которая есть и в дневнике, указывает на тот же файл и скачана один раз.
        val p3 = plant(manifest, "p3")
        val p3Photo = p3.getValue("photos").jsonArray.single().jsonObject
        assertEquals(p3Photo.getValue("file"), p3.getValue("cover"))
        assertEquals("New leaf", p3Photo.getValue("caption").jsonPrimitive.content)
        assertEquals(1, source.downloads.count { it == sharedC })

        // Старая обложка data: декодируется, а не скачивается.
        val p4Cover = plant(manifest, "p4").getValue("cover").jsonPrimitive.content
        assertContentEquals(dataBytes, archive.photos.getValue(p4Cover))
        assertFalse(source.downloads.any { it.startsWith("data:") })

        assertEquals(4, archive.photos.size)
        val referenced = manifest.getValue("plants").jsonArray.flatMap { p ->
            val obj = p.jsonObject
            listOfNotNull((obj["cover"] as? JsonPrimitive)?.takeIf { it.isString }?.content) +
                obj.getValue("photos").jsonArray.map { it.jsonObject.getValue("file").jsonPrimitive.content }
        }.toSet()
        assertEquals(referenced, archive.photos.keys)
    }

    @Test
    fun emptyAccountGivesEmptyPlantsAndNoPhotos() {
        val archive = MemoryArchive()
        runExport(FakeExportSource(plantsJson = "[]"), archive)
        assertEquals(emptyList(), archive.manifestJson().getValue("plants").jsonArray.toList())
        assertTrue(archive.photos.isEmpty())
        assertFalse(archive.discarded)
    }

    @Test
    fun progressNamesEveryStepInOrder() {
        val progress = mutableListOf<ExportProgress>()
        runExport(fixture(), MemoryArchive(), progress)
        assertEquals(ExportProgress.Plants, progress.first())
        assertEquals(ExportProgress.Writing, progress.last())
        assertEquals((1..4).map { ExportProgress.Journal(it, 4) }, progress.filterIsInstance<ExportProgress.Journal>().distinct().filter { it.done > 0 })
        assertEquals((0..4).map { ExportProgress.Photos(it, 4) }, progress.filterIsInstance<ExportProgress.Photos>())
    }

    @Test
    fun aFailedDownloadDiscardsTheArchiveAndOffersNoFile() {
        val source = fixture()
        source.failDownload = timelineB to ApiError.Network
        val archive = MemoryArchive()
        assertFailsWith<ApiError.Network> { runExport(source, archive) }
        assertTrue(archive.discarded)
        assertNull(archive.manifest)
    }

    @Test
    fun aRepeatedCursorIsAnIncompleteExportNotALoop() {
        val source = fixture()
        source.eventPages["p2"] = mapOf(
            null to """{"events":[],"nextCursor":"same"}""",
            "same" to """{"events":[],"nextCursor":"same"}""",
        )
        val archive = MemoryArchive()
        assertFailsWith<IncompleteExportException> { runExport(source, archive) }
        assertTrue(archive.discarded)
    }

    @Test
    fun cancellingDuringADownloadDiscardsTheArchiveAndStopsDownloads() = runBlocking {
        val source = fixture()
        source.downloadGate = CompletableDeferred()
        val archive = MemoryArchive()
        val run = async(Dispatchers.Default) {
            DataExporter(source.source, appVersion = "v", clock = { now }).export(archive)
        }
        withTimeout(5_000) { source.downloadStarted.await() }
        val before = source.downloads.size
        run.cancel()
        withTimeout(2_000) { runCatching { run.await() } }
        assertTrue(archive.discarded)
        assertNull(archive.manifest)
        assertEquals(before, source.downloads.size)
    }

    private companion object {
        val PLANT_FIELDS = listOf(
            "name", "location", "notes", "species_id", "species_name", "water_frequency_days", "last_watered_date",
            "fertilize_frequency_days", "last_fertilized_date", "repot_frequency_months", "last_repotted_date",
            "prune_frequency_months", "last_pruned_date", "snoozed_until", "created_at",
        )
    }
}
