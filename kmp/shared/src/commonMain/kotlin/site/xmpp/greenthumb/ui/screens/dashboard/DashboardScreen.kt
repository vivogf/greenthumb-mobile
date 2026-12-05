package site.xmpp.greenthumb.ui.screens.dashboard

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import site.xmpp.greenthumb.core.network.PlantDto
import site.xmpp.greenthumb.core.platform.AppForeground
import site.xmpp.greenthumb.core.platform.Connectivity
import site.xmpp.greenthumb.core.platform.Haptics
import site.xmpp.greenthumb.core.platform.HomeWidgets
import site.xmpp.greenthumb.core.platform.PushOutcome
import site.xmpp.greenthumb.core.platform.PushTokens
import site.xmpp.greenthumb.core.platform.platformPushIsLocalOnly
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.data.FirstStep
import site.xmpp.greenthumb.ui.res.common_done
import site.xmpp.greenthumb.ui.res.firstSteps_widgetHowToBody
import site.xmpp.greenthumb.ui.res.firstSteps_widgetHowToTitle
import site.xmpp.greenthumb.ui.res.profile_pushPermissionDenied
import site.xmpp.greenthumb.ui.res.profile_pushPermissionDeniedIOS
import site.xmpp.greenthumb.ui.screens.profile.NotificationHourPicker
import site.xmpp.greenthumb.core.storage.AppPreferencesStore
import site.xmpp.greenthumb.core.storage.LayoutMode
import site.xmpp.greenthumb.core.storage.SessionManager
import site.xmpp.greenthumb.core.storage.SessionState
import site.xmpp.greenthumb.season.SeasonContext
import site.xmpp.greenthumb.season.rememberSeasonContext
import site.xmpp.greenthumb.data.DashboardPlantObservation
import site.xmpp.greenthumb.data.DashboardPlantSnapshot
import site.xmpp.greenthumb.data.DashboardWaterWrite
import site.xmpp.greenthumb.data.PlantRepositoryOpener
import site.xmpp.greenthumb.data.RefreshOutcome
import site.xmpp.greenthumb.data.SyncBanner
import site.xmpp.greenthumb.data.dashboardRefreshCoordinator
import site.xmpp.greenthumb.data.isHeldForReplay
import site.xmpp.greenthumb.data.WateringStatus
import site.xmpp.greenthumb.data.daysUntilWatering
import site.xmpp.greenthumb.data.wateringStatus
import site.xmpp.greenthumb.ui.components.GtAlertDialog
import site.xmpp.greenthumb.ui.components.GtAlertButton
import site.xmpp.greenthumb.ui.components.GtBulkCheckButton
import site.xmpp.greenthumb.ui.components.GtCheckMark
import site.xmpp.greenthumb.ui.components.GtChip
import site.xmpp.greenthumb.ui.components.GtClockMark
import site.xmpp.greenthumb.ui.components.GtCloudOffMark
import site.xmpp.greenthumb.ui.components.GtCloseMark
import site.xmpp.greenthumb.ui.components.GtEmptyState
import site.xmpp.greenthumb.ui.components.GtFunnelMark
import site.xmpp.greenthumb.ui.components.GtGridViewMark
import site.xmpp.greenthumb.ui.components.GtIconButton
import site.xmpp.greenthumb.ui.components.GtListViewMark
import site.xmpp.greenthumb.ui.components.GtPlantPhoto
import site.xmpp.greenthumb.ui.components.GtLocationMark
import site.xmpp.greenthumb.ui.components.GtCardViewMark
import site.xmpp.greenthumb.ui.components.GtPlusMark
import site.xmpp.greenthumb.ui.components.GtSmartCameraButton
import site.xmpp.greenthumb.ui.components.GtSearchMark
import site.xmpp.greenthumb.ui.components.GtSkeleton
import site.xmpp.greenthumb.ui.components.GtSkeletonMode
import site.xmpp.greenthumb.ui.components.GtTextField
import site.xmpp.greenthumb.ui.components.GtWaterButton
import site.xmpp.greenthumb.ui.components.GtWaterDropMark
import site.xmpp.greenthumb.ui.components.PrimaryButton
import site.xmpp.greenthumb.ui.components.borderHairline
import site.xmpp.greenthumb.ui.components.measureKeyboardOverlapArea
import site.xmpp.greenthumb.ui.components.padAboveKeyboard
import site.xmpp.greenthumb.ui.components.pickerToday
import site.xmpp.greenthumb.ui.components.gtCardWidth
import site.xmpp.greenthumb.ui.components.rememberKeyboardOverlapArea
import site.xmpp.greenthumb.ui.nav.LocalGtWidthClass
import site.xmpp.greenthumb.ui.res.Res
import site.xmpp.greenthumb.ui.res.a11y_addPlant
import site.xmpp.greenthumb.ui.res.a11y_smartCamera
import site.xmpp.greenthumb.ui.res.a11y_clearSearch
import site.xmpp.greenthumb.ui.res.a11y_openPlant
import site.xmpp.greenthumb.ui.res.a11y_postponeAll
import site.xmpp.greenthumb.ui.res.a11y_viewModeCard
import site.xmpp.greenthumb.ui.res.a11y_viewModeGrid
import site.xmpp.greenthumb.ui.res.a11y_viewModeList
import site.xmpp.greenthumb.ui.res.a11y_waterAll
import site.xmpp.greenthumb.ui.res.a11y_waterPlant
import site.xmpp.greenthumb.ui.res.common_error
import site.xmpp.greenthumb.ui.res.dashboard_addPlant
import site.xmpp.greenthumb.ui.res.dashboard_bulkScope
import site.xmpp.greenthumb.ui.res.dashboard_databaseError
import site.xmpp.greenthumb.ui.res.dashboard_lastSynced
import site.xmpp.greenthumb.ui.res.dashboard_loadFailed
import site.xmpp.greenthumb.ui.res.dashboard_myPlants
import site.xmpp.greenthumb.ui.res.dashboard_noPlants
import site.xmpp.greenthumb.ui.res.dashboard_noPlantsFound
import site.xmpp.greenthumb.ui.res.dashboard_plantsWatered
import site.xmpp.greenthumb.ui.res.dashboard_postponeAll
import site.xmpp.greenthumb.ui.res.dashboard_postponeAllNetworkRequired
import site.xmpp.greenthumb.ui.res.dashboard_refreshFailed
import site.xmpp.greenthumb.ui.res.dashboard_unsaved
import site.xmpp.greenthumb.ui.res.dashboard_search
import site.xmpp.greenthumb.ui.res.dashboard_startTracking
import site.xmpp.greenthumb.ui.res.dashboard_tryDifferentFilter
import site.xmpp.greenthumb.ui.res.dashboard_tryDifferentSearch
import site.xmpp.greenthumb.ui.res.dashboard_waterAll
import site.xmpp.greenthumb.ui.res.dashboard_waterAllOffline
import site.xmpp.greenthumb.ui.res.dashboard_wateringAllPending
import site.xmpp.greenthumb.ui.res.plant_overdue
import site.xmpp.greenthumb.ui.res.progress_retry
import site.xmpp.greenthumb.ui.res.plant_daysLeft
import site.xmpp.greenthumb.ui.res.plant_water
import site.xmpp.greenthumb.ui.res.plant_watered
import site.xmpp.greenthumb.ui.res.plant_waterToday
import site.xmpp.greenthumb.ui.theme.LocalReduceMotion
import site.xmpp.greenthumb.ui.theme.Motion
import site.xmpp.greenthumb.ui.theme.Radii
import site.xmpp.greenthumb.ui.theme.Sizes
import site.xmpp.greenthumb.ui.theme.Spacing
import site.xmpp.greenthumb.ui.theme.greenThumbExtendedColors

/**
 * Альфа-хвосты статуса и баннера из RN (`colors.primary + '18'` и т.п.):
 * 0x18 = 24/255, 0x12 = 18/255, 0x24 = 36/255.
 */
private const val StatusPillAlpha: Float = 24f / 255f
private const val BulkPendingAlpha: Float = 18f / 255f
private const val BulkBannerBorderAlpha: Float = 36f / 255f

/** Предел ожидания отката «Полить все» в списке; дольше снимок не держится. */
private const val WATER_ALL_ROLLBACK_WAIT_MS: Long = 1_000

/**
 * Экран дашборда (Stage 7 п.7, фича screen-dashboard) — порт
 * `app/(tabs)/index.tsx` (1221 строка, прочитана целиком).
 *
 * Секции 1:1:
 * - шапка: заголовок, имя пользователя, баннер «обновлено в HH:mm»
 *   (возраст ≥60 с — [BANNER_AFTER_MILLIS]; иконка офлайна ≥300 с —
 *   [OFFLINE_ICON_AFTER_MILLIS]; тик 30 с — RN пересчитывал возраст на
 *   каждом рендере) и переключатель трёх режимов ([LayoutMode], персист
 *   через [AppPreferencesStore.setLayoutMode] — RN LAYOUT_MODE_STORE_KEY);
 * - поиск по имени и локации + кнопка очистки ([a11y_clearSearch]);
 * - фильтр-чипы all/needsWater/healthy со счётчиком needsWater
 *   ([GtChip] — порт FilterTab);
 * - кнопки «полить все»/«перенести все» — только при needsWaterCount>0 и
 *   фильтре needsWater (RN), в слоте постоянной высоты;
 * - «Полить все» — вариант C «Тихие галочки» ([WaterAllRun]): галочки на кнопках
 *   строк лесенкой, строки не двигаются, данные и счётчики меняются в конце;
 *   баннер «Поливаем N растений…» → «N полито» ([Motion.BulkWaterSuccessBannerMs])
 *   в том же слоте;
 * - список/карточки/сетка 3 колонки, статусы из [wateringStatus];
 * - pull-to-refresh ([PullToRefreshBox] — отдельный ручной стейт, не
 *   общий флаг);
 * - скелетон первой загрузки ([GtSkeleton]);
 * - два empty-state: «нет растений вообще» ([GtEmptyState] с кнопкой) и
 *   «ничего не найдено поиском/фильтром» (отдельный текст, RN
 *   tryDifferentSearch/tryDifferentFilter);
 * - FAB добавления.
 *
 * Данные и мутации — [site.xmpp.greenthumb.data.PlantRepository] (Room —
 * источник истины): refresh при ошибке таблицу не трогает, поэтому ошибка
 * обновления при живом кэше показывает список + полоску ошибки, а НЕ
 * полноэкранную ошибку поверх данных (VAL-DASH-009; полноэкранная ветка
 * RN — баг, не переносится). Поливы оптимистичны с откатом и журналом;
 * postponeAll — без оптимистичности, список меняется только после ответа
 * (VAL-DATA-004); перенос требует сети: офлайн — сразу сообщение «нужна сеть»
 * без запроса, ошибка сервера — диалог ошибки (0.9 snooze, VAL-WATER-024).
 *
 * Отличия от RN, осознанные:
 * - анимации отвязаны от данных (architecture.md §7): репозиторий пишет
 *   Room немедленно, поэтому per-card «Watering…» массового полива RN
 *   (артефакт «кэш ещё не обновлён») не переносится — состояние несёт
 *   баннер; карточка при незакрытом журнале помечена `dashboard_unsaved` в строке
 *   пилюли (высота строки не меняется). Распад ThanosSnap RN заменён вариантом C
 *   (M5); кнопки полива — [GtWaterButton] (частицы + Medium-гаптика внутри, RN-паритет);
 * -Ionicons → Canvas-метки (прецедент GtBottomTabs); «#ff6b6b»/«#fbbf24»
 *   сетки → scheme.error/extended.amber (литералы вне палитры не переносятся);
 * - RN-ошибка чтения кэша (полноэкранная) и полоса «не удалось обновить» —
 *   ключи `dashboard.databaseError`/`dashboard.refreshFailed` (KMP-only,
 *   KDoc i18n_check.py).
 *
 * Экран живёт под [AppLocalizedContent] (GtAppNavGraph): remember-состояние
 * (поиск, фильтр) перекомпоновывается вместе с подписями (правило Stage 7).
 * Репозиторий экран НЕ закрывает (владелец — opener; правило M6).
 */
@Composable
public fun DashboardScreen(
    userId: String,
    session: SessionManager,
    onlineSession: Boolean,
    connectivity: Connectivity,
    opener: PlantRepositoryOpener,
    settings: AppPreferencesStore,
    onOpenPlant: (String) -> Unit,
    onAddPlant: () -> Unit,
    /** Seasonal rule of the signed-in user ([rememberSeasonContext]). */
    season: SeasonContext = SeasonContext.Off,
    /** Opens «Умная камера»; null hides the button. */
    onOpenSmartCamera: (() -> Unit)? = null,
    /** The plant open in the detail pane of the two-pane layout; its row is marked. */
    selectedPlantId: String? = null,
    /** The server confirmed a care write made here: the detail pane next to this list reloads its journal. */
    onCareSaved: () -> Unit = {},
    /** Reminders step of «First steps»: permission, subscription and status. */
    push: PushTokens = PushTokens(),
    /** Wire language of the push subscription, read at the moment of the tap. */
    pushLanguage: () -> String = { AppLanguage.En.wire },
    /** Our home-screen widget; null (no widget on this platform) drops the widget step. */
    homeWidgets: HomeWidgets? = null,
) {
    val repo = remember(userId) { opener.open(userId) }
    // Источник ON_RESUME (VAL-DASH-010): подписка живёт, пока открыт дашборд.
    // Android подписывается на lifecycle Activity; закрытие снимает колбэк.
    val foreground = remember(repo) { AppForeground() }
    DisposableEffect(foreground) { onDispose { foreground.close() } }
    val scheme = MaterialTheme.colorScheme
    val extended = greenThumbExtendedColors()
    val scope = rememberCoroutineScope()
    val today: LocalDate = pickerToday()

    // ── Наблюдение данных (жизненный цикл — правило M6: Flow кэшируется
    // remember(repo), обращение к Room при коллекции; экран базу не закрывает).
    val observationFailed = remember(repo) { mutableStateOf(false) }
    // Care writes the server confirmed on this screen: «First steps» asks for fresh progress after each.
    var careWrites by remember(repo) { mutableStateOf(0) }
    val observation = remember(repo) { DashboardPlantObservation() }
    DisposableEffect(observation) { onDispose { observation.close() } }
    val room = remember(observation) {
        repo.observeDashboardPlants(observation)
            .onEach { observationFailed.value = false }
            .catch { observationFailed.value = true }
    }.collectAsState(initial = DashboardPlantSnapshot())
    val plants by remember(room) { derivedStateOf { room.value.plants } }
    val waterWrites = room.value.waterWrites
    SideEffect { waterWrites.lastOrNull()?.let { observation.acknowledge(it.sequence) } }
    val unsavedIds by remember(repo) {
        repo.observeUnsavedPlantIds().catch { emit(emptySet()) }
    }.collectAsState(initial = emptySet())
    val online by connectivity.isOnline.collectAsState()

    // ── Состояние обновления/баннера (механика интерим-экрана Stage 6).
    var refreshFailed by remember(userId) { mutableStateOf(false) }
    var banner by remember(userId) { mutableStateOf<SyncBanner?>(null) }
    var sawOffline by remember(userId) { mutableStateOf(false) }
    var firstLoadSettled by remember(userId) { mutableStateOf(false) }
    var everSynced by remember(userId) { mutableStateOf(false) }

    // ── Локальные состояния RN index.tsx (порядок как у RN).
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(DashboardFilter.All) }
    val layoutPref by settings.layoutMode.collectAsState(initial = null)
    val viewMode = layoutPref ?: LayoutMode.List
    var isManualRefreshing by remember { mutableStateOf(false) }
    var postponePending by remember { mutableStateOf(false) }
    var wateringIds by remember(repo) { mutableStateOf(emptySet<String>()) }
    // «Полить все» (вариант C): живёт с нажатия до ухода с фильтра/экрана/из приложения или
    // ручного обновления; plain remember — уход с экрана оставляет чистое состояние.
    var waterAllRun by remember { mutableStateOf<WaterAllRun?>(null) }
    val reduceMotion = LocalReduceMotion.current
    val resumed by foreground.isResumed.collectAsState()
    val waterAllBusy by repo.waterAllInFlight.collectAsState()
    var errorDialogMessage by remember { mutableStateOf<String?>(null) }
    val postponeAllNetworkText = stringResource(Res.string.dashboard_postponeAllNetworkRequired)

    // Имя пользователя в шапке (RN user?.name; офлайн-кэш тоже пользователь).
    val sessionState by session.state.collectAsState()
    val sessionUser = when (val state = sessionState) {
        is SessionState.SignedIn -> state.user
        is SessionState.Offline -> state.user
        else -> null
    }
    val userName = sessionUser?.name

    // До конца хореографии экран показывает данные на момент нажатия: Room уже записан
    // репозиторием, но строки, чип и счётчики меняются только в конце (architecture.md §4).
    // Отказ сервера на досылке офлайн-полива откатил растения: часы и галочки запуска стали бы ложью,
    // экран сразу (в этом же кадре) возвращается к обычным строкам и кнопкам.
    val stored = waterAllRun
    val refused = stored != null && waterAllReplayRefused(stored, plants, unsavedIds, today, season)
    if (refused) {
        SideEffect { if (waterAllRun === stored) waterAllRun = null }
    }
    val run = if (refused) null else stored
    val wateringOrder = if (filter == DashboardFilter.All && run == null) {
        remember(searchQuery, today, season, viewMode) { WateringSlotOrder(searchQuery, today, season) }
    } else {
        null
    }
    val frozen = run != null && !run.finished
    val shownPlants = if (run != null && frozen) run.snapshot else plants
    val shownUnsavedIds = if (run != null && frozen) run.unsavedSnapshot else unsavedIds
    val hasPlants = shownPlants.isNotEmpty()
    val dueCount = needsWaterCount(shownPlants, today, season)
    val filteredPlants = filterAndSortPlants(shownPlants, searchQuery, filter, today, season)
    val body = dashboardBody(hasPlants, firstLoadSettled, everSynced)

    // ── «Первые шаги» (0.9.1): факты — живой список, след полива, статус напоминаний, виджет.
    val firstSteps = rememberFirstStepsState(
        careWrites = careWrites,
        userId = userId,
        settings = settings,
        repo = repo,
        hasPlants = when (body) {
            DashboardBody.Plants -> true
            DashboardBody.Empty -> false
            else -> null
        },
        online = online && onlineSession,
        resumed = resumed,
        push = push,
        homeWidgets = homeWidgets,
    )
    var firstStepBusy by remember { mutableStateOf(false) }
    var firstStepMessage by remember(userId) { mutableStateOf<String?>(null) }
    var showReminderHourPicker by remember { mutableStateOf(false) }
    var showWidgetHowTo by remember { mutableStateOf(false) }
    val reminderDeniedText = stringResource(
        if (platformPushIsLocalOnly) Res.string.profile_pushPermissionDeniedIOS else Res.string.profile_pushPermissionDenied,
    )
    val notificationHour = (sessionUser?.notificationTime ?: "09:00").take(2).toIntOrNull()?.coerceIn(0, 23) ?: 0

    // ── Обновления: replay журнала → координатор (первый показ, сеть) —
    // механика интерим-экрана Stage 6 (VAL-OFF-004).
    LaunchedEffect(repo, onlineSession) {
        if (!onlineSession) {
            banner = repo.syncBanner()
            everSynced = repo.lastSyncedAtMillis() != null
            firstLoadSettled = true
            return@LaunchedEffect
        }
        if (online) {
            val replay = runCatching { repo.replayPending() }
            if (replay.isFailure) refreshFailed = true
        }
        everSynced = repo.lastSyncedAtMillis() != null
        // Успешный фоновый refresh (первый показ/восстановление сети) гасит
        // полоску: при свежих sync_meta обещание «показаны сохранённые
        // данные» стало бы ложью. RN держал ошибку до успешного refetch.
        // Успех здесь же подтверждает сад (в т.ч. пустой): исход
        // восстановления сети attachConnectivity экрану не возвращает.
        val coordinator = dashboardRefreshCoordinator(
            repo = repo,
            nowMillis = { Clock.System.now().toEpochMilliseconds() },
            onSynced = {
                refreshFailed = false
                everSynced = true
            },
        )
        when (coordinator.onFirstShow()) {
            is RefreshOutcome.Failed -> refreshFailed = true
            is RefreshOutcome.Refreshed -> everSynced = true
            is RefreshOutcome.SkippedFresh -> everSynced = true
            else -> {}
        }
        firstLoadSettled = true
        banner = repo.syncBanner()
        coordinator.attachConnectivity(this, connectivity.isOnline)
        // ON_RESUME (VAL-DASH-010): возврат на открытый дашборд после >60 с
        // на фоне refresh принимает серверную правду — удалённые на сервере
        // растения уходят из Room без перезапуска и без смены аккаунта.
        // Дедуп соседних триггеров (первый показ, восстановление сети, полёт
        // запроса) — внутри координатора; здесь гасим полоску ошибки при
        // неуспехе и перечитываем баннер при успехе.
        coordinator.attachForeground(this, foreground.isResumed) { outcome ->
            when (outcome) {
                is RefreshOutcome.Failed -> refreshFailed = true
                is RefreshOutcome.Refreshed -> {
                    everSynced = true
                    banner = repo.syncBanner()
                }
                else -> {}
            }
        }
    }
    LaunchedEffect(online) {
        if (!online) {
            sawOffline = true
            return@LaunchedEffect
        }
        if (!sawOffline) return@LaunchedEffect
        val replay = runCatching { repo.replayPending() }
        if (replay.isFailure) refreshFailed = true
        // Дошедший до конца replay сам пишет sync_meta, и координатор затем
        // пропускает refresh как свежий — подтверждение берём из sync_meta.
        if (repo.lastSyncedAtMillis() != null) everSynced = true
        banner = repo.syncBanner()
    }
    // «N полито» — с конца хореографии и ответа сервера, [Motion.BulkWaterSuccessBannerMs];
    // слот после этого остаётся (пустой), строки — на месте.
    LaunchedEffect(run) {
        val active = run ?: return@LaunchedEffect
        snapshotFlow { active.finished && active.requestDone }.first { it }
        if (active.offline) return@LaunchedEffect
        delay(Motion.BulkWaterSuccessBannerMs.toLong())
        active.successOver = true
    }
    // Уход из приложения — как уход с фильтра: при возврате только то, что ещё нужно полить.
    LaunchedEffect(resumed) {
        if (!resumed) waterAllRun = null
    }
    // Возраст sync_meta растёт сам по себе; RN пересчитывал возраст на каждом
    // рендере — здесь тик в полпорога, баннер появляется без других событий.
    LaunchedEffect(repo) {
        while (true) {
            banner = repo.syncBanner()
            delay(30_000L)
        }
    }

    // ── Действия (мутации — репозиторий; откат/журнал внутри него).

    /** Ручной refresh (pull-to-refresh): RN handleRefresh, ошибки — без алерта. */
    fun refreshManual() {
        if (isManualRefreshing) return
        isManualRefreshing = true
        // Обновление показывает правду Room: политые строки уходят с «Нужен полив».
        waterAllRun = null
        scope.launch {
            try {
                // Журнал раньше GET: запись, отвалившаяся по таймауту при «онлайн», уходит здесь.
                repo.replayThenRefresh()
                refreshFailed = false
                everSynced = true
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                // Полоска ошибки над живым кэшем, НЕ полноэкранная (VAL-DASH-009).
                refreshFailed = true
            }
            isManualRefreshing = false
            banner = repo.syncBanner()
        }
    }

    /** Одиночный полив (RN waterMutation: onError — откат без алерта). */
    fun water(plantId: String) {
        if (plantId in wateringIds) return
        wateringIds = wateringIds + plantId
        scope.launch {
            try {
                repo.water(plantId, observation)
                careWrites++
                onCareSaved()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                // RN onError: rollback снимком без алерта; сеть оставляет
                // журнал («не сохранено» — метка карточки).
            } finally {
                wateringIds = wateringIds - plantId
            }
        }
    }

    /**
     * «Полить все», вариант C «Тихие галочки» (library/water-all-animation.md «Chosen variant»).
     *
     * Нажатие запоминает данные на момент нажатия и порядок видимых строк ([WaterAllRun]); по кадрам
     * на кнопках должных строк рисуются кольцо и галочка (60 мс лесенка, 400 мс на галочку), до конца
     * экран показывает снимок. Репозиторий при этом пишет полив сразу: журнал хранит его офлайн и
     * дошлёт одним POST, а выход с экрана посреди хореографии ничего не теряет. Это «равноценная
     * гарантия» из architecture.md §4: видимое обновление — в конце, запись — сразу.
     *
     * Запрос выполняется в [NonCancellable]: уход с экрана не обрывает POST на полпути (иначе журнал
     * дослал бы его второй раз). Ошибка сервера откатывает данные в репозитории; здесь — сообщение и
     * сброс запуска. Нет сети — честное сообщение в слоте сразу, часы вместо галочек, без «полито».
     * Повторное нажатие до конца запуска ничего не делает.
     */
    fun waterAll() {
        val current = waterAllRun
        if (current != null && (!current.finished || !current.requestDone)) return
        // Запуск мог быть сброшен (фильтр, обновление, фон), а его запрос ещё идёт.
        if (repo.waterAllInFlight.value) return
        if (dueCount == 0) return
        val visibleIds = filteredPlants.map { it.id }
        val dueIds = shownPlants
            .filter {
                wateringStatus(it.lastWateredDate, it.waterFrequencyDays, today, season, it.snoozedUntil) !=
                    WateringStatus.Healthy
            }
            .map { it.id }
            .toSet()
        val started = WaterAllRun(
            visibleDueIds = visibleIds.filter { it in dueIds },
            allDueIds = dueIds,
            visibleOrder = visibleIds,
            snapshot = shownPlants,
            unsavedSnapshot = shownUnsavedIds,
            reduceMotion = reduceMotion,
            startsOffline = !online,
        )
        waterAllRun = started
        // Кадры: отсчёт от первого кадра после нажатия, до конца провала пилюль.
        scope.launch {
            val startMs = withFrameMillis { it }
            var more = started.onFrame(0L)
            while (more && waterAllRun === started) {
                more = withFrameMillis { frameMs -> started.onFrame(frameMs - startMs) }
            }
        }
        scope.launch {
            try {
                val ran = withContext(NonCancellable) { repo.waterAll(season, onWritten = { started.written = true }) }
                if (!ran) {
                    // Репозиторий ещё занят прошлым «Полить все»: этот запуск ничего не пишет.
                    if (waterAllRun === started) waterAllRun = null
                    return@launch
                }
                started.offline = false
                started.requestDone = true
                careWrites++
                onCareSaved()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                if (isHeldForReplay(error)) {
                    // Полив лежит в журнале и уйдёт при появлении сети (одним POST).
                    started.offline = true
                    started.requestDone = true
                } else {
                    errorDialogMessage = error.message ?: error.toString()
                    // Откат уже в Room, но поток plants приносит его экрану позже ответа. До этого
                    // экран держит снимок, иначе строки на кадр уходят из фильтра («No plants found»).
                    started.failed = true
                    withTimeoutOrNull(WATER_ALL_ROLLBACK_WAIT_MS) {
                        snapshotFlow { plants }.first { waterAllRollbackVisible(it, started.allDueIds, today, season) }
                    }
                    if (waterAllRun === started) waterAllRun = null
                }
            }
        }
    }

    /**
     * Массовый перенос (`{"mode":"snooze"}`): без оптимистичности — список
     * меняется только после ответа (репозиторий: вызов → refresh). Нужна сеть:
     * офлайн — сразу сообщение, запроса нет; сеть пропала в пути — то же
     * сообщение; отказ сервера — диалог с ошибкой. В очередь не ставится.
     */
    fun postponeAll() {
        if (postponePending) return
        if (!online) {
            errorDialogMessage = postponeAllNetworkText
            return
        }
        postponePending = true
        scope.launch {
            try {
                repo.postponeAll()
                careWrites++
                onCareSaved()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                errorDialogMessage = if (isHeldForReplay(error)) {
                    postponeAllNetworkText
                } else {
                    error.message ?: error.toString()
                }
            } finally {
                postponePending = false
            }
        }
    }

    fun firstStepAction(step: FirstStep) {
        firstStepMessage = null
        when (step) {
            FirstStep.Plant -> onAddPlant()
            // The plant that needs water first; its screen has the big watering button.
            FirstStep.Water -> filterAndSortPlants(plants, "", DashboardFilter.All, today, season).firstOrNull()
                ?.let { onOpenPlant(it.id) } ?: onAddPlant()
            FirstStep.Reminders -> {
                if (firstStepBusy) return
                firstStepBusy = true
                scope.launch {
                    try {
                        when (val outcome = push.requestSubscribe(pushLanguage())) {
                            is PushOutcome.Subscribed -> {
                                firstSteps.remindersLive = true
                                showReminderHourPicker = true
                            }
                            is PushOutcome.Denied -> firstStepMessage = reminderDeniedText
                            is PushOutcome.Error -> firstStepMessage = outcome.message
                        }
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Throwable) {
                        firstStepMessage = error.message ?: error.toString()
                    } finally {
                        firstStepBusy = false
                    }
                }
            }
            FirstStep.Widget -> {
                val widgets = homeWidgets ?: return
                if (!widgets.requestPin()) {
                    showWidgetHowTo = true
                    return
                }
                // The launcher places the widget in its own dialog; look again while it may be open.
                scope.launch {
                    repeat(WIDGET_PIN_CHECKS) {
                        delay(WIDGET_PIN_CHECK_MS)
                        firstSteps.widgetChecks++
                    }
                }
            }
        }
    }

    fun changeViewMode(mode: LayoutMode) {
        // RN: setViewMode + AsyncStorage.setItem; здесь Flow перечитается сам.
        scope.launch { settings.setLayoutMode(mode) }
    }

    // The list and the "no plants found" state share one slot; the list measures it first.
    val resultsArea = rememberKeyboardOverlapArea()

    // ── Поверхность ──
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .statusBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ── Шапка: заголовок + имя + баннер синхронизации + режимы ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = Spacing.xl,
                        end = Spacing.xl,
                        top = Spacing.lg,
                        bottom = Spacing.sm,
                    ),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(Res.string.dashboard_myPlants),
                        style = MaterialTheme.typography.titleLarge,
                        color = scheme.onSurface,
                    )
                    if (!userName.isNullOrBlank()) {
                        Text(
                            text = userName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("dashboard_userName"),
                        )
                    }
                    val shown = banner
                    if (shown != null && shown.visible && hasPlants && shown.syncedAtLabel != null) {
                        Row(
                            modifier = Modifier.padding(top = Spacing.xxs),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
                        ) {
                            if (shown.showOfflineIcon) {
                                GtCloudOffMark(
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(Spacing.sm),
                                )
                            }
                            Text(
                                text = stringResource(Res.string.dashboard_lastSynced, shown.syncedAtLabel),
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (hasPlants) {
                    Row(
                        modifier = Modifier.padding(top = Spacing.xs),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
                    ) {
                        // RN ViewModeButton: активная — primary, неактивная —
                        // mutedForeground.
                        ViewModeButton(
                            selected = viewMode == LayoutMode.List,
                            label = stringResource(Res.string.a11y_viewModeList),
                            mark = { GtListViewMark(tint = it, modifier = Modifier.size(Spacing.lg)) },
                            onClick = { changeViewMode(LayoutMode.List) },
                        )
                        ViewModeButton(
                            selected = viewMode == LayoutMode.Card,
                            label = stringResource(Res.string.a11y_viewModeCard),
                            mark = { GtCardViewMark(tint = it, modifier = Modifier.size(Spacing.lg)) },
                            onClick = { changeViewMode(LayoutMode.Card) },
                        )
                        ViewModeButton(
                            selected = viewMode == LayoutMode.Grid,
                            label = stringResource(Res.string.a11y_viewModeGrid),
                            mark = { GtGridViewMark(tint = it, modifier = Modifier.size(Spacing.lg)) },
                            onClick = { changeViewMode(LayoutMode.Grid) },
                        )
                    }
                }
            }

            // ── Полоска ошибки чтения локальной базы (KMP: живая база).
            if (observationFailed.value) {
                Text(
                    text = stringResource(Res.string.dashboard_databaseError),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error,
                    modifier = Modifier.padding(horizontal = Spacing.xl),
                )
                Spacer(modifier = Modifier.height(Spacing.xs))
            }

            FirstStepsCard(
                state = firstSteps,
                onAction = ::firstStepAction,
                busy = firstStepBusy,
                message = firstStepMessage,
                modifier = Modifier.padding(horizontal = Spacing.xl).padding(bottom = Spacing.sm),
            )

            when (body) {
                // ── Первая загрузка: скелетон (RN isLoading → SkeletonLoader);
                // хедер уже виден, кости по текущему режиму.
                DashboardBody.Loading -> {
                    GtSkeleton(
                        mode = when (viewMode) {
                            LayoutMode.List -> GtSkeletonMode.List
                            LayoutMode.Card -> GtSkeletonMode.Card
                            LayoutMode.Grid -> GtSkeletonMode.Grid
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                // ── Первая загрузка не подтвердила данные (ошибка refresh или
                // офлайн без кэша): честная ошибка + «Повторить», не пустой сад.
                DashboardBody.LoadFailed -> {
                    RefreshableEmptyState(
                        isRefreshing = isManualRefreshing,
                        onRefresh = { refreshManual() },
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(Spacing.md),
                            modifier = Modifier.padding(Spacing.xl),
                        ) {
                            Text(
                                text = stringResource(Res.string.dashboard_loadFailed),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.error,
                                textAlign = TextAlign.Center,
                            )
                            if (isManualRefreshing) {
                                CircularProgressIndicator(
                                    color = scheme.secondary,
                                    modifier = Modifier
                                        .size(Spacing.lg + Spacing.xxs)
                                        .testTag("dashboard_retry_pending"),
                                )
                            }
                            PrimaryButton(
                                text = stringResource(Res.string.progress_retry),
                                onClick = { refreshManual() },
                                enabled = !isManualRefreshing,
                                modifier = Modifier.testTag("dashboard_retry"),
                            )
                        }
                    }
                }

                // ── Синхронизация подтвердила пустой сад (RN empty state).
                DashboardBody.Empty -> {
                    RefreshableEmptyState(
                        isRefreshing = isManualRefreshing,
                        onRefresh = { refreshManual() },
                        modifier = Modifier.weight(1f),
                    ) {
                        // One «Add» on screen: while «First steps» offers it, the empty state does not.
                        val cardAdds = firstSteps.offersAddPlant
                        GtEmptyState(
                            title = stringResource(Res.string.dashboard_noPlants),
                            message = stringResource(Res.string.dashboard_startTracking),
                            actionLabel = if (cardAdds) null else stringResource(Res.string.dashboard_addPlant),
                            onAction = if (cardAdds) null else onAddPlant,
                        )
                    }
                }

                // ── Есть растения: поиск/фильтры/действия/список ──
                DashboardBody.Plants -> {
                    // Поиск (имя + локация) с кнопкой очистки.
                    GtTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = "",
                        placeholder = stringResource(Res.string.dashboard_search),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.xl),
                        leadingIcon = {
                            GtSearchMark(
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(Spacing.lg),
                            )
                        },
                        trailingIcon = if (searchQuery.isEmpty()) {
                            null
                        } else {
                            {
                                val clearLabel = stringResource(Res.string.a11y_clearSearch)
                                Box(
                                    modifier = Modifier
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            role = Role.Button,
                                        ) { searchQuery = "" }
                                        .semantics { contentDescription = clearLabel }
                                        .padding(Spacing.xxs),
                                ) {
                                    GtCloseMark(
                                        tint = scheme.onSurfaceVariant,
                                        modifier = Modifier.size(Spacing.lg),
                                    )
                                }
                            }
                        },
                    )
                    Spacer(modifier = Modifier.height(Spacing.sm))

                    // Фильтр-чипы (FilterTab): счётчик — только у needsWater.
                    DashboardFilterRow(
                        filter = filter,
                        dueCount = dueCount,
                        onSelect = {
                            // Другой фильтр отпускает политые строки (вариант C).
                            if (it != filter) waterAllRun = null
                            filter = it
                        },
                    )
                    Spacer(modifier = Modifier.height(Spacing.sm))

                    // Слот массовых действий: кнопки и баннер делят одно место постоянной высоты
                    // (кнопки всегда измерены, баннер — поверх, crossfade); слот остаётся, пока
                    // запуск держит строки на фильтре, — строки под ним не прыгают.
                    if (filter == DashboardFilter.NeedsWater && (dueCount > 0 || run != null)) {
                        val content = when {
                            run == null -> BulkSlotContent.Buttons
                            else -> run.slotContent(unsavedIds).let {
                                if (it == BulkSlotContent.Empty && dueCount > 0) BulkSlotContent.Buttons else it
                            }
                        }
                        BulkActionSlot(
                            content = content,
                            dueCount = run?.dueCount ?: dueCount,
                            postponeEnabled = !postponePending,
                            // Запрос прошлого запуска ещё идёт (запуск сброшен уходом с фильтра).
                            waterAllEnabled = !waterAllBusy,
                            onWaterAll = { waterAll() },
                            onPostponeAll = { postponeAll() },
                        )
                        Spacer(modifier = Modifier.height(Spacing.sm))
                    }

                    // Полоска ошибки ручного refresh над живым списком
                    // (VAL-DASH-009; полноэкранной ошибки поверх данных нет).
                    if (refreshFailed) {
                        Text(
                            text = stringResource(Res.string.dashboard_refreshFailed),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.error,
                            modifier = Modifier.padding(horizontal = Spacing.xl),
                        )
                        Spacer(modifier = Modifier.height(Spacing.xs))
                    }

                    // Вариант C: политые строки остаются на «Нужен полив» в исходном порядке
                    // (уже здоровыми), пока пользователь не уйдёт с фильтра. Скрытые поиском
                    // растения в список не попадают — держится только видимое на момент нажатия.
                    val renderPlants = if (run != null) {
                        val matching = filterAndSortPlants(shownPlants, searchQuery, DashboardFilter.All, today, season)
                            .mapTo(HashSet()) { it.id }
                        renderPlantsDuringSnap(
                            filteredPlants = filteredPlants,
                            allPlants = shownPlants,
                            snapHeldIds = run.visibleOrder.filterTo(HashSet()) { it in matching },
                            snapOrderIds = run.visibleOrder,
                        )
                    } else {
                        filteredPlants
                    }
                    if (renderPlants.isEmpty()) {
                        // Пустой результат поиска/фильтра — ОТДЕЛЬНЫЙ empty-state
                        // (RN noPlantsFound + tryDifferentSearch/tryDifferentFilter).
                        RefreshableEmptyState(
                            isRefreshing = isManualRefreshing,
                            onRefresh = { refreshManual() },
                            // The search keyboard stays up while this shows.
                            modifier = Modifier.weight(1f).padAboveKeyboard(resultsArea),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                                modifier = Modifier.padding(Spacing.xxl + Spacing.xs),
                            ) {
                                if (searchQuery.isNotEmpty()) {
                                    GtSearchMark(
                                        tint = scheme.onSurfaceVariant,
                                        modifier = Modifier.size(Spacing.xxl + Spacing.lg),
                                    )
                                } else {
                                    GtFunnelMark(
                                        tint = scheme.onSurfaceVariant,
                                        modifier = Modifier.size(Spacing.xxl + Spacing.lg),
                                    )
                                }
                                Text(
                                    text = stringResource(Res.string.dashboard_noPlantsFound),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = scheme.onSurface,
                                )
                                Text(
                                    text = if (searchQuery.isEmpty()) {
                                        stringResource(Res.string.dashboard_tryDifferentFilter)
                                    } else {
                                        stringResource(Res.string.dashboard_tryDifferentSearch)
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        // Список/сетка с pull-to-refresh (RN RefreshControl на
                        // FlatList; хедер и фильтры вне зоны тяги — как у RN).
                        PullToRefreshBox(
                            isRefreshing = isManualRefreshing,
                            onRefresh = { refreshManual() },
                            modifier = Modifier.weight(1f).measureKeyboardOverlapArea(resultsArea),
                        ) {
                            when (viewMode) {
                                LayoutMode.Grid -> PlantsGrid(
                                    plants = renderPlants,
                                    unsavedIds = shownUnsavedIds,
                                    wateringIds = wateringIds,
                                    wateringOrder = wateringOrder,
                                    waterWrites = waterWrites,
                                    waterSource = observation,
                                    selectedPlantId = selectedPlantId,
                                    bulk = run,
                                    today = today,
                                    season = season,
                                    onOpenPlant = onOpenPlant,
                                    leadScope = scope,
                                    onWater = ::water,
                                )
                                else -> PlantsList(
                                    plants = renderPlants,
                                    unsavedIds = shownUnsavedIds,
                                    wateringIds = wateringIds,
                                    wateringOrder = wateringOrder,
                                    waterWrites = waterWrites,
                                    waterSource = observation,
                                    selectedPlantId = selectedPlantId,
                                    bulk = run,
                                    today = today,
                                    season = season,
                                    cardMode = viewMode == LayoutMode.Card,
                                    onOpenPlant = onOpenPlant,
                                    onWater = ::water,
                                    leadScope = scope,
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── Smart camera (always, also on the empty dashboard) and the «+» FAB (RN: only with plants).
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(Spacing.xl),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onOpenSmartCamera != null) {
                GtSmartCameraButton(
                    onClick = onOpenSmartCamera,
                    contentDescription = stringResource(Res.string.a11y_smartCamera),
                    active = resumed,
                )
            }
            if (hasPlants) {
                val addLabel = stringResource(Res.string.a11y_addPlant)
                Box(
                    modifier = Modifier
                        .size(Sizes.smartCameraButton)
                        .background(scheme.primary, CircleShape)
                        .clickable(role = Role.Button, onClick = onAddPlant)
                        .semantics { contentDescription = addLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    GtPlusMark(
                        tint = scheme.onPrimary,
                        modifier = Modifier.size(Spacing.xxl + Spacing.xs),
                    )
                }
            }
        }
    }

    // Ошибка массового полива (RN onError waterAllMutation: showAlert).
    val dialogMessage = errorDialogMessage
    if (dialogMessage != null) {
        GtAlertDialog(
            title = stringResource(Res.string.common_error),
            message = dialogMessage,
            buttons = listOf(GtAlertButton(text = "OK")),
            onDismissRequest = { errorDialogMessage = null },
        )
    }
    if (showReminderHourPicker) {
        NotificationHourPicker(
            currentHour = notificationHour,
            onPick = { time ->
                showReminderHourPicker = false
                scope.launch {
                    try {
                        session.updateNotificationTime(time)
                        Haptics.success()
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Throwable) {
                        errorDialogMessage = error.message ?: error.toString()
                    }
                }
            },
            onDismiss = { showReminderHourPicker = false },
        )
    }
    if (showWidgetHowTo) {
        GtAlertDialog(
            title = stringResource(Res.string.firstSteps_widgetHowToTitle),
            message = stringResource(Res.string.firstSteps_widgetHowToBody),
            buttons = listOf(GtAlertButton(text = stringResource(Res.string.common_done))),
            onDismissRequest = { showWidgetHowTo = false },
        )
    }
}

/** After a pin request: how often and how long the card looks for the new widget. */
private const val WIDGET_PIN_CHECKS = 15
private const val WIDGET_PIN_CHECK_MS = 1_000L

/**
 * Empty state inside the same pull-to-refresh as the plant list (RN allowed
 * RefreshControl on an empty FlatList). The gesture needs a scrollable child,
 * so the content scrolls; a min height of the viewport keeps it centred.
 */
@Composable
private fun RefreshableEmptyState(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val viewportHeight = maxHeight
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = viewportHeight)
                        // The FAB band stays free: on a narrow phone the text ended right next to the camera button.
                        .padding(bottom = Sizes.fabBand),
                    contentAlignment = Alignment.Center,
                    content = content,
                )
            }
        }
    }
}

/**
 * Кнопка переключателя вида (RN ViewModeButton 34×34): фон primary-альфа при
 * выборе; GtIconButton даёт рамку и side 38 (компонент M5 «переключатель
 * вида»); tint — primary при выборе, иначе mutedForeground.
 */
@Composable
private fun ViewModeButton(
    selected: Boolean,
    label: String,
    mark: @Composable (Color) -> Unit,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    GtIconButton(
        onClick = onClick,
        contentDescription = label,
        selected = selected,
    ) {
        mark(if (selected) scheme.secondary else scheme.onSurfaceVariant)
    }
}

/**
 * Слот массовых действий постоянной высоты: подсказка + две кнопки измеряются всегда (их высота — высота
 * слота), баннер лежит поверх в тех же границах. Смена содержимого — crossfade
 * [Motion.WaterAllSlotCrossfadeMs], уход «N полито» — [Motion.BulkWaterBannerFadeMs]. Спрятанные кнопки не
 * нажимаются и не видны доступности.
 */
@Composable
private fun BulkActionSlot(
    content: BulkSlotContent,
    dueCount: Int,
    postponeEnabled: Boolean,
    waterAllEnabled: Boolean,
    onWaterAll: () -> Unit,
    onPostponeAll: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val buttonsShown = content == BulkSlotContent.Buttons
    val buttonsAlpha by animateFloatAsState(
        targetValue = if (buttonsShown) 1f else 0f,
        animationSpec = tween(Motion.WaterAllSlotCrossfadeMs),
        label = "bulkButtons",
    )
    val bannerSpec = tween<Float>(
        if (content == BulkSlotContent.Empty) Motion.BulkWaterBannerFadeMs else Motion.WaterAllSlotCrossfadeMs,
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.xl)
            .testTag(BULK_SLOT_TAG),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(buttonsAlpha)
                .then(if (buttonsShown) Modifier else Modifier.clearAndSetSemantics {}),
        ) {
            // The server picks the plants for both actions; search only narrows the visible list.
            Text(
                text = stringResource(Res.string.dashboard_bulkScope),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dashboard_bulkScope"),
            )
            Spacer(modifier = Modifier.height(Spacing.xs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                BulkActionButton(
                    text = stringResource(Res.string.dashboard_waterAll),
                    contentDescription = stringResource(Res.string.a11y_waterAll),
                    icon = { GtWaterDropMark(tint = it, modifier = Modifier.size(Spacing.md + Spacing.xxs)) },
                    container = scheme.primary,
                    contentColor = scheme.onPrimary,
                    enabled = buttonsShown && waterAllEnabled,
                    modifier = Modifier.weight(1f),
                    onClick = onWaterAll,
                )
                BulkActionButton(
                    text = stringResource(Res.string.dashboard_postponeAll),
                    contentDescription = stringResource(Res.string.a11y_postponeAll),
                    icon = { GtClockMark(tint = it, modifier = Modifier.size(Spacing.md + Spacing.xxs)) },
                    container = scheme.surfaceVariant,
                    contentColor = scheme.onSurfaceVariant,
                    enabled = buttonsShown && postponeEnabled,
                    modifier = Modifier.weight(1f),
                    onClick = onPostponeAll,
                )
            }
        }
        Crossfade(
            targetState = content,
            animationSpec = bannerSpec,
            modifier = Modifier.matchParentSize(),
            label = "bulkBanner",
        ) { shown ->
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when (shown) {
                    BulkSlotContent.Pending -> BulkWaterBanner(pendingCount = dueCount, successCount = null)
                    BulkSlotContent.Success -> BulkWaterBanner(pendingCount = null, successCount = dueCount)
                    BulkSlotContent.Offline -> BulkWaterBanner(
                        pendingCount = null,
                        successCount = null,
                        offlineMessage = stringResource(Res.string.dashboard_waterAllOffline),
                    )
                    BulkSlotContent.Buttons, BulkSlotContent.Empty -> Unit
                }
            }
        }
    }
}

/** Test tag of the bulk-action slot (buttons and the water-all banner share it). */
private const val BULK_SLOT_TAG = "dashboard_bulkSlot"

/** Кнопка массового действия (RN Water All / Postpone All). */
@Composable
private fun BulkActionButton(
    text: String,
    contentDescription: String,
    icon: @Composable (Color) -> Unit,
    container: Color,
    contentColor: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(Radii.md)
    Row(
        modifier = modifier
            .heightIn(min = Sizes.touch)
            .background(if (enabled) container else scheme.surfaceVariant, shape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription }
            .padding(vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.CenterHorizontally),
    ) {
        icon(contentColor)
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Счётчик и success-фраза массового полива. В CJK-письменностях числительное
 * со счётным словом пишется слитно («3株…»); в корейском арабская цифра со
 * счётным словом тоже не получает ASCII-пробел («3개…»). В письменностях со
 * словоразделительными пробелами стык остаётся RN-формой `"N <фраза>"`.
 * internal — для регрессионного jvmTest.
 */
internal fun bulkWateredCountText(count: Int, wateredPhrase: String): String =
    if (usesAsianCounterScript(wateredPhrase)) "$count$wateredPhrase" else "$count $wateredPhrase"

private fun usesAsianCounterScript(text: String): Boolean = text.any { ch ->
    ch in '\u4E00'..'\u9FFF' || // Han
        ch in '\u3040'..'\u30FF' || // хирагана + катакана
        ch in '\uAC00'..'\uD7AF' // корейские слоги
}

/**
 * Баннер массового полива: pending «Поливаем N растений/растения/растение…» /
 * success «N полито» (RN dashboard.wateringAllPending / plantsWatered).
 *
 * Success-фраза склоняется по числу политых, pending-глагольная — тоже
 * (VAL-DASH-006; см. тексты в ветках ниже); сам счётчик всегда отдельным
 * числом перед фразой в success — структура строки
 * RN `"{count} {plantsWatered}"`. internal — для регрессионного jvmTest
 * плюрализма (BulkWaterBannerPluralTest).
 */
@Composable
internal fun BulkWaterBanner(
    pendingCount: Int?,
    successCount: Int?,
    modifier: Modifier = Modifier,
    /** Нет сети: полив в журнале телефона — значок «нет облака» и честный текст вместо «полито». */
    offlineMessage: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val pending = pendingCount != null
    val background = if (pending) {
        scheme.primary.copy(alpha = BulkPendingAlpha)
    } else {
        scheme.primary.copy(alpha = StatusPillAlpha)
    }
    val shape = RoundedCornerShape(Radii.lg)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(background, shape)
            .borderHairline(scheme.primary.copy(alpha = BulkBannerBorderAlpha), shape)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (offlineMessage != null) {
            GtCloudOffMark(tint = scheme.onSurfaceVariant, modifier = Modifier.size(Spacing.lg + Spacing.xxs))
        } else if (pending) {
            CircularProgressIndicator(
                color = scheme.secondary,
                modifier = Modifier.size(Spacing.lg + Spacing.xxs),
            )
        } else {
            GtCheckMark(tint = scheme.secondary, modifier = Modifier.size(Spacing.lg + Spacing.xxs))
        }
        val text = if (offlineMessage != null) {
            offlineMessage
        } else if (pendingCount != null) {
            // Плюрализм pending-баннера (VAL-DASH-006): ru 1/21 → «растение»,
            // 2/22 → «растения», 5/25 → «растений»; en во всех количествах —
            // «plants», как было.
            pluralStringResource(
                Res.plurals.dashboard_wateringAllPending,
                pendingCount,
                pendingCount,
            )
        } else if (successCount != null) {
            // Плюрализм существительного по числу политых (VAL-DASH-006):
            // ru 1/21 → «растение», 2/22 → «растения», 5/25 → «растений»;
            // en во всех количествах — «plants watered», как было.
            bulkWateredCountText(
                successCount,
                pluralStringResource(
                    Res.plurals.dashboard_plantsWatered,
                    successCount,
                ),
            )
        } else {
            ""
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = scheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Список и карточки (RN FlatList numColumns=1; card — градиент на фото).
 * Строки запуска «Полить все» ([bulk]) вместо кнопки полива показывают [GtBulkCheckButton] того же
 * размера, их пилюли гаснут вместе в конце хореографии.
 */
@Composable
private fun PlantsList(
    plants: List<PlantDto>,
    unsavedIds: Set<String>,
    wateringIds: Set<String>,
    wateringOrder: WateringSlotOrder?,
    waterWrites: List<DashboardWaterWrite>,
    waterSource: Any,
    selectedPlantId: String?,
    bulk: WaterAllRun?,
    today: LocalDate,
    season: SeasonContext,
    cardMode: Boolean,
    onOpenPlant: (String) -> Unit,
    onWater: (String) -> Unit,
    leadScope: CoroutineScope,
) {
    val state = rememberLazyListState()
    if (wateringOrder != null) {
        HoldWateringSlot(plants, wateringOrder, waterWrites, columns = 1, waterSource, { state.firstVisibleItemIndex }) { index ->
            state.requestScrollToItem(index, state.firstVisibleItemScrollOffset)
        }
    }
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize().testTag(PLANTS_TAG),
        contentPadding = PaddingValues(
            start = Spacing.xl,
            end = Spacing.xl,
            bottom = Sizes.fabBand,
        ),
        verticalArrangement = Arrangement.spacedBy(if (cardMode) Spacing.lg else Spacing.sm),
    ) {
        itemsIndexed(plants, key = { _, plant -> plant.id }) { _, plant ->
            val waterColor = statusAccent(plant, today, season)
            val pill = statusPill(plant, today, season)
            val inBulk = bulk != null && plant.id in bulk.allDueIds
            val item: @Composable (Modifier) -> Unit = { mod ->
                if (cardMode) {
                    PlantCard(
                        plant = plant,
                        today = today,
                        season = season,
                        statusText = pill.text,
                        statusColor = pill.color,
                        statusBg = pill.bg,
                        isWatering = plant.id in wateringIds,
                        unsaved = plant.id in unsavedIds,
                        selected = plant.id == selectedPlantId,
                        bulk = if (inBulk) bulk else null,
                        onOpenPlant = onOpenPlant,
                        onWater = onWater,
                        leadScope = leadScope,
                        modifier = mod,
                    )
                } else {
                    PlantListItem(
                        plant = plant,
                        today = today,
                        season = season,
                        statusText = pill.text,
                        statusColor = pill.color,
                        statusBg = pill.bg,
                        accentColor = waterColor,
                        isWatering = plant.id in wateringIds,
                        unsaved = plant.id in unsavedIds,
                        selected = plant.id == selectedPlantId,
                        bulk = if (inBulk) bulk else null,
                        onOpenPlant = onOpenPlant,
                        onWater = onWater,
                        leadScope = leadScope,
                        modifier = mod,
                    )
                }
            }
            item(Modifier.animateItem())
        }
    }
}

/** Сетка: [plantGridColumns] колонок (телефон — 3, RN numColumns=3; GRID_GAP=10 → [Spacing.sm]). */
@Composable
private fun PlantsGrid(
    plants: List<PlantDto>,
    unsavedIds: Set<String>,
    wateringIds: Set<String>,
    wateringOrder: WateringSlotOrder?,
    waterWrites: List<DashboardWaterWrite>,
    waterSource: Any,
    selectedPlantId: String?,
    bulk: WaterAllRun?,
    today: LocalDate,
    season: SeasonContext,
    onOpenPlant: (String) -> Unit,
    onWater: (String) -> Unit,
    leadScope: CoroutineScope,
) {
    val state = rememberLazyGridState()
    val widthClass = LocalGtWidthClass.current
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val columns = plantGridColumns(widthClass, maxWidth - Spacing.lg * 2)
        if (wateringOrder != null) {
            HoldWateringSlot(plants, wateringOrder, waterWrites, columns, waterSource, { state.firstVisibleItemIndex }) { index ->
                state.requestScrollToItem(index, state.firstVisibleItemScrollOffset)
            }
        }
        LazyVerticalGrid(
            state = state,
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize().testTag(PLANTS_TAG),
            contentPadding = PaddingValues(
                start = Spacing.lg,
                end = Spacing.lg,
                bottom = Sizes.fabBand,
            ),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            itemsIndexed(plants, key = { _, plant -> plant.id }) { _, plant ->
                PlantGridCell(
                    plant = plant,
                    today = today,
                    season = season,
                    isWatering = plant.id in wateringIds,
                    unsaved = plant.id in unsavedIds,
                    selected = plant.id == selectedPlantId,
                    bulk = if (bulk != null && plant.id in bulk.allDueIds) bulk else null,
                    onOpenPlant = onOpenPlant,
                    onWater = onWater,
                    leadScope = leadScope,
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

/**
 * Outline of a plant row, card or grid cell. The plant open in the detail pane gets the accent ring;
 * the ring is drawn over the content, so a photo does not hide it.
 */
private fun Modifier.plantOutline(selected: Boolean, idle: Color?, accent: Color, shape: Shape): Modifier = when {
    selected -> border(Sizes.selectionBorder, accent, shape)
    idle != null -> borderHairline(idle, shape)
    else -> this
}

/** Test tag of the scrolling plant list/grid. */
private const val PLANTS_TAG = "dashboard_plants"

/** Цвет-акцент статуса (RN accentColor: overdue→destructive, today→amber, иначе primary). */
@Composable
private fun statusAccent(plant: PlantDto, today: LocalDate, season: SeasonContext): Color {
    val scheme = MaterialTheme.colorScheme
    return when (wateringStatus(plant.lastWateredDate, plant.waterFrequencyDays, today, season, plant.snoozedUntil)) {
        WateringStatus.Overdue -> scheme.error
        WateringStatus.Today -> greenThumbExtendedColors().amber
        WateringStatus.Healthy -> scheme.tertiary
    }
}

/** Текст/цвет/фон пилюли статуса (RN getStatusInfo; today → amberBg-токен). */
private data class StatusPillInfo(val text: String, val color: Color, val bg: Color)

@Composable
private fun statusPill(plant: PlantDto, today: LocalDate, season: SeasonContext): StatusPillInfo {
    val scheme = MaterialTheme.colorScheme
    val extended = greenThumbExtendedColors()
    val days = daysUntilWatering(plant.lastWateredDate, plant.waterFrequencyDays, today, season, plant.snoozedUntil)
    return when (wateringStatus(plant.lastWateredDate, plant.waterFrequencyDays, today, season, plant.snoozedUntil)) {
        WateringStatus.Overdue -> StatusPillInfo(
            text = pluralStringResource(Res.plurals.plant_overdue, -days, -days),
            color = scheme.error,
            bg = scheme.error.copy(alpha = StatusPillAlpha),
        )
        WateringStatus.Today -> StatusPillInfo(
            text = stringResource(Res.string.plant_waterToday),
            color = extended.amber,
            bg = extended.amberBg,
        )
        WateringStatus.Healthy -> StatusPillInfo(
            text = pluralStringResource(Res.plurals.plant_daysLeft, days, days),
            color = scheme.tertiary,
            bg = scheme.primary.copy(alpha = StatusPillAlpha),
        )
    }
}

/** Пилюля статуса: иконка-капля + текст (RN water-outline + text 11/600). */
@Composable
private fun StatusPill(
    text: String,
    color: Color,
    bg: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .background(bg, RoundedCornerShape(Radii.sm))
            .padding(horizontal = Spacing.xs, vertical = Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
    ) {
        GtWaterDropMark(tint = color, modifier = Modifier.size(Spacing.sm))
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
        )
    }
}

/**
 * Строка списка (RN renderListItem): фото 56, имя, локация, пилюля статуса,
 * справа — полив (не-healthy) / галочка (healthy) / спиннер (поливается).
 */
@Composable
private fun PlantListItem(
    plant: PlantDto,
    today: LocalDate,
    season: SeasonContext,
    statusText: String,
    statusColor: Color,
    statusBg: Color,
    accentColor: Color,
    isWatering: Boolean,
    unsaved: Boolean,
    selected: Boolean,
    bulk: WaterAllRun?,
    onOpenPlant: (String) -> Unit,
    onWater: (String) -> Unit,
    leadScope: CoroutineScope,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = greenThumbExtendedColors()
    val openLabel = stringResource(Res.string.a11y_openPlant, plant.name)
    val waterLabel = stringResource(Res.string.a11y_waterPlant, plant.name)
    val shape = RoundedCornerShape(Radii.lg)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.surface)
            .plantOutline(selected, extended.cardBorder, scheme.tertiary, shape)
            .semantics {
                contentDescription = openLabel
                if (selected) this.selected = true
            }
            .clickable(role = Role.Button, onClick = { onOpenPlant(plant.id) })
            // Левый акцент статуса (RN borderLeftWidth 3): поверх фона и
            // рамки, под контентом.
            .drawBehind {
                drawRect(
                    color = accentColor,
                    size = Size((Spacing.xxs * 3f / 4).toPx(), size.height),
                )
            }
            .padding(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        PlantPhoto(plant = plant, side = Spacing.xxl * 2 + Spacing.xs, iconSize = Spacing.xl)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            Text(
                text = plant.name,
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
            ) {
                GtLocationMark(
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(Spacing.sm),
                )
                Text(
                    text = plant.location,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // «не сохранено» — в строке пилюли: высота строки не меняется (вариант C).
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                StatusPill(text = statusText, color = statusColor, bg = statusBg, modifier = bulkPillModifier(bulk))
                if (unsaved) UnsavedMark(color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f, fill = false))
            }
        }
        // RN WaterButtonWithParticles compact: спиннер живёт ВНУТРИ кнопки
        // (isWatering), всплеск частиц поверх — в компоненте.
        if (bulk != null) {
            GtBulkCheckButton(
                progress = { bulk.checkProgress(plant.id) },
                queued = { bulk.queued(unsaved) },
                compact = true,
                contentDescription = waterLabel,
            )
        } else if (wateringStatus(plant.lastWateredDate, plant.waterFrequencyDays, today, season, plant.snoozedUntil) !=
            WateringStatus.Healthy
        ) {
            GtWaterButton(
                onWater = { onWater(plant.id) },
                leadScope = leadScope,
                isWatering = isWatering,
                compact = true,
                contentDescription = waterLabel,
            )
        } else {
            GtCheckMark(
                tint = scheme.secondary.copy(alpha = 0.4f),
                modifier = Modifier.size(Spacing.lg + Spacing.xxs),
            )
        }
    }
}

/**
 * Карточка (RN renderCardItem): квадратное фото с градиентом и именем,
 * под ним локация + пилюля, полная ширина кнопки полива.
 */
@Composable
private fun PlantCard(
    plant: PlantDto,
    today: LocalDate,
    season: SeasonContext,
    statusText: String,
    statusColor: Color,
    statusBg: Color,
    isWatering: Boolean,
    unsaved: Boolean,
    selected: Boolean,
    bulk: WaterAllRun?,
    onOpenPlant: (String) -> Unit,
    onWater: (String) -> Unit,
    leadScope: CoroutineScope,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = greenThumbExtendedColors()
    val openLabel = stringResource(Res.string.a11y_openPlant, plant.name)
    val waterLabel = stringResource(Res.string.a11y_waterPlant, plant.name)
    val shape = RoundedCornerShape(Radii.xl)
    Column(
        modifier = modifier
            .gtCardWidth()
            .clip(shape)
            .background(scheme.surface)
            .plantOutline(selected, extended.cardBorder, scheme.tertiary, shape)
            .clickable(role = Role.Button, onClick = { onOpenPlant(plant.id) })
            .semantics {
                contentDescription = openLabel
                if (selected) this.selected = true
            },
    ) {
        // Фото с градиентом и именем (RN LinearGradient нижние 45%).
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(scheme.surfaceVariant),
        ) {
            PlantPhoto(
                plant = plant,
                side = null,
                iconSize = Spacing.xxl + Spacing.lg,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.45f)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.7f),
                        ),
                    )
                    .padding(start = Spacing.md, end = Spacing.md, bottom = Spacing.sm),
                contentAlignment = Alignment.BottomStart,
            ) {
                Text(
                    text = plant.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(
            modifier = Modifier.padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
                ) {
                    GtLocationMark(
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(Spacing.md),
                    )
                    Text(
                        text = plant.location,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (unsaved) {
                    UnsavedMark(
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = Spacing.xs).weight(1f, fill = false),
                    )
                }
                StatusPill(text = statusText, color = statusColor, bg = statusBg, modifier = bulkPillModifier(bulk))
            }
            if (bulk != null) {
                // Кнопка остаётся до ухода с фильтра: карточка не укорачивается в конце хореографии.
                GtBulkCheckButton(
                    progress = { bulk.checkProgress(plant.id) },
                    queued = { bulk.queued(unsaved) },
                    label = if (bulk.requestDone && bulk.finished && !bulk.queued(unsaved)) {
                        stringResource(Res.string.plant_watered)
                    } else {
                        stringResource(Res.string.plant_water)
                    },
                    contentDescription = waterLabel,
                )
            } else {
                val status = wateringStatus(plant.lastWateredDate, plant.waterFrequencyDays, today, season, plant.snoozedUntil)
                if (status != WateringStatus.Healthy) {
                    GtWaterButton(
                        onWater = { onWater(plant.id) },
                        leadScope = leadScope,
                        isWatering = isWatering,
                        label = stringResource(Res.string.plant_water),
                        successLabel = stringResource(Res.string.plant_watered),
                        contentDescription = waterLabel,
                    )
                }
            }
        }
    }
}

/**
 * Ячейка сетки (RN renderGridItem): квадрат, фото, градиент на всю высоту
 * (locations 0/0.45/1), внизу слева счётчик дней и под ним имя на всю ширину
 * (M12a UX1: раньше счётчик справа лежал поверх имени), кнопка полива в
 * правом верхнем углу (не-healthy).
 */
@Composable
private fun PlantGridCell(
    plant: PlantDto,
    today: LocalDate,
    season: SeasonContext,
    isWatering: Boolean,
    unsaved: Boolean,
    selected: Boolean,
    bulk: WaterAllRun?,
    onOpenPlant: (String) -> Unit,
    onWater: (String) -> Unit,
    leadScope: CoroutineScope,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val extended = greenThumbExtendedColors()
    val openLabel = stringResource(Res.string.a11y_openPlant, plant.name)
    val waterLabel = stringResource(Res.string.a11y_waterPlant, plant.name)
    val status = wateringStatus(plant.lastWateredDate, plant.waterFrequencyDays, today, season, plant.snoozedUntil)
    val days = daysUntilWatering(plant.lastWateredDate, plant.waterFrequencyDays, today, season, plant.snoozedUntil)
    val needsWater = status != WateringStatus.Healthy
    val accent = statusAccent(plant, today, season)
    val numberColor = when (status) {
        WateringStatus.Overdue -> scheme.error
        WateringStatus.Today -> extended.amber
        WateringStatus.Healthy -> Color.White
    }
    val shape = RoundedCornerShape(Radii.sm)
    Box(
        modifier = modifier
            .aspectRatio(1f),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(Color.Black)
                .plantOutline(selected, null, scheme.tertiary, shape)
                .semantics {
                    contentDescription = openLabel
                    if (selected) this.selected = true
                }
                .clickable(role = Role.Button, onClick = { onOpenPlant(plant.id) })
                // Левый акцент статуса — RN borderLeftWidth 3.
                .drawBehind {
                    drawRect(
                        color = accent,
                        size = Size((Spacing.xxs * 3f / 4).toPx(), size.height),
                    )
                },
        ) {
            PlantPhoto(
                plant = plant,
                side = null,
                iconSize = Spacing.xxl + Spacing.xs,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.45f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.85f),
                        ),
                    )
                    .padding(
                        start = Spacing.xxs / 2 + Spacing.xxs,
                        end = Spacing.xxs / 2 + Spacing.xxs,
                        bottom = Spacing.xxs,
                    ),
                contentAlignment = Alignment.BottomStart,
            ) {
                // The day count sits on its own line above the name, at the start edge: in a ~110 dp cell at
                // large font a side-by-side badge leaves the name too narrow, an overlaid badge covered its last
                // line, and the end edge belongs to the water button.
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(Spacing.xxs / 2),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
                    ) {
                        Text(
                            text = days.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = numberColor,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .then(bulkPillModifier(bulk))
                                .testTag("dashboard_grid_days_${plant.id}")
                                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(Spacing.xxs))
                                .padding(horizontal = Spacing.xxs, vertical = Spacing.xxs / 2),
                        )
                        if (unsaved) UnsavedMark(color = Color.White, modifier = Modifier.weight(1f, fill = false))
                    }
                    GridPlantName(
                        name = plant.name,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dashboard_grid_name_${plant.id}"),
                    )
                }
            }
            // Кнопка полива — правый верхний угол (только не-healthy; RN
            // WaterButtonWithParticles compact: спиннер/частицы внутри).
            if (bulk != null) {
                GtBulkCheckButton(
                    progress = { bulk.checkProgress(plant.id) },
                    queued = { bulk.queued(unsaved) },
                    compact = true,
                    contentDescription = waterLabel,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(Spacing.xxs),
                )
            } else if (needsWater) {
                GtWaterButton(
                    onWater = { onWater(plant.id) },
                    leadScope = leadScope,
                    isWatering = isWatering,
                    compact = true,
                    contentDescription = waterLabel,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(Spacing.xxs),
                )
            }
        }
    }
}

/** Пилюли строк запуска «Полить все» гаснут вместе в конце хореографии (читается при рисовании). */
private fun bulkPillModifier(bulk: WaterAllRun?): Modifier =
    if (bulk == null) Modifier else Modifier.graphicsLayer { alpha = bulk.pillAlpha() }

/**
 * Метка «не сохранено» в одну строку с пилюлей: не добавляет строке высоты. Длинный перевод
 * (ru «не сохранено» в узкой строке списка) не обрезается многоточием, а чуть уменьшает шрифт;
 * многоточие остаётся только запасным случаем для крупного системного шрифта.
 */
@Composable
private fun UnsavedMark(color: Color, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.labelSmall
    BasicText(
        text = stringResource(Res.string.dashboard_unsaved),
        style = style.copy(color = color),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = style.fontSize * 0.75f, maxFontSize = style.fontSize),
        modifier = modifier,
    )
}

/**
 * Фото растения: [side] задан — квадрат (список), null — размеры родителя
 * (карточка/сетка). Пустой photo_url → плейсхолдер-лист (RN Ionicons leaf).
 */
@Composable
private fun PlantPhoto(
    plant: PlantDto,
    side: Dp?,
    iconSize: Dp,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val sized = if (side != null) modifier.size(side) else modifier.fillMaxSize()
    GtPlantPhoto(
        photoUrl = plant.photoUrl,
        leafSize = iconSize,
        modifier = sized
            .background(scheme.surfaceVariant, RoundedCornerShape(Radii.md))
            .clip(RoundedCornerShape(Radii.md)),
    )
}
