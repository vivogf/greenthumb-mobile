package site.xmpp.greenthumb.data.export

import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.util.concurrent.CopyOnWriteArrayList

/** Server answers for the export, as raw JSON text per endpoint. */
internal class FakeExportSource(
    var plantsJson: String = "[]",
    /** Event pages per plant, keyed by the `before` cursor (null = first page). */
    val eventPages: MutableMap<String, Map<String?, String>> = mutableMapOf(),
    val photosJson: MutableMap<String, String> = mutableMapOf(),
    val bytes: MutableMap<String, ByteArray> = mutableMapOf(),
) {
    val plantCalls = CopyOnWriteArrayList<Unit>()
    val eventCalls = CopyOnWriteArrayList<Pair<String, String?>>()
    val downloads = CopyOnWriteArrayList<String>()
    /** Thrown by the plant list instead of answering. */
    var failPlants: Throwable? = null
    /** Thrown by the download of this url instead of returning its bytes. */
    var failDownload: Pair<String, Throwable>? = null
    /** A download waits on this gate (null = no wait). */
    var downloadGate: CompletableDeferred<Unit>? = null
    val downloadStarted = CompletableDeferred<Unit>()

    val source: ExportSource = object : ExportSource {
        override suspend fun plants(): JsonArray {
            plantCalls += Unit
            failPlants?.let { throw it }
            return Json.parseToJsonElement(plantsJson).jsonArray
        }

        override suspend fun eventsPage(plantId: String, before: String?): JsonObject {
            eventCalls += plantId to before
            val pages = eventPages[plantId] ?: return Json.parseToJsonElement("""{"events":[],"nextCursor":null}""").jsonObject
            return Json.parseToJsonElement(pages.getValue(before)).jsonObject
        }

        override suspend fun photos(plantId: String): JsonArray =
            Json.parseToJsonElement(photosJson[plantId] ?: "[]").jsonArray

        override suspend fun photoBytes(url: String): ByteArray {
            downloads += url
            downloadStarted.complete(Unit)
            downloadGate?.await()
            failDownload?.let { (failing, error) -> if (failing == url) throw error }
            return bytes[url] ?: error("no bytes for $url")
        }
    }
}

/** Archive kept in memory; records how the run ended. */
internal class MemoryArchive(private val fileName: String = "greenthumb-export-test.zip") : ExportArchive {
    val photos = linkedMapOf<String, ByteArray>()
    var manifest: ByteArray? = null
    var discarded = false

    override suspend fun putPhoto(file: String, bytes: ByteArray) {
        check(manifest == null && !discarded)
        check(file !in photos) { "photo written twice: $file" }
        photos[file] = bytes
    }

    override suspend fun finish(manifest: ByteArray): ExportedFile {
        check(!discarded)
        this.manifest = manifest
        return ExportedFile(path = "/memory/$fileName", fileName = fileName)
    }

    override fun discard() {
        discarded = true
    }

    fun manifestJson(): JsonObject = Json.parseToJsonElement(manifest!!.decodeToString()).jsonObject
}

/** Platform files in memory: every archive, share and save is recorded. */
internal class MemoryDataFiles(var saveOutcome: SaveOutcome = SaveOutcome.Saved) : DataFiles {
    val archives = CopyOnWriteArrayList<MemoryArchive>()
    val shared = CopyOnWriteArrayList<ExportedFile>()
    val saved = CopyOnWriteArrayList<ExportedFile>()
    val deleted = CopyOnWriteArrayList<ExportedFile>()

    override fun newArchive(fileName: String): ExportArchive = MemoryArchive(fileName).also { archives += it }

    override suspend fun share(file: ExportedFile) {
        shared += file
    }

    override suspend fun save(file: ExportedFile): SaveOutcome {
        saved += file
        return saveOutcome
    }

    override fun delete(file: ExportedFile) {
        deleted += file
    }
}

/** Every key of every object in the tree, depth first. */
internal fun JsonElement.allKeys(): List<String> = when (this) {
    is JsonObject -> keys.toList() + values.flatMap { it.allKeys() }
    is JsonArray -> flatMap { it.allKeys() }
    else -> emptyList()
}
