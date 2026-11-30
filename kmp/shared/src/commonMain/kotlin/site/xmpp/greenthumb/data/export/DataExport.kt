package site.xmpp.greenthumb.data.export

import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import site.xmpp.greenthumb.core.network.FollowCallerCancellation
import site.xmpp.greenthumb.core.network.GreenThumbApi
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Чтение данных аккаунта для экспорта (architecture §5): живые ответы сервера как JSON,
 * без перекладки в DTO — так null, точность дат и неизвестные клиенту значения не теряются.
 */
public interface ExportSource {
    public suspend fun plants(): JsonArray

    /** Страница журнала `{events, nextCursor}`; [before] — курсор предыдущей страницы. */
    public suspend fun eventsPage(plantId: String, before: String?): JsonObject

    public suspend fun photos(plantId: String): JsonArray

    public suspend fun photoBytes(url: String): ByteArray
}

/** [ExportSource] поверх API; отмена экспорта отменяет и запрос в полёте. */
public class ApiExportSource(private val api: GreenThumbApi) : ExportSource {
    override suspend fun plants(): JsonArray = followingCaller { api.getPlantsJson() }

    override suspend fun eventsPage(plantId: String, before: String?): JsonObject =
        followingCaller { api.listEventsJson(plantId, before) }

    override suspend fun photos(plantId: String): JsonArray {
        val answer = followingCaller { api.listPhotosJson(plantId) }
        // Ответ 200 без массива `photos` не значит «фото нет»: файл без дневника был бы неполным.
        return answer["photos"] as? JsonArray ?: throw IncompleteExportException("photos answer without photos")
    }

    override suspend fun photoBytes(url: String): ByteArray = followingCaller { api.downloadPhoto(url) }

    private suspend fun <T> followingCaller(block: suspend () -> T): T = withContext(FollowCallerCancellation) { block() }
}

/** Файл архива, который пишется во время экспорта; при любом сбое или отмене — [discard]. */
public interface ExportArchive {
    public suspend fun putPhoto(file: String, bytes: ByteArray)

    /** Дописывает `manifest.json` и закрывает архив; только после этого файл можно отдавать. */
    public suspend fun finish(manifest: ByteArray): ExportedFile

    /** Удаляет недописанный архив. */
    public fun discard()
}

/** Готовый архив: путь на устройстве и имя, под которым его видит пользователь. */
public data class ExportedFile(val path: String, val fileName: String)

/** Результат «Сохранить в файл». */
public enum class SaveOutcome { Saved, Cancelled, Failed }

/** Платформенная часть экспорта: архив в кэше, системное «Поделиться», системный диалог сохранения. */
public interface DataFiles {
    public fun newArchive(fileName: String): ExportArchive

    public suspend fun share(file: ExportedFile)

    public suspend fun save(file: ExportedFile): SaveOutcome

    /** Удаляет готовый архив, который уже не будет предложен (экспорт отменили в момент завершения). */
    public fun delete(file: ExportedFile)
}

/** Имя архива: что это и от какого дня. */
public fun exportFileName(today: LocalDate): String = "greenthumb-export-$today.zip"

/** Шаг экспорта для прогресса. */
public sealed interface ExportProgress {
    public data object Plants : ExportProgress

    /** Журнал и фото растения [done] из [total]. */
    public data class Journal(val done: Int, val total: Int) : ExportProgress

    /** Скачано [done] файлов фото из [total]. */
    public data class Photos(val done: Int, val total: Int) : ExportProgress

    public data object Writing : ExportProgress
}

/** Сервер ответил так, что полный файл собрать нельзя; неполный файл не отдаём. */
public class IncompleteExportException(message: String) : IllegalStateException(message)

/**
 * Экспорт аккаунта в архив: `manifest.json` v1 + `photos/<uuid>.jpg` (architecture §5, §9 Q1/Q4).
 * Серверный `id` становится `export_id`; `user_id`, `client_request_id` и адреса фото в файл не
 * попадают — объекты собираются по списку полей. Фото пишутся в архив по одному, байты без изменений.
 */
public class DataExporter(
    private val source: ExportSource,
    private val appVersion: String,
    private val clock: () -> Instant = { Clock.System.now() },
) {
    public suspend fun export(archive: ExportArchive, onProgress: (ExportProgress) -> Unit = {}): ExportedFile {
        try {
            onProgress(ExportProgress.Plants)
            val plants = source.plants().map { it.objectOrFail("plant") }
            val photoFiles = PhotoFiles()
            val entries = plants.mapIndexed { index, plant ->
                onProgress(ExportProgress.Journal(index + 1, plants.size))
                plantEntry(plant, photoFiles)
            }
            val pending = photoFiles.pending
            onProgress(ExportProgress.Photos(0, pending.size))
            pending.forEachIndexed { index, photo ->
                val bytes = photo.inlineBytes ?: source.photoBytes(photo.url)
                archive.putPhoto(photo.file, bytes)
                onProgress(ExportProgress.Photos(index + 1, pending.size))
            }
            onProgress(ExportProgress.Writing)
            val manifest = buildJsonObject {
                put("format", JsonPrimitive(FORMAT))
                put("version", JsonPrimitive(VERSION))
                put("exported_at", JsonPrimitive(clock().toString()))
                put("app_version", JsonPrimitive(appVersion))
                put("plants", JsonArray(entries))
            }
            return archive.finish(manifestJson.encodeToString(JsonObject.serializer(), manifest).encodeToByteArray())
        } catch (failure: Throwable) {
            archive.discard()
            throw failure
        }
    }

    private suspend fun plantEntry(plant: JsonObject, photoFiles: PhotoFiles): JsonObject {
        val id = plant.idOrFail("plant")
        val events = readAllEvents(id.content)
        val photos = source.photos(id.content).map { it.objectOrFail("photo") }
        return buildJsonObject {
            put("export_id", id)
            for (field in PLANT_FIELDS) put(field, plant[field] ?: JsonNull)
            put("cover", coverFile(plant, photoFiles)?.let(::JsonPrimitive) ?: JsonNull)
            put("events", buildJsonArray { events.forEach { add(eventEntry(it)) } })
            put("photos", buildJsonArray { photos.forEach { add(photoEntry(it, photoFiles)) } })
        }
    }

    private suspend fun readAllEvents(plantId: String): List<JsonObject> {
        val events = mutableListOf<JsonObject>()
        val seen = mutableSetOf<String>()
        var before: String? = null
        while (true) {
            val page = source.eventsPage(plantId, before)
            val list = page["events"] as? JsonArray ?: throw IncompleteExportException("journal page without events")
            list.mapTo(events) { it.objectOrFail("event") }
            val next = (page["nextCursor"] as? JsonPrimitive)?.contentOrNull ?: return events
            // Повтор курсора означал бы бесконечный цикл или потерю страниц — файл был бы неполным.
            if (!seen.add(next)) throw IncompleteExportException("journal cursor repeated")
            before = next
        }
    }

    private fun eventEntry(event: JsonObject): JsonObject = buildJsonObject {
        put("export_id", event.idOrFail("event"))
        for (field in listOf("type", "occurred_on", "created_at")) put(field, event[field] ?: JsonNull)
        for (field in listOf("note", "postpone_days", "soil_moist")) {
            event[field]?.takeUnless { it is JsonNull }?.let { put(field, it) }
        }
        event["photo_id"]?.takeUnless { it is JsonNull }?.let { put("photo", it) }
    }

    private fun photoEntry(photo: JsonObject, photoFiles: PhotoFiles): JsonObject {
        val url = (photo["url"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: throw IncompleteExportException("photo without url")
        return buildJsonObject {
            put("export_id", photo.idOrFail("photo"))
            put("file", JsonPrimitive(photoFiles.forUrl(url)))
            put("taken_on", photo["taken_on"] ?: JsonNull)
            put("caption", photo["caption"] ?: JsonNull)
            put("created_at", photo["created_at"] ?: JsonNull)
        }
    }

    private fun coverFile(plant: JsonObject, photoFiles: PhotoFiles): String? {
        val url = (plant["photo_url"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        if (!url.startsWith("data:", ignoreCase = true)) return photoFiles.forUrl(url)
        // Старая обложка base64 data: URL (§9 Q4) — пишется файлом, как остальные.
        val comma = url.indexOf(',')
        if (comma < 0 || !url.substring(0, comma).endsWith(";base64", ignoreCase = true)) {
            throw IncompleteExportException("cover data url is not base64")
        }
        val bytes = try {
            Base64.Mime.decode(url.substring(comma + 1))
        } catch (bad: IllegalArgumentException) {
            throw IncompleteExportException("cover data url is not valid base64")
        }
        return photoFiles.forBytes(bytes)
    }

    private fun JsonElement.objectOrFail(what: String): JsonObject =
        this as? JsonObject ?: throw IncompleteExportException("$what is not an object")

    private fun JsonObject.idOrFail(what: String): JsonPrimitive =
        (this["id"] as? JsonPrimitive)?.takeIf { it.contentOrNull != null } ?: throw IncompleteExportException("$what without id")

    /** Имена файлов фото: один адрес — один файл (обложка из дневника не дублируется). */
    @OptIn(ExperimentalUuidApi::class)
    private class PhotoFiles {
        class Pending(val file: String, val url: String, val inlineBytes: ByteArray?)

        private val byUrl = mutableMapOf<String, String>()
        val pending = mutableListOf<Pending>()

        fun forUrl(url: String): String = byUrl.getOrPut(url) { newFile().also { pending += Pending(it, url, null) } }

        fun forBytes(bytes: ByteArray): String = newFile().also { pending += Pending(it, url = "", inlineBytes = bytes) }

        private fun newFile(): String = "photos/${Uuid.random()}.jpg"
    }

    public companion object {
        public const val FORMAT: String = "greenthumb-export"
        public const val VERSION: Int = 1

        /** Поля растения в manifest v1 помимо export_id, cover, events, photos. */
        public val PLANT_FIELDS: List<String> = listOf(
            "name", "location", "notes", "species_id", "species_name",
            "water_frequency_days", "last_watered_date",
            "fertilize_frequency_days", "last_fertilized_date",
            "repot_frequency_months", "last_repotted_date",
            "prune_frequency_months", "last_pruned_date",
            "snoozed_until", "created_at",
        )

        private val manifestJson = Json
    }
}
