package site.xmpp.greenthumb.data.export

import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull

/** Почему файл нельзя импортировать; всё это выясняется до первого запроса к серверу. */
public enum class ImportFileProblem {
    /** Не zip (текст, картинка и т. п.). */
    NotZip,

    /** Zip без `manifest.json`. */
    NoManifest,

    /** Манифест не JSON, нет обязательного поля, поле не того типа, символ NUL в тексте. */
    Damaged,

    /** `format` не `greenthumb-export`. */
    NotExport,

    /** `version` больше той, что знает приложение. */
    NewerVersion,

    /** Манифест называет файл фото, которого в архиве нет. */
    MissingPhoto,

    /** Файл не удалось прочитать (нет доступа, ошибка ввода-вывода). */
    Unreadable,
}

public class ImportFileException(public val problem: ImportFileProblem) : Exception(problem.name)

/** Документ, выбранный в системном диалоге (адрес content://). */
public data class ImportDocument(val uri: String)

/** Открытый архив экспорта. */
public interface ImportFile {
    /** Имена файлов архива (без каталогов). */
    public val names: Set<String>

    /** Байты файла [name] или null, если он больше [maxBytes]. Нет файла — [ImportFileProblem.MissingPhoto]. */
    public suspend fun read(name: String, maxBytes: Int): ByteArray?

    /** Закрывает архив и удаляет его временную копию. */
    public fun close()
}

/** Платформенная часть импорта: системный диалог выбора файла и чтение архива. */
public interface ImportFiles {
    /** null — пользователь закрыл диалог. */
    public suspend fun pick(): ImportDocument?

    public suspend fun open(document: ImportDocument): ImportFile
}

/** Начало файла должно быть сигнатурой zip («PK\3\4» или пустой архив «PK\5\6»), иначе это не архив. */
public fun requireZipHeader(header: ByteArray) {
    val zip = header.size >= 4 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
        ((header[2] == 3.toByte() && header[3] == 4.toByte()) || (header[2] == 5.toByte() && header[3] == 6.toByte()))
    if (!zip) throw ImportFileException(ImportFileProblem.NotZip)
}

/** Фото дневника из файла; [eventExportId] — его запись `photo` в журнале, если она есть. */
public class ImportPhotoItem(
    public val exportId: String,
    public val file: String,
    public val takenOn: String,
    public val caption: String?,
    public val createdAt: String?,
    public val eventExportId: String?,
    public val eventCreatedAt: String?,
)

/**
 * Растение из файла: [fields] — тело растения для `POST /api/import` без `events` и `photos`,
 * [entries] — записи журнала кроме `photo` (те приходят вместе со своими фото).
 */
public class ImportPlantItem(
    public val exportId: String,
    public val fields: JsonObject,
    public val cover: String?,
    public val entries: List<JsonObject>,
    public val entryIds: List<String>,
    public val photos: List<ImportPhotoItem>,
)

/** Проверенное содержимое файла; счётчики — для предпросмотра (architecture §9 Q2). */
public class ImportPlan(public val plants: List<ImportPlantItem>) {
    public val plantCount: Int get() = plants.size
    public val entryCount: Int get() = plants.sumOf { it.entries.size }
    public val photoCount: Int get() = plants.sumOf { it.photos.size }
}

/**
 * Чтение и проверка `manifest.json` v1 (architecture §5). Проверяется всё, что сервер иначе отверг бы
 * посреди импорта: обязательные поля, типы, даты, длины, ссылки на файлы фото, повторы export_id и
 * символ NUL в любом тексте (сервер отвечает на него 500). Ни один запрос не уходит, пока файл не прошёл.
 */
public object ImportManifest {
    public const val MANIFEST: String = "manifest.json"
    private const val MAX_MANIFEST_BYTES = 64 * 1024 * 1024

    private val UUID = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
    private val DATE = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    // Как на сервере: дата, время и зона (Z или смещение не больше ±15:59).
    private val INSTANT = Regex(
        "^(\\d{4}-\\d{2}-\\d{2})T([01]\\d|2[0-3]):[0-5]\\d(?::[0-5]\\d(?:\\.\\d{1,9})?)?(?:Z|[+-](?:0\\d|1[0-5]):?[0-5]\\d)$",
    )
    private val EVENT_TYPES = setOf("water", "fertilize", "repot", "prune", "note", "postpone", "photo")

    public suspend fun read(file: ImportFile): ImportPlan {
        if (MANIFEST !in file.names) throw ImportFileException(ImportFileProblem.NoManifest)
        val bytes = file.read(MANIFEST, MAX_MANIFEST_BYTES) ?: damaged()
        val plan = parse(bytes, file.names)
        // Битая запись архива (CRC, обрыв) должна найтись сейчас, а не после половины импорта.
        // Слишком большое фото файл не портит: оно попадёт в «не удалось» при загрузке.
        val files = plan.plants.flatMap { plant -> listOfNotNull(plant.cover) + plant.photos.map { it.file } }.toSet()
        for (name in files) file.read(name, DataImporter.MAX_PHOTO_BYTES)
        return plan
    }

    public fun parse(bytes: ByteArray, names: Set<String>): ImportPlan {
        val root = try {
            Json.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true))
        } catch (bad: SerializationException) {
            damaged()
        } catch (bad: IllegalArgumentException) {
            damaged()
        } catch (bad: CharacterCodingException) {
            damaged()
        }
        if (root !is JsonObject) throw ImportFileException(ImportFileProblem.NotExport)
        val format = root["format"]
        if (format !is JsonPrimitive || !format.isString || format.content != DataExporter.FORMAT) {
            throw ImportFileException(ImportFileProblem.NotExport)
        }
        val version = (root["version"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: damaged()
        if (version > DataExporter.VERSION) throw ImportFileException(ImportFileProblem.NewerVersion)
        if (version < 1) damaged()
        if (root.hasNul()) damaged()
        val plants = (root["plants"] as? JsonArray ?: damaged()).map { plant(it as? JsonObject ?: damaged(), names) }
        val ids = Ids()
        for (p in plants) {
            ids.plant(p.exportId)
            p.entryIds.forEach(ids::event)
            p.photos.forEach { photo -> ids.photo(photo.exportId); photo.eventExportId?.let(ids::event) }
        }
        return ImportPlan(plants)
    }

    private fun plant(raw: JsonObject, names: Set<String>): ImportPlantItem {
        val exportId = raw.uuid("export_id")
        val name = raw.string("name")?.takeIf { jsTrim(it).length in 1..200 } ?: damaged()
        val location = raw.string("location").orEmpty().also { if (it.length > 200) damaged() }
        val notes = raw.string("notes")?.also { if (it.length > 10_000) damaged() }
        val speciesId = raw.string("species_id")?.takeIf { jsTrim(it).isNotEmpty() }?.also { if (jsTrim(it).length > 100) damaged() }
        val speciesName = raw.string("species_name")?.takeIf { jsTrim(it).isNotEmpty() }?.also { if (jsTrim(it).length > 200) damaged() }
        val water = raw.int("water_frequency_days")?.takeIf { it in 1..365 } ?: damaged()
        val lastWatered = raw.string("last_watered_date")?.takeIf(::isCareDate) ?: damaged()
        val snoozedUntil = raw.string("snoozed_until")?.also { if (!isDate(it)) damaged() }
        val createdAt = raw.string("created_at")?.also { if (!isInstant(it)) damaged() }
        val cover = raw.string("cover")?.takeIf { it.isNotEmpty() }?.also { requireFile(it, names) }

        val photoEvents = mutableMapOf<String, Pair<String, String>>()
        val entries = mutableListOf<JsonObject>()
        val entryIds = mutableListOf<String>()
        for (element in raw.array("events")) {
            val event = element as? JsonObject ?: damaged()
            val id = event.uuid("export_id")
            val type = event.string("type")?.takeIf { it in EVENT_TYPES } ?: damaged()
            val occurredOn = event.string("occurred_on")?.takeIf(::isDate) ?: damaged()
            val eventCreatedAt = event.string("created_at")?.takeIf(::isInstant) ?: damaged()
            if (type == "photo") {
                // Запись о фото без самого фото экспорт пишет без поля photo: восстанавливать нечего.
                val photo = event.string("photo")?.lowercase() ?: continue
                if (!UUID.matches(photo) || photoEvents.put(photo, id to eventCreatedAt) != null) damaged()
                continue
            }
            val note = event.string("note")?.also { if (codePoints(it) > 1000) damaged() }
            if (type == "note" && (note == null || jsTrim(note).isEmpty())) damaged()
            val postponeDays = event.int("postpone_days")
            val soilMoist = event.boolean("soil_moist")
            if (type == "postpone") {
                if (postponeDays == null || postponeDays !in 1..14) damaged()
            } else if (postponeDays != null || soilMoist != null) {
                damaged()
            }
            entries += buildJsonObject {
                put("export_id", JsonPrimitive(id))
                put("type", JsonPrimitive(type))
                put("occurred_on", JsonPrimitive(occurredOn))
                put("created_at", JsonPrimitive(eventCreatedAt))
                note?.let { put("note", JsonPrimitive(it)) }
                if (type == "postpone") {
                    put("postpone_days", JsonPrimitive(postponeDays))
                    put("soil_moist", soilMoist?.let(::JsonPrimitive) ?: JsonNull)
                }
            }
            entryIds += id
        }

        val photos = raw.array("photos").map { element ->
            val photo = element as? JsonObject ?: damaged()
            val id = photo.uuid("export_id")
            val file = photo.string("file")?.takeIf { it.isNotEmpty() } ?: damaged()
            requireFile(file, names)
            val takenOn = photo.string("taken_on")?.takeIf(::isDate) ?: damaged()
            val caption = photo.string("caption")?.also { if (codePoints(it) > 300) damaged() }?.takeIf { it.isNotEmpty() }
            val photoCreatedAt = photo.string("created_at")?.also { if (!isInstant(it)) damaged() }
            val event = photoEvents[id]
            ImportPhotoItem(id, file, takenOn, caption, photoCreatedAt, event?.first, event?.second)
        }

        val fields = buildJsonObject {
            put("export_id", JsonPrimitive(exportId))
            put("name", JsonPrimitive(name))
            put("location", JsonPrimitive(location))
            put("notes", notes?.let(::JsonPrimitive) ?: JsonNull)
            put("species_id", speciesId?.let(::JsonPrimitive) ?: JsonNull)
            put("species_name", speciesName?.let(::JsonPrimitive) ?: JsonNull)
            put("water_frequency_days", JsonPrimitive(water))
            put("last_watered_date", JsonPrimitive(lastWatered))
            optionalCare(raw, "fertilize_frequency_days", 3650, "last_fertilized_date")
            optionalCare(raw, "repot_frequency_months", 120, "last_repotted_date")
            optionalCare(raw, "prune_frequency_months", 120, "last_pruned_date")
            put("snoozed_until", snoozedUntil?.let(::JsonPrimitive) ?: JsonNull)
            put("created_at", createdAt?.let(::JsonPrimitive) ?: JsonNull)
            put("cover", cover?.let(::JsonPrimitive) ?: JsonNull)
        }
        return ImportPlantItem(exportId, fields, cover, entries, entryIds, photos)
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.optionalCare(
        raw: JsonObject,
        frequency: String,
        max: Int,
        lastDate: String,
    ) {
        val value = raw.int(frequency)?.also { if (it !in 0..max) damaged() }
        put(frequency, value?.let(::JsonPrimitive) ?: JsonNull)
        val last = raw.string(lastDate)?.also { if (!isCareDate(it)) damaged() }
        put(lastDate, last?.let(::JsonPrimitive) ?: JsonNull)
    }

    private fun requireFile(file: String, names: Set<String>) {
        if (file !in names) throw ImportFileException(ImportFileProblem.MissingPhoto)
    }

    private class Ids {
        private val plants = mutableSetOf<String>()
        private val events = mutableSetOf<String>()
        private val photos = mutableSetOf<String>()

        fun plant(id: String) = check(plants, id)
        fun event(id: String) = check(events, id)
        fun photo(id: String) = check(photos, id)

        private fun check(seen: MutableSet<String>, id: String) {
            if (!seen.add(id)) damaged()
        }
    }

    private fun JsonObject.string(key: String): String? = when (val value = this[key]) {
        null, JsonNull -> null
        is JsonPrimitive -> if (value.isString) value.content else damaged()
        else -> damaged()
    }

    private fun JsonObject.int(key: String): Int? = when (val value = this[key]) {
        null, JsonNull -> null
        is JsonPrimitive -> if (value.isString) damaged() else value.intOrNull ?: damaged()
        else -> damaged()
    }

    private fun JsonObject.boolean(key: String): Boolean? = when (val value = this[key]) {
        null, JsonNull -> null
        is JsonPrimitive -> if (value.isString) damaged() else value.booleanOrNull ?: damaged()
        else -> damaged()
    }

    private fun JsonObject.array(key: String): JsonArray = when (val value = this[key]) {
        is JsonArray -> value
        else -> damaged()
    }

    private fun JsonObject.uuid(key: String): String = string(key)?.lowercase()?.takeIf { UUID.matches(it) } ?: damaged()

    // Сервер проверяет дату через Date.UTC, а он читает годы 0–99 как 1900–1999: такие даты сервер отклоняет.
    private fun isDate(value: String): Boolean =
        DATE.matches(value) && value.substring(0, 4).toInt() >= 100 && runCatching { LocalDate.parse(value) }.isSuccess

    /**
     * Обрезка пробелов как у String.prototype.trim на сервере: Kotlin trim() не трогает U+FEFF,
     * но убирает U+001C–U+001F, которые сервер хранит.
     */
    private fun jsTrim(value: String): String = value.trim { it in JS_WHITESPACE }

    private val JS_WHITESPACE: Set<Char> = buildSet {
        addAll(listOf('\t', '\n', '\u000B', '\u000C', '\r', ' ', '\u00A0', '\u1680', '\u2028', '\u2029', '\u202F', '\u205F', '\u3000', '\uFEFF'))
        addAll('\u2000'..'\u200A')
    }

    /** Дата ухода: сервер принимает дату или полную отметку времени. */
    private fun isCareDate(value: String): Boolean = isDate(value) || isInstant(value)

    private fun isInstant(value: String): Boolean {
        val match = INSTANT.matchEntire(value) ?: return false
        return isDate(match.groupValues[1])
    }

    /** Длина в кодовых точках, как `char_length` в Postgres и лимиты сервера. */
    private fun codePoints(value: String): Int {
        var count = 0
        var i = 0
        while (i < value.length) {
            i += if (value[i].isHighSurrogate() && i + 1 < value.length && value[i + 1].isLowSurrogate()) 2 else 1
            count++
        }
        return count
    }

    private fun JsonElement.hasNul(): Boolean = when (this) {
        is JsonObject -> entries.any { (key, value) -> '\u0000' in key || value.hasNul() }
        is JsonArray -> any { it.hasNul() }
        is JsonPrimitive -> isString && '\u0000' in content
    }

    private fun damaged(): Nothing = throw ImportFileException(ImportFileProblem.Damaged)
}
