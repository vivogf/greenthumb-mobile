package site.xmpp.greenthumb.data.export

import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.util.concurrent.CopyOnWriteArrayList

/** Ответы сервера для экспорта — сырой JSON на каждый адрес. */
internal class FakeExportSource(
    var plantsJson: String = "[]",
    /** Страницы журнала по растениям, ключ — курсор `before` (null — первая страница). */
    val eventPages: MutableMap<String, Map<String?, String>> = mutableMapOf(),
    val photosJson: MutableMap<String, String> = mutableMapOf(),
    val bytes: MutableMap<String, ByteArray> = mutableMapOf(),
) {
    val plantCalls = CopyOnWriteArrayList<Unit>()
    val eventCalls = CopyOnWriteArrayList<Pair<String, String?>>()
    val downloads = CopyOnWriteArrayList<String>()
    /** Бросается списком растений вместо ответа. */
    var failPlants: Throwable? = null
    /** Бросается загрузкой этого адреса вместо байтов. */
    var failDownload: Pair<String, Throwable>? = null
    /** Загрузка ждёт этот затвор (null — без ожидания). */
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

/** Архив в памяти; помнит, чем кончился запуск. */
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

/** Файлы платформы в памяти: каждый архив, «Поделиться» и сохранение записываются. */
internal class MemoryDataFiles(var saveOutcome: SaveOutcome = SaveOutcome.Saved) : DataFiles {
    val archives = CopyOnWriteArrayList<MemoryArchive>()
    val shared = CopyOnWriteArrayList<ExportedFile>()
    val saved = CopyOnWriteArrayList<ExportedFile>()
    val deleted = CopyOnWriteArrayList<ExportedFile>()

    override fun newArchive(fileName: String): ExportArchive = MemoryArchive(fileName).also { archives += it }

    /** Бросается из «Поделиться» вместо показа системного окна. */
    var shareFailure: Throwable? = null

    override suspend fun share(file: ExportedFile) {
        shareFailure?.let { throw it }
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

/** Все ключи всех объектов дерева, в глубину. */
internal fun JsonElement.allKeys(): List<String> = when (this) {
    is JsonObject -> keys.toList() + values.flatMap { it.allKeys() }
    is JsonArray -> flatMap { it.allKeys() }
    else -> emptyList()
}
