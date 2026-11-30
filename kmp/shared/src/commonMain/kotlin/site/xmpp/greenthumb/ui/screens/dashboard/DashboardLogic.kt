package site.xmpp.greenthumb.ui.screens.dashboard

import androidx.compose.ui.unit.Dp
import kotlinx.datetime.LocalDate
import site.xmpp.greenthumb.catalog.foldForSearch
import site.xmpp.greenthumb.catalog.searchKeys
import site.xmpp.greenthumb.core.network.PlantDto
import site.xmpp.greenthumb.data.WateringStatus
import site.xmpp.greenthumb.data.daysUntilWatering
import site.xmpp.greenthumb.data.wateringStatus
import site.xmpp.greenthumb.season.SeasonContext
import site.xmpp.greenthumb.ui.nav.GtWidthClass
import site.xmpp.greenthumb.ui.theme.Sizes
import site.xmpp.greenthumb.ui.theme.Spacing

/** Фильт-табы дашборда (RN `type Filter = 'all' | 'needsWater' | 'healthy'`). */
public enum class DashboardFilter {
    All,
    NeedsWater,
    Healthy,
}

/**
 * Порт `filteredPlants` из `app/(tabs)/index.tsx` (useMemo): поиск по имени И
 * локации (подстрока по [foldForSearch]), затем фильтр по статусу, затем
 * сортировка по дням до полива по возрастанию — просроченные первыми, при
 * равенстве исходный порядок сохраняется (стабильная сортировка, как `[...result].sort`).
 *
 * [today] — локальный «сегодня» вызывающего (инжектируется в тестах).
 */
public fun filterAndSortPlants(
    plants: List<PlantDto>,
    searchQuery: String,
    filter: DashboardFilter,
    today: LocalDate,
    season: SeasonContext = SeasonContext.Off,
): List<PlantDto> {
    var result = plants
    // Тот же ключ поиска, что у каталога видов (регистр, диакритика, ß/ı, кана, арабские формы).
    val query = foldForSearch(searchQuery)
    val raw = sameApostrophe(searchQuery.trim().lowercase())
    if (query.isNotEmpty()) {
        result = result.filter { plant ->
            searchKeys(plant.name).any { it.contains(query) } ||
                searchKeys(plant.location).any { it.contains(query) }
        }
    } else if (raw.isNotEmpty()) {
        // Свёртка выбрасывает эмодзи и знаки препинания; такой запрос ищется как раньше, без свёртки.
        result = result.filter { plant ->
            sameApostrophe(plant.name.lowercase()).contains(raw) ||
                sameApostrophe(plant.location.lowercase()).contains(raw)
        }
    }
    when (filter) {
        DashboardFilter.NeedsWater -> result = result.filter { plant ->
            wateringStatus(plant.lastWateredDate, plant.waterFrequencyDays, today, season, plant.snoozedUntil) !=
                WateringStatus.Healthy
        }
        DashboardFilter.Healthy -> result = result.filter { plant ->
            wateringStatus(plant.lastWateredDate, plant.waterFrequencyDays, today, season, plant.snoozedUntil) ==
                WateringStatus.Healthy
        }
        DashboardFilter.All -> {}
    }
    return result.sortedBy { plant ->
        daysUntilWatering(plant.lastWateredDate, plant.waterFrequencyDays, today, season, plant.snoozedUntil)
    }
}

/** Все виды апострофа (’ ‘ ʼ) как ': запрос без букв, набранный любым апострофом, находит одно и то же. */
private fun sameApostrophe(text: String): String =
    text.replace('\u2019', '\'').replace('\u2018', '\'').replace('\u02BC', '\'')

/**
 * Порядок рендера списка/сетки во время снапа массового полива (M10-фикс F1
 * после scrutiny: ghost-карточки дописывались в хвост).
 *
 * M4-мутация пишет данные немедленно, поэтому пост-мутационный [filteredPlants]
 * либо сортирует политые карточки в хвост (daysUntil = frequency), либо не
 * отдаёт их вовсе (фильтр needs-water после перехода в healthy). Прежняя сборка
 * `filteredPlants + snapExtras` дописывала карточки-призраки в хвост: карточки
 * визуально прыгали вниз, а stagger распада (`index * Motion.ThanosStaggerMs`,
 * развёртка слева направо) шёл не в исходном порядке. RN удерживал их на
 * прежних местах (запись кэша шла после эффекта).
 *
 * Один order-preserving проход по [snapOrderIds] — порядку рендера на момент
 * клика: каждая видимая карточка занимает исходную позицию. Совпадения,
 * которых не было в исходном порядке (поиск/фильтр сменился во время снапа),
 * дописываются хвостом в порядке [visible]. Видимый набор не меняется:
 * фильтр + карточки-призраки из [snapHeldIds] (эффект владеет их видимостью).
 * Без снапа (held снят, в том числе после неуспеха мутации) — [filteredPlants]
 * без изменений: ghost-карточек не остаётся.
 */
public fun renderPlantsDuringSnap(
    filteredPlants: List<PlantDto>,
    allPlants: List<PlantDto>,
    snapHeldIds: Set<String>,
    snapOrderIds: List<String>,
): List<PlantDto> {
    if (snapHeldIds.isEmpty()) return filteredPlants
    val snapExtras = allPlants.filter {
        it.id in snapHeldIds && filteredPlants.none { p -> p.id == it.id }
    }
    val visible = if (snapExtras.isEmpty()) filteredPlants else filteredPlants + snapExtras
    if (snapOrderIds.isEmpty()) return visible
    val visibleById = HashMap<String, PlantDto>(visible.size)
    for (plant in visible) visibleById[plant.id] = plant
    val rendered = ArrayList<PlantDto>(visible.size)
    val emitted = HashSet<String>(visible.size)
    for (id in snapOrderIds) {
        val plant = visibleById[id] ?: continue
        if (emitted.add(id)) rendered.add(plant)
    }
    for (plant in visible) {
        if (emitted.add(plant.id)) rendered.add(plant)
    }
    return rendered
}

/**
 * Счётчик нуждающихся в поливе (RN useMemo `needsWaterCount`): статус ≠ healthy.
 * Ведёт подпись чипа needsWater, видимость кнопок массовых действий и
 * pending-баннер массового полива.
 */
public fun needsWaterCount(
    plants: List<PlantDto>,
    today: LocalDate,
    season: SeasonContext = SeasonContext.Off,
): Int =
    plants.count { plant ->
        wateringStatus(plant.lastWateredDate, plant.waterFrequencyDays, today, season, plant.snoozedUntil) !=
            WateringStatus.Healthy
    }

/** What the dashboard body shows below the header. */
public enum class DashboardBody {
    /** First load still running: skeleton. */
    Loading,

    /** The first load ended without confirmed garden data (failed refresh, or offline without a plant cache). */
    LoadFailed,

    /** A successful sync confirmed that the garden is empty. */
    Empty,

    /** Cached or synced plants exist. */
    Plants,
}

/**
 * Cached plants always win. Without plants, the garden counts as empty only after a sync has succeeded once
 * ([everSynced]); a failed or impossible first load must not look like an empty garden.
 */
public fun dashboardBody(hasPlants: Boolean, firstLoadSettled: Boolean, everSynced: Boolean): DashboardBody =
    when {
        hasPlants -> DashboardBody.Plants
        !firstLoadSettled -> DashboardBody.Loading
        !everSynced -> DashboardBody.LoadFailed
        else -> DashboardBody.Empty
    }

/**
 * Columns of the dashboard grid for the width between its side paddings. A Compact window keeps the
 * phone's three columns. A wider window fits as many cells of at least [Sizes.gridCellMin] as the width
 * holds, so a cell never grows to twice that width.
 */
internal fun plantGridColumns(widthClass: GtWidthClass, available: Dp): Int {
    if (widthClass == GtWidthClass.Compact) return GRID_COLUMNS_COMPACT
    val gap = Spacing.sm
    return ((available + gap) / (Sizes.gridCellMin + gap)).toInt().coerceAtLeast(1)
}

private const val GRID_COLUMNS_COMPACT = 3
