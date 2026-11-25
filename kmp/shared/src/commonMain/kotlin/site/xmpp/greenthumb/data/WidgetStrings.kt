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
    AppLanguage.Es to WidgetStrings(
        title = "Regar hoy",
        allWatered = "Todas las plantas están regadas",
        noPlants = "Agrega tu primera planta",
        signedOut = "Abre la app",
        dueToday = "Hoy",
        overdueTemplate = "%1\$d d de atraso",
        moreTemplate = "+%1\$d más",
    ),
    AppLanguage.PtBr to WidgetStrings(
        title = "Regar hoje",
        allWatered = "Todas as plantas estão regadas",
        noPlants = "Adicione sua primeira planta",
        signedOut = "Abra o app",
        dueToday = "Hoje",
        overdueTemplate = "%1\$d d de atraso",
        moreTemplate = "+%1\$d mais",
    ),
    AppLanguage.De to WidgetStrings(
        title = "Heute gießen",
        allWatered = "Alle Pflanzen sind gegossen",
        noPlants = "Füge deine erste Pflanze hinzu",
        signedOut = "App öffnen",
        dueToday = "Heute",
        overdueTemplate = "%1\$d T. überfällig",
        moreTemplate = "+%1\$d weitere",
    ),
    AppLanguage.Fr to WidgetStrings(
        title = "Arroser aujourd’hui",
        allWatered = "Toutes les plantes sont arrosées",
        noPlants = "Ajoutez votre première plante",
        signedOut = "Ouvrez l’application",
        dueToday = "Aujourd’hui",
        overdueTemplate = "Retard : %1\$d j",
        moreTemplate = "+%1\$d autres",
    ),
    AppLanguage.It to WidgetStrings(
        title = "Annaffia oggi",
        allWatered = "Tutte le piante sono annaffiate",
        noPlants = "Aggiungi la tua prima pianta",
        signedOut = "Apri l’app",
        dueToday = "Oggi",
        overdueTemplate = "%1\$d g in ritardo",
        moreTemplate = "+%1\$d altre",
    ),
    AppLanguage.Tr to WidgetStrings(
        title = "Bugün sula",
        allWatered = "Tüm bitkiler sulandı",
        noPlants = "İlk bitkini ekle",
        signedOut = "Uygulamayı aç",
        dueToday = "Bugün",
        overdueTemplate = "%1\$d gün gecikti",
        moreTemplate = "+%1\$d tane daha",
    ),
    AppLanguage.Pl to WidgetStrings(
        title = "Podlej dziś",
        allWatered = "Wszystkie rośliny podlane",
        noPlants = "Dodaj pierwszą roślinę",
        signedOut = "Otwórz aplikację",
        dueToday = "Dziś",
        overdueTemplate = "Opóźnienie: %1\$d dn.",
        moreTemplate = "+%1\$d więcej",
    ),
    AppLanguage.Uk to WidgetStrings(
        title = "Полити сьогодні",
        allWatered = "Усі рослини полито",
        noPlants = "Додайте свою першу рослину",
        signedOut = "Відкрити застосунок",
        dueToday = "Сьогодні",
        overdueTemplate = "Прострочено на %1\$d дн.",
        moreTemplate = "ще %1\$d",
    ),
    AppLanguage.Id to WidgetStrings(
        title = "Siram hari ini",
        allWatered = "Semua tanaman sudah disiram",
        noPlants = "Tambahkan tanaman pertamamu",
        signedOut = "Buka aplikasi",
        dueToday = "Hari ini",
        overdueTemplate = "Terlambat %1\$d hr",
        moreTemplate = "+%1\$d lagi",
    ),
    AppLanguage.Ja to WidgetStrings(
        title = "今日の水やり",
        allWatered = "すべての植物に水やり済み",
        noPlants = "最初の植物を追加",
        signedOut = "アプリを開く",
        dueToday = "今日",
        overdueTemplate = "%1\$d日遅れ",
        moreTemplate = "ほか%1\$d株",
    ),
    AppLanguage.Ko to WidgetStrings(
        title = "오늘 물 주기",
        allWatered = "모든 식물에 물을 줬어요",
        noPlants = "첫 식물을 추가하세요",
        signedOut = "앱 열기",
        dueToday = "오늘",
        overdueTemplate = "%1\$d일 지연",
        moreTemplate = "+%1\$d개 더",
    ),
    AppLanguage.ZhHans to WidgetStrings(
        title = "今天浇水",
        allWatered = "所有植物都已浇水",
        noPlants = "添加你的第一株植物",
        signedOut = "打开应用",
        dueToday = "今天",
        overdueTemplate = "逾期%1\$d天",
        moreTemplate = "还有%1\$d株",
    ),
    AppLanguage.Hi to WidgetStrings(
        title = "आज पानी दें",
        allWatered = "सभी पौधों को पानी मिल गया",
        noPlants = "अपना पहला पौधा जोड़ें",
        signedOut = "ऐप खोलें",
        dueToday = "आज",
        overdueTemplate = "%1\$d दिन विलंबित",
        moreTemplate = "+%1\$d और",
    ),
)
