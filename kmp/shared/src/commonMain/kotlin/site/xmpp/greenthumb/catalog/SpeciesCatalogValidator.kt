package site.xmpp.greenthumb.catalog

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import site.xmpp.greenthumb.core.storage.AppLanguage

public const val SPECIES_TIP_MAX_LENGTH: Int = 200

private val SLUG = Regex("^[a-z0-9]+(-[a-z0-9]+)*$")
private val INTEGER = Regex("^-?[0-9]+$")
private val LIGHT_VALUES = setOf("low", "medium", "bright_indirect", "direct")
private val CATALOG_LANGUAGES = AppLanguage.entries.map { it.wire }.toSet()

/**
 * Checks a catalog document against the §5.4 schema. Returns one message per
 * problem; an empty list means the document is valid. Works on the raw JSON
 * so that wrong types (a string or a fraction for an interval) are reported
 * instead of being coerced by the decoder.
 */
public fun validateSpeciesCatalog(text: String): List<String> {
    val root = runCatching { Json.parseToJsonElement(text) }.getOrElse {
        return listOf("not valid JSON: ${it.message}")
    }
    if (root !is JsonObject) return listOf("top level is not an object")
    val errors = mutableListOf<String>()

    val meta = root["meta"] as? JsonObject
    if (meta == null) {
        errors += "meta is missing"
    } else {
        listOf("author", "source").forEach { key ->
            if (meta.string(key).isNullOrBlank()) errors += "meta.$key is missing or blank"
        }
    }

    val species = root["species"] as? JsonArray ?: return errors + "species is not an array"
    val tipLanguages = requiredTipLanguages(species)
    val ids = mutableSetOf<String>()
    val scientificNames = mutableSetOf<String>()
    species.forEachIndexed { index, element ->
        val entry = element as? JsonObject
        if (entry == null) {
            errors += "species[$index] is not an object"
            return@forEachIndexed
        }
        val label = "species[$index](${entry.string("id") ?: "?"})"
        fun fail(message: String) {
            errors += "$label: $message"
        }

        val id = entry.string("id")
        when {
            id.isNullOrBlank() -> fail("id is missing or blank")
            !SLUG.matches(id) -> fail("id '$id' is not a slug")
            !ids.add(id) -> fail("duplicate id '$id'")
        }
        val scientific = entry.string("scientificName")
        when {
            scientific.isNullOrBlank() -> fail("scientificName is missing or blank")
            !scientificNames.add(scientific.lowercase()) -> fail("duplicate scientificName '$scientific'")
        }
        if (!entry["synonyms"].isStringArray()) fail("synonyms is not a string array")

        // names: English is required (the fallback), other languages are optional (fallback en → Latin).
        // tip: required in every language of [requiredTipLanguages], at most SPECIES_TIP_MAX_LENGTH characters.
        val names = entry["names"] as? JsonObject
        val tip = entry["tip"] as? JsonObject
        if (names?.string("en").isNullOrBlank()) fail("names.en is missing or blank")
        tipLanguages.forEach { language ->
            if (tip?.string(language).isNullOrBlank()) fail("tip.$language is missing or blank")
        }
        val aliases = entry["aliases"]
        if (aliases != null && aliases !is JsonObject) fail("aliases is not an object")
        listOf("names" to names, "tip" to tip, "aliases" to aliases as? JsonObject).forEach { (key, block) ->
            block?.forEach { (language, value) ->
                when {
                    language !in CATALOG_LANGUAGES -> fail("$key.$language is not an app language code")
                    key == "aliases" && !value.isStringArray() -> fail("aliases.$language is not a string array")
                    key != "aliases" && (value !is JsonPrimitive || !value.isString) ->
                        fail("$key.$language is not a string")
                    key == "tip" && value.jsonPrimitive.content.length > SPECIES_TIP_MAX_LENGTH ->
                        fail("tip.$language is ${value.jsonPrimitive.content.length} characters (max $SPECIES_TIP_MAX_LENGTH)")
                }
            }
        }

        entry.checkInterval("waterIntervalDays", 2..60, nullable = false)?.let(::fail)
        entry.checkInterval("fertilizeIntervalDays", 7..180, nullable = true)?.let(::fail)
        entry.checkInterval("repotIntervalMonths", 6..60, nullable = true)?.let(::fail)

        val light = entry.string("light")
        if (light !in LIGHT_VALUES) fail("light '$light' is not one of $LIGHT_VALUES")
    }
    return errors
}

/**
 * Языки, в которых подсказка обязательна у каждой записи: базовая пара en, ru и любой язык, который есть
 * в подсказке хотя бы одной записи (начатый перевод каталога должен быть полным). Поставляемый язык без
 * перевода каталога показывает английскую подсказку (SpeciesText.forLanguage); каталог переводится
 * отдельно от строк UI.
 */
private fun requiredTipLanguages(species: JsonArray): Set<String> =
    BASE_TIP_LANGUAGES + species.flatMap { entry -> ((entry as? JsonObject)?.get("tip") as? JsonObject)?.keys.orEmpty() }
        .filter { it in CATALOG_LANGUAGES }

private val BASE_TIP_LANGUAGES = linkedSetOf(AppLanguage.En.wire, AppLanguage.Ru.wire)

private fun JsonObject.string(key: String): String? =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonElement?.isStringArray(): Boolean =
    this is JsonArray && all { it is JsonPrimitive && it.isString }

private fun JsonObject.checkInterval(key: String, range: IntRange, nullable: Boolean): String? {
    val value = get(key)
    if (value == null || value is JsonNull) {
        return if (nullable) null else "$key is missing"
    }
    if (value !is JsonPrimitive || value.isString || !INTEGER.matches(value.content)) {
        return "$key is not an integer"
    }
    val number = value.content.toLongOrNull()
    return if (number == null || number !in range.first..range.last) "$key=${value.content} is outside $range" else null
}
