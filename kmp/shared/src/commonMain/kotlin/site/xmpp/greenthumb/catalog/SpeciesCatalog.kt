package site.xmpp.greenthumb.catalog

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.ui.res.Res

/** Path of the bundled catalog inside Compose resources (architecture §5.4). */
public const val SPECIES_CATALOG_RESOURCE: String = "files/species_catalog.json"

/** Wire code of the catalog key for a UI language tag (`ru-RU` → `ru`, `pt_BR` → `pt-BR`); unknown → `en`. */
public fun catalogLanguage(languageTag: String): String =
    (AppLanguage.shippedFromWire(languageTag) ?: AppLanguage.En).wire

/**
 * A catalog text keyed by language (AppLanguage wire codes: `en`, `ru`, `pt-BR`, `zh-Hans`, …).
 * In JSON it is a plain object `{"en": "...", "ru": "..."}`. A language without a text falls back to English.
 */
@Serializable(with = SpeciesTextSerializer::class)
public data class SpeciesText(val byLanguage: Map<String, String>) {
    public constructor(ru: String, en: String) : this(mapOf("ru" to ru, "en" to en))

    val ru: String get() = byLanguage["ru"].orEmpty()
    val en: String get() = byLanguage["en"].orEmpty()

    /** Text in [language], or null when that language has none. */
    public fun exactly(language: String): String? = byLanguage[catalogLanguage(language)]?.takeIf { it.isNotBlank() }

    /** Text in [language], else English. */
    public fun forLanguage(language: String): String = exactly(language) ?: en
}

/** Search aliases keyed by language, like [SpeciesText]; every language is optional. */
@Serializable(with = SpeciesAliasesSerializer::class)
public data class SpeciesAliases(val byLanguage: Map<String, List<String>>) {
    public constructor(ru: List<String> = emptyList(), en: List<String> = emptyList()) :
        this(mapOf("ru" to ru, "en" to en))

    val ru: List<String> get() = byLanguage["ru"].orEmpty()
    val en: List<String> get() = byLanguage["en"].orEmpty()

    public fun forLanguage(language: String): List<String> = byLanguage[catalogLanguage(language)].orEmpty()
}

internal object SpeciesTextSerializer : KSerializer<SpeciesText> {
    private val delegate = MapSerializer(String.serializer(), String.serializer())
    @OptIn(ExperimentalSerializationApi::class)
    override val descriptor: SerialDescriptor = SerialDescriptor("SpeciesText", delegate.descriptor)
    override fun serialize(encoder: Encoder, value: SpeciesText) = delegate.serialize(encoder, value.byLanguage)
    override fun deserialize(decoder: Decoder): SpeciesText = SpeciesText(delegate.deserialize(decoder))
}

internal object SpeciesAliasesSerializer : KSerializer<SpeciesAliases> {
    private val delegate = MapSerializer(String.serializer(), ListSerializer(String.serializer()))
    @OptIn(ExperimentalSerializationApi::class)
    override val descriptor: SerialDescriptor = SerialDescriptor("SpeciesAliases", delegate.descriptor)
    override fun serialize(encoder: Encoder, value: SpeciesAliases) = delegate.serialize(encoder, value.byLanguage)
    override fun deserialize(decoder: Decoder): SpeciesAliases = SpeciesAliases(delegate.deserialize(decoder))
}

@Serializable
public enum class SpeciesLight {
    @SerialName("low") Low,
    @SerialName("medium") Medium,
    @SerialName("bright_indirect") BrightIndirect,
    @SerialName("direct") Direct,
}

/** One catalog entry. Intervals are single typical values, not ranges. */
@Serializable
public data class SpeciesEntry(
    val id: String,
    val scientificName: String,
    val synonyms: List<String> = emptyList(),
    val names: SpeciesText,
    val aliases: SpeciesAliases = SpeciesAliases(),
    val waterIntervalDays: Int,
    val fertilizeIntervalDays: Int? = null,
    val repotIntervalMonths: Int? = null,
    val light: SpeciesLight,
    val tip: SpeciesText,
) {
    /** Common name in [language], else English, else the Latin name (names are optional per language). */
    public fun nameFor(language: String): String =
        names.exactly(language) ?: names.en.takeIf { it.isNotBlank() } ?: scientificName
}

/** `meta` block: who wrote the data. */
@Serializable
public data class SpeciesCatalogMeta(
    val schemaVersion: Int,
    val author: String,
    val source: String,
    val updated: String,
    val count: Int,
)

@Serializable
public data class SpeciesCatalogFile(
    val meta: SpeciesCatalogMeta,
    val species: List<SpeciesEntry>,
)

private val catalogJson = Json { ignoreUnknownKeys = true }

public fun decodeSpeciesCatalog(text: String): SpeciesCatalogFile =
    catalogJson.decodeFromString(SpeciesCatalogFile.serializer(), text)

/**
 * Process-wide catalog: read from the APK resources once, on first use.
 * No network is involved, so search works in airplane mode.
 */
public object SpeciesCatalogStore {
    private val mutex = Mutex()
    private var cached: CatalogRepository? = null

    public suspend fun repository(): CatalogRepository = mutex.withLock {
        cached ?: withContext(Dispatchers.Default) {
            CatalogRepository(decodeSpeciesCatalog(Res.readBytes(SPECIES_CATALOG_RESOURCE).decodeToString()).species)
        }.also { cached = it }
    }
}
