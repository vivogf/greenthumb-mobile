package site.xmpp.greenthumb.data

import site.xmpp.greenthumb.core.storage.AppLanguage

/**
 * Widget texts in one language, for code that runs outside a composition (the iOS widget snapshot).
 *
 * Copy of the `widget_*` strings of composeResources `values/` and `values-ru/`, which carry the
 * Android widget wording (androidApp `res/values*`). Compose resources cannot resolve an explicitly
 * chosen language outside a composition at CMP 1.12: `ResourceEnvironment` has an internal constructor,
 * and `getString` without one reads the system locale, not the in-app choice. `WidgetStringsTest`
 * (jvmTest) keeps this table equal to both resource files and to androidApp res.
 *
 * [overdueTemplate] and [moreTemplate] hold the resource text with its `%1$d` placeholder.
 */
public data class WidgetStrings(
    val title: String,
    val allWatered: String,
    val noPlants: String,
    val signedOut: String,
    val dueToday: String,
    val overdueTemplate: String,
    val moreTemplate: String,
) {
    public fun overdue(days: Int): String = overdueTemplate.replace(COUNT_PLACEHOLDER, days.toString())

    public fun more(count: Int): String = moreTemplate.replace(COUNT_PLACEHOLDER, count.toString())

    private companion object {
        const val COUNT_PLACEHOLDER = "%1\$d"
    }
}

/**
 * Widget texts of [language]; a language without its own row uses English.
 * A translation wave adds its row here together with its `values-<folder>` resources.
 */
public fun widgetStrings(language: AppLanguage): WidgetStrings =
    widgetStringTable[language] ?: widgetStringTable.getValue(AppLanguage.En)

/** Languages with their own widget texts. `WidgetStringsTest` checks every row against the resources. */
public val widgetStringTable: Map<AppLanguage, WidgetStrings> = mapOf(
    AppLanguage.En to WidgetStrings(
        title = "Water today",
        allWatered = "All plants are watered",
        noPlants = "Add your first plant",
        signedOut = "Open the app",
        dueToday = "Today",
        overdueTemplate = "%1\$d d overdue",
        moreTemplate = "+%1\$d more",
    ),
    AppLanguage.Ru to WidgetStrings(
        title = "Полить сегодня",
        allWatered = "Все растения политы",
        noPlants = "Добавьте первое растение",
        signedOut = "Откройте приложение",
        dueToday = "Сегодня",
        overdueTemplate = "Просрочено: %1\$d дн.",
        moreTemplate = "ещё %1\$d",
    ),
)
