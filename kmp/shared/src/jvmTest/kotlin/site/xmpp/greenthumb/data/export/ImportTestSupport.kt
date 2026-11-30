package site.xmpp.greenthumb.data.export

import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.CopyOnWriteArrayList

/** Идентификатор вида uuid для фикстур: export_id на сервере — всегда uuid. */
internal fun uid(n: Int): String = "00000000-0000-4000-8000-%012d".format(n)

/** Архив импорта в памяти. */
internal class MemoryImportFile(private val entries: Map<String, ByteArray>) : ImportFile {
    val reads = CopyOnWriteArrayList<String>()
    var closed = false

    override val names: Set<String> get() = entries.keys

    override suspend fun read(name: String, maxBytes: Int): ByteArray? {
        reads += name
        val bytes = entries[name] ?: throw ImportFileException(ImportFileProblem.MissingPhoto)
        return if (bytes.size > maxBytes) null else bytes
    }

    override fun close() {
        closed = true
    }
}

internal fun importFileOf(manifest: String, files: Map<String, ByteArray> = emptyMap()): MemoryImportFile =
    MemoryImportFile(files + (ImportManifest.MANIFEST to manifest.encodeToByteArray()))

/** Диалог выбора и открытие файла: отдаёт заданный архив или бросает заданную проблему. */
internal class FakeImportFiles(var file: ImportFile? = null, var problem: ImportFileProblem? = null) : ImportFiles {
    val opened = CopyOnWriteArrayList<ImportDocument>()
    val picks = CopyOnWriteArrayList<Unit>()

    /** Что возвращает диалог выбора (null — закрыт без выбора). */
    var pickResult: ImportDocument? = ImportDocument("content://test/export.zip")

    /** Диалог выбора «открыт», пока затвор не отпущен. */
    var pickGate: CompletableDeferred<Unit>? = null

    override suspend fun pick(): ImportDocument? {
        picks += Unit
        pickGate?.await()
        return pickResult
    }

    override suspend fun open(document: ImportDocument): ImportFile {
        opened += document
        problem?.let { throw ImportFileException(it) }
        return file ?: throw ImportFileException(ImportFileProblem.Unreadable)
    }
}

/**
 * Сервер импорта в памяти по контракту import-server: элемент «уже есть», если его export_id известен
 * аккаунту (свой id или ключ прошлого импорта). Помнит каждый запрос; ошибки и затворы задаются тестом.
 */
internal class FakeImportServer(
    /** export_id, которые у аккаунта уже есть как собственные строки (импорт обратно в исходный аккаунт). */
    known: Set<String> = emptySet(),
) {
    val plants = linkedMapOf<String, String>()
    val covers = mutableSetOf<String>()
    val events = mutableSetOf<String>()
    val photos = mutableSetOf<String>()
    val photoEvents = mutableMapOf<String, String>()
    val plantBodies = CopyOnWriteArrayList<JsonObject>()
    val photoBodies = CopyOnWriteArrayList<JsonObject>()
    var created = 0

    /** Бросается вместо ответа на n-й (с нуля) запрос растений. */
    var failPlantsCall: Pair<Int, Throwable>? = null

    /** Бросается вместо ответа на фото с этим export_id ("cover:<plant>" — обложка). */
    val failPhoto = mutableMapOf<String, Throwable>()

    /** Загрузка фото ждёт этот затвор. */
    var photoGate: CompletableDeferred<Unit>? = null
    val photoStarted = CompletableDeferred<Unit>()

    init {
        for (id in known) {
            plants[id] = id
            events += id
            photos += id
        }
    }

    val sink: ImportSink = object : ImportSink {
        override suspend fun importPlants(body: JsonObject): JsonObject {
            val call = plantBodies.size
            plantBodies += body
            failPlantsCall?.let { (at, error) -> if (at == call) throw error }
            val results = body.getValue("plants").jsonArray.map { element ->
                val plant = element.jsonObject
                val exportId = plant.getValue("export_id").jsonPrimitive.content
                val added = exportId !in plants
                val serverId = plants.getOrPut(exportId) { "server-${++created}" }
                val eventResults = plant.getValue("events").jsonArray.map { e ->
                    val id = e.jsonObject.getValue("export_id").jsonPrimitive.content
                    require(e.jsonObject.getValue("type").jsonPrimitive.content != "photo") { "photo entry sent to /api/import" }
                    buildJsonObject {
                        put("export_id", JsonPrimitive(id))
                        put("id", JsonPrimitive("ev-$id"))
                        put("status", JsonPrimitive(if (events.add(id)) "added" else "present"))
                    }
                }
                val needed = plant.getValue("photos").jsonArray.map { it.jsonObject.getValue("export_id").jsonPrimitive.content }
                    .filter { it !in photos }
                val hasCover = (plant["cover"] as? JsonPrimitive)?.contentOrNull != null
                buildJsonObject {
                    put("export_id", JsonPrimitive(exportId))
                    put("id", JsonPrimitive(serverId))
                    put("status", JsonPrimitive(if (added) "added" else "present"))
                    put("cover_needed", JsonPrimitive(hasCover && serverId !in covers))
                    put("photos_needed", buildJsonArray { needed.forEach { add(JsonPrimitive(it)) } })
                    put("events", JsonArray(eventResults))
                }
            }
            return buildJsonObject { put("plants", JsonArray(results)) }
        }

        override suspend fun importPhoto(body: JsonObject): JsonObject {
            photoBodies += body
            photoStarted.complete(Unit)
            photoGate?.await()
            val plantId = body.getValue("plant_id").jsonPrimitive.content
            if ((body["cover"] as? JsonPrimitive)?.booleanOrNull == true) {
                val owner = plants.entries.single { it.value == plantId }.key
                failPhoto["cover:$owner"]?.let { throw it }
                return buildJsonObject { put("status", JsonPrimitive(if (covers.add(plantId)) "added" else "present")) }
            }
            val id = body.getValue("export_id").jsonPrimitive.content
            failPhoto[id]?.let { throw it }
            val added = photos.add(id)
            if (added) (body["event"] as? JsonObject)?.let { photoEvents[id] = it.getValue("export_id").jsonPrimitive.content }
            return buildJsonObject { put("status", JsonPrimitive(if (added) "added" else "present")) }
        }
    }
}

/**
 * Небольшой файл экспорта: P1 со всем (обложка, запись каждого типа, фото с записью `photo`), P2 голый.
 * Записей (без `photo`): 4; фото: 2; растений: 2.
 */
internal fun sampleManifest(
    p1Name: String = "Fern",
    version: String = "1",
    format: String = "\"greenthumb-export\"",
    extraP1: String = "",
): String = """
{"format":$format,"version":$version,"exported_at":"2026-11-17T10:00:00Z","app_version":"0.8.2",
 "plants":[
  {"export_id":"${uid(1)}","name":"$p1Name","location":"Kitchen","notes":"n","species_id":"monstera","species_name":"Monstera",
   "water_frequency_days":5,"last_watered_date":"2026-11-01","fertilize_frequency_days":30,"last_fertilized_date":"2026-10-01",
   "repot_frequency_months":12,"last_repotted_date":null,"prune_frequency_months":null,"last_pruned_date":null,
   "snoozed_until":"2026-11-19","created_at":"2026-01-02T03:04:05.123Z","cover":"photos/cover.jpg"$extraP1,
   "events":[
     {"export_id":"${uid(11)}","type":"water","occurred_on":"2026-11-01","created_at":"2026-11-01T08:00:00.123456Z"},
     {"export_id":"${uid(12)}","type":"note","occurred_on":"2026-11-01","created_at":"2026-11-01T09:00:00.123456Z","note":"line\nтекст 🌿"},
     {"export_id":"${uid(13)}","type":"postpone","occurred_on":"2026-11-17","created_at":"2026-11-17T08:00:00Z","postpone_days":2,"soil_moist":true},
     {"export_id":"${uid(14)}","type":"photo","occurred_on":"2026-10-04","created_at":"2026-10-04T08:00:00.654321Z","photo":"${uid(21)}"}
   ],
   "photos":[
     {"export_id":"${uid(21)}","file":"photos/a.jpg","taken_on":"2026-10-04","caption":"New leaf","created_at":"2026-10-04T08:00:00.654321Z"},
     {"export_id":"${uid(22)}","file":"photos/b.jpg","taken_on":"2026-09-01","caption":null,"created_at":"2026-09-01T09:00:00.000001Z"}
   ]},
  {"export_id":"${uid(2)}","name":"Cactus","location":null,"notes":null,"species_id":"","species_name":null,
   "water_frequency_days":14,"last_watered_date":"2026-10-20","snoozed_until":null,"created_at":"2026-02-01T00:00:00Z","cover":null,
   "events":[{"export_id":"${uid(15)}","type":"postpone","occurred_on":"2026-11-16","created_at":"2026-11-16T08:00:00Z","postpone_days":1,"soil_moist":null}],
   "photos":[]}
 ]}
""".trimIndent()

internal val SAMPLE_FILES: Map<String, ByteArray> = mapOf(
    "photos/cover.jpg" to byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1),
    "photos/a.jpg" to byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 2),
    "photos/b.jpg" to byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 3),
)

internal fun samplePlan(): ImportPlan = ImportManifest.parse(sampleManifest().encodeToByteArray(), SAMPLE_FILES.keys + ImportManifest.MANIFEST)
