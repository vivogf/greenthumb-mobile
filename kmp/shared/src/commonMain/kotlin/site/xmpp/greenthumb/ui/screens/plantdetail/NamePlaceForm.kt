package site.xmpp.greenthumb.ui.screens.plantdetail

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import site.xmpp.greenthumb.core.network.Patch
import site.xmpp.greenthumb.core.network.PatchPlantDto
import site.xmpp.greenthumb.core.storage.AppLanguage

/** Ready places of the «Название и место» sheet, in chip order. */
public enum class PlacePreset { Living, Kitchen, Bedroom, Balcony, Bathroom, Office }

/**
 * Preset labels per app language, in [PlacePreset] order. They mirror `plantDetails_place*` in both
 * `strings.xml` (pinned by `NamePlaceFormTest`): the server stores the place as free text, so a place
 * saved in one language must still select its chip after the user switches the app language.
 */
public object PlacePresets {
    public val ru: List<String> = listOf("Гостиная", "Кухня", "Спальня", "Балкон", "Ванная", "Офис")
    public val en: List<String> = listOf("Living room", "Kitchen", "Bedroom", "Balcony", "Bathroom", "Office")

    /** Labels per language; a language without its own labels uses English. Translation waves add entries. */
    public val byLanguage: Map<AppLanguage, List<String>> = mapOf(
        AppLanguage.En to en,
        AppLanguage.Ru to ru,
        AppLanguage.Es to listOf("Salón", "Cocina", "Dormitorio", "Balcón", "Baño", "Oficina"),
        AppLanguage.PtBr to listOf("Sala", "Cozinha", "Quarto", "Varanda", "Banheiro", "Escritório"),
        AppLanguage.De to listOf("Wohnzimmer", "Küche", "Schlafzimmer", "Balkon", "Bad", "Büro"),
        AppLanguage.Fr to listOf("Salon", "Cuisine", "Chambre", "Balcon", "Salle de bain", "Bureau"),
        AppLanguage.It to listOf("Soggiorno", "Cucina", "Camera", "Balcone", "Bagno", "Ufficio"),
        AppLanguage.Tr to listOf("Salon", "Mutfak", "Yatak odası", "Balkon", "Banyo", "Ofis"),
        AppLanguage.Pl to listOf("Salon", "Kuchnia", "Sypialnia", "Balkon", "Łazienka", "Biuro"),
        AppLanguage.Uk to listOf("Вітальня", "Кухня", "Спальня", "Балкон", "Ванна кімната", "Офіс"),
        AppLanguage.Id to listOf("Ruang tamu", "Dapur", "Kamar tidur", "Balkon", "Kamar mandi", "Kantor"),
        AppLanguage.Ja to listOf("リビング", "キッチン", "寝室", "ベランダ", "浴室", "仕事部屋"),
        AppLanguage.Ko to listOf("거실", "주방", "침실", "발코니", "욕실", "사무실"),
        AppLanguage.ZhHans to listOf("客厅", "厨房", "卧室", "阳台", "浴室", "办公室"),
        AppLanguage.Hi to listOf("बैठक", "रसोई", "शयनकक्ष", "बालकनी", "बाथरूम", "दफ़्तर"),
    )

    internal fun labelsFor(language: String): List<String> =
        byLanguage[AppLanguage.shippedFromWire(language) ?: AppLanguage.En] ?: en

    /** Index of the preset whose label in any language equals [location] (trimmed, case-insensitive). */
    internal fun match(location: String): Int? {
        val value = location.trim()
        if (value.isEmpty()) return null
        return PlacePreset.entries.indexOfFirst { preset ->
            byLanguage.values.any { labels -> labels[preset.ordinal].equals(value, ignoreCase = true) }
        }.takeIf { it >= 0 }
    }
}

/**
 * State of the «Название и место» sheet (items 5-6, variant A). Nothing is saved until [toPatch] is sent:
 * cancel paths simply drop the form.
 *
 * [labels] are the preset labels of the app language; a newly chosen preset is stored with that label.
 * A preset that was already selected when the sheet opened keeps the stored text, so an untouched
 * «Kitchen» in a Russian app is not rewritten to «Кухня».
 */
public data class NamePlaceForm(
    public val originalName: String,
    public val originalLocation: String,
    public val name: String,
    public val preset: Int?,
    public val custom: Boolean,
    public val customText: String,
    public val labels: List<String>,
    private val initialPreset: Int?,
) {
    /** The place the form would save; `""` means no place. */
    public val location: String
        get() = when {
            preset != null && preset == initialPreset -> originalLocation
            preset != null -> labels[preset]
            custom -> customText.trim()
            else -> ""
        }

    public val isValid: Boolean get() = name.trim().isNotEmpty()

    public fun withName(value: String): NamePlaceForm = copy(name = value.take(MAX_LENGTH))

    /** Tapping the selected chip again clears the place. */
    public fun selectPreset(index: Int): NamePlaceForm =
        if (preset == index) copy(preset = null) else copy(preset = index, custom = false)

    /** «Своё…»: shows the free-text field; tapping it again while selected clears the place. */
    public fun selectCustom(): NamePlaceForm =
        if (custom) copy(custom = false) else copy(custom = true, preset = null)

    public fun withCustomText(value: String): NamePlaceForm = copy(customText = value.take(MAX_LENGTH))

    /** One PATCH with the changed fields; null when the name is blank or nothing changed. */
    public fun toPatch(): PatchPlantDto? {
        if (!isValid) return null
        val newName = name.trim()
        val newLocation = location
        val nameChanged = newName != originalName
        val locationChanged = newLocation != originalLocation
        if (!nameChanged && !locationChanged) return null
        return PatchPlantDto(
            name = if (nameChanged) Patch.Value(newName) else Patch.Absent,
            location = if (locationChanged) Patch.Value(newLocation) else Patch.Absent,
        )
    }

    public companion object {
        /**
         * Keeps the open sheet (or `null`, no sheet) across an Activity recreation. A flat list of strings,
         * numbers and booleans: [labels] go last because their count is not fixed here.
         */
        public val Saver: Saver<NamePlaceForm?, Any> = listSaver(
            save = { form ->
                if (form == null) {
                    emptyList()
                } else {
                    listOf(
                        form.originalName,
                        form.originalLocation,
                        form.name,
                        form.preset,
                        form.custom,
                        form.customText,
                        form.initialPreset,
                    ) + form.labels
                }
            },
            restore = { saved ->
                if (saved.size < SAVED_FIXED_FIELDS) {
                    null
                } else {
                    NamePlaceForm(
                        originalName = saved[0] as String,
                        originalLocation = saved[1] as String,
                        name = saved[2] as String,
                        preset = saved[3] as Int?,
                        custom = saved[4] as Boolean,
                        customText = saved[5] as String,
                        initialPreset = saved[6] as Int?,
                        labels = saved.drop(SAVED_FIXED_FIELDS).map { it as String },
                    )
                }
            },
        )

        private const val SAVED_FIXED_FIELDS = 7

        /** Server limit for `name` and `location` (`server/plants/plantInput.ts`). */
        public const val MAX_LENGTH: Int = 200

        public fun of(name: String, location: String, labels: List<String>): NamePlaceForm {
            val matched = PlacePresets.match(location)
            val custom = matched == null && location.isNotBlank()
            return NamePlaceForm(
                originalName = name,
                originalLocation = location,
                name = name,
                preset = matched,
                custom = custom,
                customText = if (custom) location.trim() else "",
                labels = labels,
                initialPreset = matched,
            )
        }
    }
}
