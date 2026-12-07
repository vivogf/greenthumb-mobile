package site.xmpp.greenthumb.data.export

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import site.xmpp.greenthumb.core.log.GtLog
import site.xmpp.greenthumb.core.network.ApiError
import site.xmpp.greenthumb.core.network.FollowCallerCancellation
import site.xmpp.greenthumb.core.network.GreenThumbApi
import kotlin.io.encoding.Base64

/** Сервер импорта (контракт `POST /api/import` и `POST /api/import/photos`, library/import-server-handoff.md). */
public interface ImportSink {
    public suspend fun importPlants(body: JsonObject): JsonObject

    public suspend fun importPhoto(body: JsonObject): JsonObject
}

/** [ImportSink] поверх API; остановка импорта отменяет и запрос в полёте. */
public class ApiImportSink(private val api: GreenThumbApi) : ImportSink {
    override suspend fun importPlants(body: JsonObject): JsonObject = withContext(FollowCallerCancellation) { api.importData(body) }

    override suspend fun importPhoto(body: JsonObject): JsonObject = withContext(FollowCallerCancellation) { api.importPhoto(body) }
}

/** Шаг импорта для прогресса. */
public sealed interface ImportProgress {
    /** Отправлено [done] частей растений и журнала из [total]. */
    public data class Entries(val done: Int, val total: Int) : ImportProgress

    /** Загружено [done] фото и обложек из [total]. */
    public data class Photos(val done: Int, val total: Int) : ImportProgress
}

/** Чем кончился запуск. */
public enum class ImportEnd {
    /** Все запросы отправлены (отдельные элементы сервер мог отклонить — они в «не удалось»). */
    Completed,

    /** Пользователь прервал импорт. */
    Stopped,

    /** Пропала связь или истёк срок ответа; остальное не отправлялось. */
    Offline,

    /** Сервер ответил ошибкой; остальное не отправлялось. */
    Failed,
}

public data class ImportTally(val added: Int, val present: Int, val failed: Int)

/** Итог: для растений, записей и фото — добавлено, уже было, не удалось (включая не дошедшее до сервера). */
public data class ImportSummary(
    val plants: ImportTally,
    val entries: ImportTally,
    val photos: ImportTally,
    val end: ImportEnd,
) {
    /** Всё из файла теперь есть в аккаунте. */
    val complete: Boolean
        get() = end == ImportEnd.Completed && plants.failed == 0 && entries.failed == 0 && photos.failed == 0
}

/**
 * Что уже известно о каждом элементе файла. Переживает остановку посреди запуска, поэтому итог честно
 * считает всё, о чём сервер не ответил, как «не удалось».
 */
public class ImportLedger(private val plan: ImportPlan) {
    internal val plants = mutableMapOf<String, Boolean>()
    internal val entries = mutableMapOf<String, Boolean>()
    internal val photos = mutableMapOf<String, Boolean>()

    /** Растения, чью обложку загрузить не удалось. */
    internal val coverFailed = mutableSetOf<String>()

    public fun summary(end: ImportEnd): ImportSummary = ImportSummary(
        plants = tally(plan.plants.map { p -> if (p.exportId in coverFailed) null else plants[p.exportId] }),
        entries = tally(plan.plants.flatMap { p -> p.entryIds.map { entries[it] } }),
        photos = tally(plan.plants.flatMap { p -> p.photos.map { photos[it.exportId] } }),
        end = end,
    )

    /** true — добавлено, false — уже было, null — не удалось. */
    private fun tally(states: List<Boolean?>) = ImportTally(
        added = states.count { it == true },
        present = states.count { it == false },
        failed = states.count { it == null },
    )
}

/**
 * Импорт проверенного файла (architecture §5): растения и журнал частями в `POST /api/import`, затем
 * каждое нужное фото и обложка в `POST /api/import/photos`. Повторный запуск того же файла ничего не
 * дублирует: сервер узнаёт элементы по export_id. Отказ сервера по одному элементу (4xx) отмечает его и
 * идёт дальше; обрыв связи или 5xx останавливает запуск — остальное остаётся «не удалось».
 */
public class DataImporter(private val sink: ImportSink) {

    public suspend fun run(
        plan: ImportPlan,
        file: ImportFile,
        ledger: ImportLedger,
        onProgress: (ImportProgress) -> Unit = {},
    ): ImportEnd {
        val chunks = chunks(plan)
        val tasks = mutableListOf<PhotoTask>()
        for ((index, chunk) in chunks.withIndex()) {
            onProgress(ImportProgress.Entries(index, chunks.size))
            val answer = try {
                sink.importPlants(body(chunk))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (rejected: ApiError.Client) {
                GtLog.warn("import chunk=$index rejected: status=${rejected.status} plants=${chunk.distinctBy { it.plant }.size}")
                continue
            } catch (failure: Throwable) {
                return stopped(failure)
            }
            if (!record(answer, chunk, ledger, tasks)) return ImportEnd.Failed
        }
        onProgress(ImportProgress.Entries(chunks.size, chunks.size))
        for ((index, task) in tasks.withIndex()) {
            onProgress(ImportProgress.Photos(index, tasks.size))
            val bytes = try {
                file.read(task.file, MAX_PHOTO_BYTES)
            } catch (unreadable: ImportFileException) {
                null
            }
            if (bytes == null) {
                task.fail(ledger)
                continue
            }
            val answer = try {
                sink.importPhoto(task.body(dataUrl(bytes)))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (rejected: ApiError.Client) {
                task.fail(ledger)
                continue
            } catch (failure: Throwable) {
                task.fail(ledger)
                return stopped(failure)
            }
            when ((answer["status"] as? JsonPrimitive)?.contentOrNull) {
                "added" -> task.done(ledger, added = true)
                "present" -> task.done(ledger, added = false)
                else -> task.fail(ledger)
            }
        }
        onProgress(ImportProgress.Photos(tasks.size, tasks.size))
        return ImportEnd.Completed
    }

    private fun stopped(failure: Throwable): ImportEnd =
        if (failure is ApiError.Network || failure is ApiError.Timeout) ImportEnd.Offline else ImportEnd.Failed

    /** Часть растения: срез записей и срез фото; большое растение уходит в нескольких запросах. */
    private class Part(val plant: ImportPlantItem, val first: Boolean, val entries: List<JsonObject>, val photos: List<ImportPhotoItem>) {
        val json: JsonObject = buildJsonObject {
            plant.fields.forEach { (key, value) -> put(key, value) }
            put("photos", buildJsonArray { photos.forEach { add(buildJsonObject { put("export_id", JsonPrimitive(it.exportId)) }) } })
            put("events", JsonArray(entries))
        }
        val bytes: Int = Json.encodeToString(JsonObject.serializer(), json).encodeToByteArray().size
    }

    private fun chunks(plan: ImportPlan): List<List<Part>> {
        val parts = plan.plants.flatMap { plant ->
            val entrySlices = plant.entries.chunked(MAX_ENTRIES)
            val photoSlices = plant.photos.chunked(MAX_PHOTO_IDS)
            val count = maxOf(1, entrySlices.size, photoSlices.size)
            (0 until count).map { i ->
                Part(plant, first = i == 0, entrySlices.getOrElse(i) { emptyList() }, photoSlices.getOrElse(i) { emptyList() })
            }
        }
        val chunks = mutableListOf<List<Part>>()
        var current = mutableListOf<Part>()
        for (part in parts) {
            val full = current.isNotEmpty() && (
                current.size >= MAX_PLANTS ||
                    current.sumOf { it.entries.size } + part.entries.size > MAX_ENTRIES ||
                    current.sumOf { it.photos.size } + part.photos.size > MAX_PHOTO_IDS ||
                    current.sumOf { it.bytes } + part.bytes > MAX_BODY_BYTES ||
                    // Сервер не принимает одно растение дважды в одном запросе.
                    current.any { it.plant.exportId == part.plant.exportId }
                )
            if (full) {
                chunks += current
                current = mutableListOf()
            }
            current += part
        }
        if (current.isNotEmpty()) chunks += current
        return chunks
    }

    private fun body(chunk: List<Part>): JsonObject = buildJsonObject { put("plants", JsonArray(chunk.map { it.json })) }

    /** Разбирает ответ части; false — ответ не по контракту (дальше не идём). */
    private fun record(answer: JsonObject, chunk: List<Part>, ledger: ImportLedger, tasks: MutableList<PhotoTask>): Boolean {
        val results = (answer["plants"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: return false
        val byId = results.associateBy { (it["export_id"] as? JsonPrimitive)?.contentOrNull }
        for (part in chunk) {
            val result = byId[part.plant.exportId] ?: continue
            val serverId = (result["id"] as? JsonPrimitive)?.contentOrNull ?: continue
            val status = status(result) ?: continue
            if (part.first) ledger.plants[part.plant.exportId] = status
            for (event in (result["events"] as? JsonArray).orEmpty()) {
                val item = event as? JsonObject ?: continue
                val id = (item["export_id"] as? JsonPrimitive)?.contentOrNull ?: continue
                status(item)?.let { ledger.entries[id] = it }
            }
            val needed = (result["photos_needed"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                .toSet()
            if (part.first && part.plant.cover != null) {
                when ((result["cover_needed"] as? JsonPrimitive)?.booleanOrNull) {
                    true -> {
                        tasks += PhotoTask.Cover(part.plant, serverId)
                        // Пока обложка не загружена, растение не восстановлено полностью (остановка до неё — «не удалось»).
                        ledger.coverFailed += part.plant.exportId
                    }
                    false -> Unit
                    // Ответ не говорит, есть ли обложка: «уже было» про такое растение сказать нельзя.
                    null -> ledger.coverFailed += part.plant.exportId
                }
            }
            // Без списка нужных фото нельзя честно сказать «уже было»: фото этой части остаются «не удалось».
            if (result["photos_needed"] !is JsonArray) continue
            for (photo in part.photos) {
                if (photo.exportId in needed) tasks += PhotoTask.Timeline(photo, serverId) else ledger.photos[photo.exportId] = false
            }
        }
        return true
    }

    private fun status(item: JsonObject): Boolean? = when ((item["status"] as? JsonPrimitive)?.contentOrNull) {
        "added" -> true
        "present" -> false
        else -> null
    }

    private sealed interface PhotoTask {
        val file: String

        fun body(photo: String): JsonObject

        fun done(ledger: ImportLedger, added: Boolean)

        fun fail(ledger: ImportLedger)

        class Cover(val plant: ImportPlantItem, val serverId: String) : PhotoTask {
            override val file: String = plant.cover!!

            override fun body(photo: String) = buildJsonObject {
                put("plant_id", JsonPrimitive(serverId))
                put("photo", JsonPrimitive(photo))
                put("cover", JsonPrimitive(true))
            }

            override fun done(ledger: ImportLedger, added: Boolean) {
                ledger.coverFailed -= plant.exportId
            }

            override fun fail(ledger: ImportLedger) {
                ledger.coverFailed += plant.exportId
            }
        }

        class Timeline(val photo: ImportPhotoItem, val serverId: String) : PhotoTask {
            override val file: String = photo.file

            override fun body(photo: String) = buildJsonObject {
                val item = this@Timeline.photo
                put("plant_id", JsonPrimitive(serverId))
                put("export_id", JsonPrimitive(item.exportId))
                put("photo", JsonPrimitive(photo))
                put("taken_on", JsonPrimitive(item.takenOn))
                item.caption?.let { put("caption", JsonPrimitive(it)) }
                item.createdAt?.let { put("created_at", JsonPrimitive(it)) }
                if (item.eventExportId != null && item.eventCreatedAt != null) {
                    put(
                        "event",
                        buildJsonObject {
                            put("export_id", JsonPrimitive(item.eventExportId))
                            put("created_at", JsonPrimitive(item.eventCreatedAt))
                        },
                    )
                }
            }

            override fun done(ledger: ImportLedger, added: Boolean) {
                ledger.photos[photo.exportId] = added
            }

            override fun fail(ledger: ImportLedger) {
                ledger.photos.remove(photo.exportId)
            }
        }
    }

    public companion object {
        /** Лимиты сервера — 50 растений, 2000 записей и 2000 фото на запрос, тело до 12 МБ; берём с запасом. */
        public const val MAX_PLANTS: Int = 50
        public const val MAX_ENTRIES: Int = 1000
        public const val MAX_PHOTO_IDS: Int = 1000
        public const val MAX_BODY_BYTES: Int = 6 * 1024 * 1024

        /** Одно фото на сервере — до 5 МБ; больше не отправляем, сразу «не удалось». */
        public const val MAX_PHOTO_BYTES: Int = 5 * 1024 * 1024

        /** data: URL по сигнатуре байтов: PNG как PNG, остальное как JPEG (так пишет экспорт). */
        public fun dataUrl(bytes: ByteArray): String {
            val png = bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
            return "data:${if (png) "image/png" else "image/jpeg"};base64,${Base64.Default.encode(bytes)}"
        }
    }
}
