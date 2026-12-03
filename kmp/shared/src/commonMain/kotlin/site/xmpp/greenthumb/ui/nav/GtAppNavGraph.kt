package site.xmpp.greenthumb.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelStoreOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.savedstate.read
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource
import site.xmpp.greenthumb.core.platform.AppForeground
import site.xmpp.greenthumb.core.platform.AppLocalizedContent
import site.xmpp.greenthumb.core.platform.Connectivity
import site.xmpp.greenthumb.core.platform.HomeWidgets
import site.xmpp.greenthumb.core.platform.PushTokens
import site.xmpp.greenthumb.core.platform.SystemBackHandler
import site.xmpp.greenthumb.core.platform.platformSupportsDataTransfer
import site.xmpp.greenthumb.data.export.DataTransfer
import site.xmpp.greenthumb.data.export.exportFileName
import site.xmpp.greenthumb.ui.screens.data.DataExportRoute
import site.xmpp.greenthumb.ui.screens.data.DataImportRoute
import site.xmpp.greenthumb.ui.screens.data.rememberImportPicker
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.core.storage.AppPreferencesStore
import site.xmpp.greenthumb.core.storage.SessionManager
import site.xmpp.greenthumb.core.storage.SessionState
import site.xmpp.greenthumb.core.network.PlantDto
import site.xmpp.greenthumb.data.PlantRepositoryOpener
import site.xmpp.greenthumb.season.rememberSeasonContext
import site.xmpp.greenthumb.ui.components.GtAlertDialog
import site.xmpp.greenthumb.ui.components.GtAlertButton
import site.xmpp.greenthumb.ui.res.Res
import site.xmpp.greenthumb.ui.res.common_error
import site.xmpp.greenthumb.ui.res.plantDetails_deleteQueuedMessage
import site.xmpp.greenthumb.ui.res.plantDetails_deleteQueuedTitle
import site.xmpp.greenthumb.ui.screens.addplant.AddPlantDraftStore
import site.xmpp.greenthumb.ui.screens.addplant.AddPlantRoute
import site.xmpp.greenthumb.ui.screens.dashboard.DashboardScreen
import site.xmpp.greenthumb.ui.screens.dashboard.rememberFirstStepsState
import site.xmpp.greenthumb.ui.screens.diagnosis.DiagnosisJournalSaver
import site.xmpp.greenthumb.ui.screens.diagnosis.DiagnosisLogic
import site.xmpp.greenthumb.ui.screens.diagnosis.PlantDiagnoser
import site.xmpp.greenthumb.ui.screens.login.LoginMode
import site.xmpp.greenthumb.ui.screens.login.LoginScreen
import site.xmpp.greenthumb.ui.screens.login.SavedKeyOutcome
import site.xmpp.greenthumb.ui.screens.plantdetail.PlantDeleteErrorState
import site.xmpp.greenthumb.ui.screens.plantdetail.PlantDeleteNotice
import site.xmpp.greenthumb.ui.screens.plantdetail.PlantDetailScreen
import site.xmpp.greenthumb.ui.screens.profile.DeleteAccountScreen
import site.xmpp.greenthumb.ui.screens.profile.ProfileScreen
import site.xmpp.greenthumb.ui.screens.profile.RecoveryKeyQrScreen
import site.xmpp.greenthumb.ui.screens.progress.ProgressScreen
import site.xmpp.greenthumb.ui.screens.addplant.AddPlantDraft
import site.xmpp.greenthumb.ui.screens.smartcam.SmartCameraMode
import site.xmpp.greenthumb.ui.screens.smartcam.SmartCameraModeMemory
import site.xmpp.greenthumb.ui.screens.smartcam.SmartCameraPlant
import site.xmpp.greenthumb.ui.screens.smartcam.SmartCameraScreen
import site.xmpp.greenthumb.ui.screens.smartcam.StandaloneDiagnoser
import site.xmpp.greenthumb.ui.screens.species.SpeciesIdentifier
import site.xmpp.greenthumb.ui.screens.welcome.WelcomeScreen
import site.xmpp.greenthumb.ui.theme.LocalReduceMotion
import site.xmpp.greenthumb.ui.theme.Spacing
import site.xmpp.greenthumb.ui.theme.screenTransitions

/**
 * Маршруты графа — 1:1 с expo-router `app/` (RN): имена фичи kmp-navigation
 * (Stage 6 п.1). Аргумент — `plant/{id}` (RN `plant/[id]`).
 *
 * `auth/enable-notifications` (RN-маршрут `app/(auth)/enable-notifications.tsx`)
 * в графе НЕТ: KMP восстанавливает NavHost при каждом изменении состояния входа
 * (вход = SignedIn → граф вкладок), поэтому после входа на дашборде старый
 * стек не доживает до чтения маршрута. RN-эквивалент шлюза — окно после входа
 * [PostSignInHost] в App(): RN тоже вёл на enable-notifications не маршрутом
 * вкладок, а `router.replace('/(auth)/enable-notifications')` из show-key
 * (`login.tsx:88`) при подавленном автопереходе на вкладки (`login.tsx:41-45`).
 * Экран достижим ТОЛЬКО из этого окна — VAL-INTRO-003 (из choose/login напрямую
 * не открыть; глубокая ссылка на неизвестный маршрут — стартовый экран графа).
 */
public object NavRoutes {
    public const val WELCOME: String = "intro/welcome"
    public const val LOGIN: String = "auth/login"
    public const val TABS_DASHBOARD: String = "tabs/dashboard"
    public const val TABS_PROFILE: String = "tabs/profile"
    public const val ADD_PLANT: String = "add-plant"
    public const val PLANT: String = "plant/{id}"
    /** «Что с растением?» on plant detail: the smart camera in «Болезнь» with the plant chip (M11 item 6). */
    public const val PLANT_CAMERA: String = "plant/{id}/camera"
    /** «Проверить на болезни» from the photo sheet: the same camera, starting on the after-shot screen with the cover. */
    public const val PLANT_CAMERA_COVER: String = "plant/{id}/camera/cover"
    /** Экран подтверждения удаления аккаунта (Stage 12 п.4; в RN нет). */
    public const val DELETE_ACCOUNT: String = "profile/delete-account"
    /** Recovery key as a QR code (architecture §5.3). */
    public const val KEY_QR: String = "profile/recovery-key-qr"
    /** Streaks and achievements (architecture §5.8). */
    public const val PROGRESS: String = "profile/progress"
    /** Экспорт данных аккаунта в zip (architecture §5). */
    public const val DATA_EXPORT: String = "profile/data-export"
    /** Импорт файла экспорта (architecture §5); документ из диалога выбора передаёт [DataTransfer]. */
    public const val DATA_IMPORT: String = "profile/data-import"

    /** Smart camera (D§ item 9a); `mode` is `plant` (default) or `disease`. */
    public const val SMART_CAMERA: String = "smartcam?mode={mode}"
    public const val SMART_CAMERA_MODE_ARG: String = "mode"

    /** Add Plant prefilled by the smart camera; the token names the draft in [AddPlantDraftStore]. */
    public const val ADD_PLANT_DRAFT: String = "add-plant/draft/{draft}"
    public const val ADD_PLANT_DRAFT_ARG: String = "draft"

    /** Имя аргумента маршрута растения. */
    public const val PLANT_ARG: String = "id"
}

/**
 * Граф навигации (Stage 6 п.1, VAL-SHELL-001): маршруты [NavRoutes] + нижние
 * вкладки [GtBottomTabs] на tab-экранах (в RN add-plant/plant/[id] живут вне
 * группы (tabs) — панель на них не показывается).
 *
 * Экраны — плейсхолдеры до Stage 7 (фичи screen-*): интерим-поверхность
 * дашборда несёт данные и триггеры навигации; welcome/add-plant/plant/{id} —
 * маршрутные заглушки. Экран enable-notifications — Stage 7 п.2 (фича
 * screen-enable-notifications): живёт в окне после входа ([PostSignInHost],
 * RN-шлюз show-key login.tsx:41-45/88), НЕ в этом графе — VAL-INTRO-003.
 * Логин — полноценный порт Stage 7 п.3 (фича screen-login, [LoginScreen]):
 * режимы choose/create/login; create открывает шлюз показа ключа
 * (onAccountCreated → окно после входа, где
 * [site.xmpp.greenthumb.ui.screens.login.ShowKeySurface]). Старт —
 * [resolveStartRoute]; смена состояния сессии
 * (вход/выход) пересоздаёт граф с новым стартовым маршрутом — как RN-редирект
 * с index-экрана.
 *
 * Локализованное поддерево — [AppLocalizedContent] вокруг контента маршрутов и
 * панели вкладок (исправление VAL-I18N-006, архитектура §9): key(locale)
 * пересоздаёт только экраны, подписи перечитываются немедленно (VAL-I18N-004),
 * а rememberNavController + back stack живут СНАРУЖИ ключа — смена языка на
 * выбранной вкладке сохраняет маршрут (RN-паритет: редиректа на дашборд нет).
 * Плейсхолдерные заголовки читают [AppEnvironment]'овскую локаль на каждом
 * проходе — им ключ не нужен, но экраны Stage 7 с локальным remember-состоянием
 * обязаны быть под одним ключом с вкладками.
 */
@Composable
public fun GtAppNavGraph(
    startDestination: String,
    sessionUserId: String?,
    onlineSession: Boolean,
    session: SessionManager,
    connectivity: Connectivity,
    plants: PlantRepositoryOpener,
    settings: AppPreferencesStore,
    /**
     * Шов логина (M7 screen-login): создание аккаунта из режима create
     * сообщает свежий recovery key наверх — App() открывает окно после входа
     * (RN-шлюз show-key → enable-notifications, login.tsx:41-45/88). Ветка
     * графа Welcome/Login передаёт его, вкладки — нет (создание аккаунта там
     * не бывает).
     */
    onAccountCreated: (recoveryKey: String) -> Unit = {},
    /**
     * Стартовый режим логина (screen-login, VAL-HANDOFF-IMP-002): из экрана
     * «ключ не найден» кнопки ведут СРАЗУ в режимы login/create (RN setMode
     * login.tsx:82-85/89-90 — мимо choose). Ветка welcome — default.
     */
    initialLoginMode: LoginMode = LoginMode.Choose,
    /** Saved-key outcome from Key not found (e.g. stale key), shown in login mode. */
    initialLoginNotice: SavedKeyOutcome? = null,
    /**
     * Push-подсистема (Stage 7 п.4, экран профиля; каркас — тумблер/тест
     * активной реализации ждут M9). Ветка welcome/login — dev-заглушка.
     */
    push: PushTokens = PushTokens(),
    /**
     * Язык подписки пушей: wire-код действующего языка UI (App() передаёт effectiveAppLanguage).
     * Лямбда: значение на момент действия. Дефолт — en, как у неподдерживаемого системного языка.
     */
    pushLanguage: () -> String = { AppLanguage.En.wire },
    /**
     * Deep-link пуша (Stage 9 п.7, фича kmp-push-offline-routing):
     * `data.plant_id` из launch-intent. App() передаёт id ТОЛЬКО в
     * SignedIn-ветке (без сессии extra не открывает данные и не обходит
     * вход); до того значение живёт в держателе точки входа — переход
     * отложен до входа.
     */
    pendingPlantId: String? = null,
    /** id потреблён графом (переход выполнен или отклонён) — держатель чистит. */
    onPendingPlantIdConsumed: () -> Unit = {},
    /**
     * Ошибка удаления растения (screen-plant-detail, RN-паритет onError
     * deleteMutation: экран уже ушел на дашборд из onMutate, Alert — поверх
     * нового экрана). Владелец-помощник здесь, remember — наружу
     * [PlantDeleteErrorState]; вкладка дашборда не обязана знать.
     */
    deleteErrorState: PlantDeleteErrorState = remember { PlantDeleteErrorState() },
    /** Identification by photo in Add Plant (architecture §5.4). */
    speciesIdentifier: SpeciesIdentifier? = null,
    /** Plant diagnosis by photo (architecture §5.7); null hides the plant-detail entry. */
    plantDiagnoser: PlantDiagnoser? = null,
    /** Экспорт данных аккаунта; null (или платформа без диалогов файлов) скрывает Profile «Данные». */
    dataTransfer: DataTransfer? = null,
    /** Our home-screen widget (Android); null drops the widget step of «First steps». */
    homeWidgets: HomeWidgets? = null,
) {
    val navController = rememberNavController()
    val transfer = dataTransfer?.takeIf { platformSupportsDataTransfer }
    // Null for the few milliseconds auto mode waits for the latitude table (preloaded in App());
    // season-dependent screens stay blank instead of showing unadjusted statuses that then flip.
    val season = rememberSeasonContext(session)
    val transitions = screenTransitions(LocalReduceMotion.current)
    val addPlantDrafts = remember { AddPlantDraftStore() }
    val graphScope = rememberCoroutineScope()
    // The plant open in the detail pane of the two-pane dashboard. Kept above the navigation host: it lives
    // through tab switches, full-screen routes (cameras, Add Plant), rotation and process death.
    var paneSelection by rememberSaveable(sessionUserId, stateSaver = PaneSelectionSaver) {
        mutableStateOf<PaneSelection?>(null)
    }
    val selectedPlantId = paneSelection.plantFor(sessionUserId)
    fun selectPlant(plantId: String?) {
        paneSelection = if (plantId != null && sessionUserId != null) PaneSelection(sessionUserId, plantId) else null
    }
    GtPageRoot {
        NavHost(
            navController = navController,
            startDestination = startDestination,
            enterTransition = { transitions.enter },
            exitTransition = { transitions.exit },
            popEnterTransition = { transitions.enter },
            popExitTransition = { transitions.exit },
        ) {
            composable(NavRoutes.WELCOME) {
                AppLocalizedContent {
                    WelcomeScreen(
                        settings = settings,
                        onFinish = {
                            navController.navigate(NavRoutes.LOGIN) {
                                // Единственное законное завершение карусели — вход:
                                // интро не возвращается по Back после завершения
                                // (RN router.replace — не push).
                                popUpTo(NavRoutes.WELCOME) { inclusive = true }
                            }
                        },
                    )
                }
            }
            composable(NavRoutes.LOGIN) { entry ->
                AppLocalizedContent {
                    LoginScreen(
                        session = session,
                        onAccountCreated = onAccountCreated,
                        initialMode = initialLoginMode,
                        initialNotice = initialLoginNotice,
                        keyOwner = entry,
                    )
                }
            }
            composable(NavRoutes.TABS_DASHBOARD) {
                AppLocalizedContent {
                    TabShell(selected = GtTab.Plants, onSelect = { navController.navigateTab(it.route) }) {
                        if (sessionUserId != null && season != null) {
                            val widthClass = LocalGtWidthClass.current
                            val twoPane = widthClass.twoPane
                            val repo = remember(sessionUserId) { plants.open(sessionUserId) }
                            val shownPlantId = selectedPlantId.takeIf { twoPane }
                            val listSelection = livePaneSelection(repo, shownPlantId) { selectPlant(null) }
                            // Declared before the detail: a handler inside the detail (an open editor) gets Back first.
                            SystemBackHandler(enabled = shownPlantId != null) { selectPlant(null) }
                            var listCareSaves by remember { mutableIntStateOf(0) }
                            DashboardPanes(
                                widthClass = widthClass,
                                selectedPlantId = shownPlantId,
                                list = {
                                    DashboardScreen(
                                        userId = sessionUserId,
                                        session = session,
                                        onlineSession = onlineSession,
                                        connectivity = connectivity,
                                        opener = plants,
                                        settings = settings,
                                        onOpenPlant = { plantId ->
                                            if (twoPane) selectPlant(plantId) else navController.navigate("plant/$plantId")
                                        },
                                        onAddPlant = { navController.navigate(NavRoutes.ADD_PLANT) },
                                        season = season,
                                        onOpenSmartCamera = { navController.navigate("smartcam") },
                                        selectedPlantId = listSelection,
                                        onCareSaved = { listCareSaves++ },
                                        push = push,
                                        pushLanguage = pushLanguage,
                                        homeWidgets = homeWidgets,
                                    )
                                },
                                detail = { plantId ->
                                    PlantDetailScreen(
                                        userId = sessionUserId,
                                        plantId = plantId,
                                        opener = plants,
                                        onBack = { selectPlant(null) },
                                        onDeleted = { selectPlant(null) },
                                        deleteErrorState = deleteErrorState,
                                        isOnline = connectivity.isOnline,
                                        season = season,
                                        onOpenDiagnosis = plantDiagnoser?.let { { navController.navigate("plant/$plantId/camera") } },
                                        onCheckPhoto = plantDiagnoser?.let { { navController.navigate("plant/$plantId/camera/cover") } },
                                        settings = settings,
                                        careSavedElsewhere = listCareSaves,
                                    )
                                },
                            )
                        }
                    }
                }
            }
            composable(NavRoutes.TABS_PROFILE) { entry ->
                // Системный диалог выбора файла; закрытый без выбора — тишина и никаких запросов.
                val pickImport = transfer?.importFiles?.let { importFiles ->
                    rememberImportPicker(owner = entry, files = importFiles) { document ->
                        transfer.offerImport(document)
                        navController.navigate(NavRoutes.DATA_IMPORT)
                    }
                }
                AppLocalizedContent {
                    TabShell(selected = GtTab.Profile, onSelect = { navController.navigateTab(it.route) }) {
                        // Same guard as the dashboard: without a user there is no Profile to show.
                        if (sessionUserId != null) {
                            ProfileTab(
                                userId = sessionUserId,
                                plants = plants,
                                settings = settings,
                                session = session,
                                push = push,
                                pushLanguage = { pushLanguage() },
                                onlineSession = onlineSession,
                                connectivity = connectivity,
                                homeWidgets = homeWidgets,
                                onAddPlant = { navController.navigate(NavRoutes.ADD_PLANT) },
                                onDeleteAccount = { navController.navigate(NavRoutes.DELETE_ACCOUNT) },
                                onShowKeyQr = { navController.navigate(NavRoutes.KEY_QR) },
                                onOpenProgress = { navController.navigate(NavRoutes.PROGRESS) },
                                onExportData = transfer?.let {
                                    {
                                        if (navController.currentDestination?.route != NavRoutes.DATA_EXPORT) {
                                            transfer.offerExport()
                                            navController.navigate(NavRoutes.DATA_EXPORT) { launchSingleTop = true }
                                        }
                                    }
                                },
                                onImportData = pickImport,
                                onShowFirstSteps = { navController.navigateTab(GtTab.Plants.route) },
                            )
                        }
                    }
                }
            }
            composable(NavRoutes.DATA_IMPORT) { entry ->
                DataImportRoute(
                    transfer = transfer,
                    onClose = { navController.popBackStack() },
                    onDataChanged = {
                        // Дашборд читает Room: перечитываем растения, чтобы импортированное появилось без pull-to-refresh.
                        val userId = sessionUserId
                        if (userId != null) {
                            graphScope.launch {
                                try {
                                    plants.open(userId).refresh()
                                } catch (cancellation: CancellationException) {
                                    throw cancellation
                                } catch (error: Throwable) {
                                    // Тихо: дашборд сам повторит синхронизацию при возврате.
                                }
                            }
                        }
                    },
                    owner = entry,
                    stillOnTop = { navController.currentBackStackEntry?.id == entry.id },
                )
            }
            composable(NavRoutes.DATA_EXPORT) { entry ->
                DataExportRoute(
                    transfer = transfer,
                    onClose = { navController.popBackStack() },
                    fileName = { exportFileName(Clock.System.todayIn(TimeZone.currentSystemDefault())) },
                    owner = entry,
                    stillOnTop = { navController.currentBackStackEntry?.id == entry.id },
                )
            }
            // Экран подтверждения удаления аккаунта (Stage 12 п.4, VAL-REL-003):
            // подтверждение → session.deleteAccount() → SignedOut пересобирает
            // граф на экран входа (App()); экрану самостоятельная навигация
            // после успеха не нужна. Back — popBackStack на профиль.
            composable(NavRoutes.DELETE_ACCOUNT) {
                AppLocalizedContent {
                    DeleteAccountScreen(
                        session = session,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            composable(NavRoutes.KEY_QR) {
                AppLocalizedContent {
                    RecoveryKeyQrScreen(
                        session = session,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            composable(NavRoutes.PROGRESS) {
                AppLocalizedContent {
                    if (sessionUserId != null) {
                        ProgressScreen(
                            userId = sessionUserId,
                            opener = plants,
                            isOnline = connectivity.isOnline,
                            onBack = { navController.popBackStack() },
                        )
                    }
                }
            }
            composable(NavRoutes.ADD_PLANT) { entry ->
                AppLocalizedContent {
                    if (sessionUserId != null) {
                        AddPlantRoute(
                            owner = entry,
                            userId = sessionUserId,
                            opener = plants,
                            onBack = { navController.popBackStack() },
                            identifier = speciesIdentifier,
                        )
                    }
                }
            }
            composable(
                NavRoutes.SMART_CAMERA,
                arguments = listOf(
                    navArgument(NavRoutes.SMART_CAMERA_MODE_ARG) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
            ) { entry ->
                // Without an explicit mode the camera opens in the last mode the user chose.
                val mode = remember(entry) {
                    val explicit = entry.arguments?.read { getStringOrNull(NavRoutes.SMART_CAMERA_MODE_ARG) }
                    SmartCameraModeMemory.App.resolve(explicit?.let(SmartCameraMode::fromWire))
                }
                AppLocalizedContent {
                    SmartCameraRoute(
                        userId = sessionUserId,
                        plants = plants,
                        initialMode = mode,
                        identifier = speciesIdentifier,
                        diagnoser = plantDiagnoser as? StandaloneDiagnoser,
                        onClose = { navController.popBackStack() },
                        onAddToMine = { draft ->
                            val token = addPlantDrafts.put(draft)
                            navController.navigate("add-plant/draft/$token") {
                                popUpTo(NavRoutes.SMART_CAMERA) { inclusive = true }
                            }
                        },
                        owner = entry,
                        stillOnTop = { navController.currentBackStackEntry?.id == entry.id },
                    )
                }
            }
            composable(NavRoutes.ADD_PLANT_DRAFT) { entry ->
                val token = entry.arguments?.read { getStringOrNull(NavRoutes.ADD_PLANT_DRAFT_ARG) }.orEmpty()
                AppLocalizedContent {
                    if (sessionUserId != null) {
                        AddPlantRoute(
                            owner = entry,
                            userId = sessionUserId,
                            opener = plants,
                            onBack = { navController.popBackStack() },
                            identifier = speciesIdentifier,
                            takeDraft = { addPlantDrafts.take(token) },
                        )
                    }
                }
            }
            composable(NavRoutes.PLANT) { entry ->
                // SavedState в navigation 2.9.2 мультиплатформенный: строковые
                // аргументы читаются SavedStateReader'ом (на Android SavedState —
                // Bundle, читатель тот же API).
                val plantId = entry.arguments?.read { getStringOrNull(NavRoutes.PLANT_ARG) }.orEmpty()
                AppLocalizedContent {
                    if (season != null) {
                        PlantDetailScreen(
                            userId = sessionUserId ?: "",
                            plantId = plantId,
                            opener = plants,
                            onBack = { navController.popBackStack() },
                            // RN onMutate: router.replace('/') сразу после подтверждения
                            // — экран исчезает до ответа сети (репозиторий уже убрал
                            // строку из Room). popBackStack — дашборд с сохранённым
                            // состоянием вкладки.
                            onDeleted = { navController.popBackStack() },
                            deleteErrorState = deleteErrorState,
                            isOnline = connectivity.isOnline,
                            season = season,
                            onOpenDiagnosis = plantDiagnoser?.let { { navController.navigate("plant/$plantId/camera") } },
                            onCheckPhoto = plantDiagnoser?.let { { navController.navigate("plant/$plantId/camera/cover") } },
                            settings = settings,
                        )
                    }
                }
            }
            for ((route, useCover) in listOf(NavRoutes.PLANT_CAMERA to false, NavRoutes.PLANT_CAMERA_COVER to true)) {
                composable(route) { entry ->
                    val plantId = entry.arguments?.read { getStringOrNull(NavRoutes.PLANT_ARG) }.orEmpty()
                    AppLocalizedContent {
                        if (plantDiagnoser != null && sessionUserId != null) {
                            PlantCameraRoute(
                                userId = sessionUserId,
                                plantId = plantId,
                                plants = plants,
                                identifier = speciesIdentifier,
                                plantDiagnoser = plantDiagnoser,
                                useCover = useCover,
                                onClose = { navController.popBackStack() },
                                onAddToMine = { draft ->
                                    val token = addPlantDrafts.put(draft)
                                    navController.navigate("add-plant/draft/$token") {
                                        popUpTo(route) { inclusive = true }
                                    }
                                },
                                owner = entry,
                                stillOnTop = { navController.currentBackStackEntry?.id == entry.id },
                            )
                        }
                    }
                }
            }
        }
        PaneNormalisationEffect(navController, selectedPlantId, ::selectPlant)
        // Deep-link пуша (Stage 9 п.7): тап по FCM-пуши с `data.plant_id`
        // (number|string — RN-контракт app/_layout.tsx:50-54; FCM кладёт data
        // в launch-intent; тап по строке виджета — так же) открывает растение:
        // на телефоне экраном plant/{id}, в двух панелях — в панели деталей.
        // Переход только при аккаунте (SignedIn или Offline): без сессии (ветки
        // welcome/login) extra не читается и вход не обходится — id ждёт в
        // держателе точки входа до входа.
        // Пустой id — no-op (локальное тестовое уведомление extras не несёт).
        val twoPane by rememberUpdatedState(LocalGtWidthClass.current.twoPane)
        LaunchedEffect(pendingPlantId, sessionUserId) {
            val plantId = pendingPlantId
            if (plantId.isNullOrEmpty() || sessionUserId == null) return@LaunchedEffect
            val top = navController.currentBackStackEntry
            when (deepLinkTarget(twoPane, top?.destination?.route, top?.plantIdArgument(), plantId)) {
                DeepLinkTarget.AlreadyOpen -> Unit
                DeepLinkTarget.Pane -> selectPlant(plantId)
                DeepLinkTarget.PaneAfterTabSwitch -> {
                    selectPlant(plantId)
                    navController.navigateTab(NavRoutes.TABS_DASHBOARD)
                }
                DeepLinkTarget.FullScreen -> navController.navigatePlant(plantId)
            }
            // Холодный старт: кадр ушёл на карточку раньше первого sync дашборда —
            // Room пуст, и данные карточке доставляет refresh (наблюдение экрана
            // реактивно: Loading/NotFound → карточка, когда ответ ляжет в Room).
            // Тёплый тап по уже кэшированному растению — без лишнего GET (тяжёлые
            // photo_url в ответе; паритет RN — из кэша). Провал refresh — честный
            // NotFound экрана (RN error-ветка), ошибку сюда не поднимаем.
            // The refresh runs in the graph scope: consuming the id below restarts this effect.
            graphScope.launch {
                val repo = plants.open(sessionUserId)
                val cached = try {
                    repo.observePlants().first()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Throwable) {
                    null
                }
                if (cached == null || cached.none { it.id == plantId }) {
                    try {
                        repo.refresh()
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (error: Throwable) {
                        // Тихо: карточка уже показывает NotFound; при возврате на
                        // дашборд его собственный sync повторит попытку.
                    }
                }
            }
            // Consumed as soon as the plant is on screen: an Activity recreated during the refresh would
            // otherwise restore the id and open the plant a second time.
            onPendingPlantIdConsumed()
        }
    }
    // Алерт отказа удаления — НАД графом (RN onError deleteMutation: мутация
    // уже увела экран на дашборд, Alert показывается поверх нового экрана).
    // Две ветки VAL-DETAIL-004 (решение пользователя 2026-09-27): определённый
    // 4xx/5xx → «Ошибка» + текст сервера; Network/Timeout → честный статус
    // «удаление выполнится после подключения» (очередь M4 досошлёт удаление).
    // Закрытие чистит состояние.
    val deleteNotice = deleteErrorState.notice
    if (deleteNotice != null) {
        when (deleteNotice) {
            is PlantDeleteNotice.Failed -> GtAlertDialog(
                title = stringResource(Res.string.common_error),
                message = deleteNotice.message,
                buttons = listOf(GtAlertButton(text = "OK")),
                onDismissRequest = { deleteErrorState.notice = null },
            )
            PlantDeleteNotice.Queued -> GtAlertDialog(
                title = stringResource(Res.string.plantDetails_deleteQueuedTitle),
                message = stringResource(Res.string.plantDetails_deleteQueuedMessage),
                buttons = listOf(GtAlertButton(text = "OK")),
                onDismissRequest = { deleteErrorState.notice = null },
            )
        }
    }
}

/** The `{id}` argument of a plant route entry. */
private fun NavBackStackEntry.plantIdArgument(): String? =
    arguments?.read { getStringOrNull(NavRoutes.PLANT_ARG) }

/** Opens plant/{id}. An id outside the route format (`/`, `?` in push data) opens nothing instead of crashing. */
private fun NavHostController.navigatePlant(plantId: String) {
    try {
        navigate("plant/$plantId")
    } catch (malformed: IllegalArgumentException) {
    }
}

/** Applies [normalisePanes] whenever the window class, the top route or the selection changes. */
@Composable
private fun PaneNormalisationEffect(
    navController: NavHostController,
    selectedPlantId: String?,
    selectPlant: (String?) -> Unit,
) {
    val twoPane = LocalGtWidthClass.current.twoPane
    val top by navController.currentBackStackEntryAsState()
    LaunchedEffect(twoPane, top, selectedPlantId) {
        val entry = navController.currentBackStackEntry ?: return@LaunchedEffect
        val step = normalisePanes(
            twoPane = twoPane,
            topRoute = entry.destination.route,
            topPlantId = entry.plantIdArgument(),
            previousRoute = navController.previousBackStackEntry?.destination?.route,
            selection = selectedPlantId,
        )
        when (step) {
            PaneNormalisation.None -> Unit
            is PaneNormalisation.Select -> {
                selectPlant(step.plantId)
                navController.popBackStack()
            }
            is PaneNormalisation.Open -> {
                selectPlant(null)
                navController.navigatePlant(step.plantId)
            }
        }
    }
}

/**
 * Переключение вкладок (канонический паттерн navigation-compose): сохранение
 * состояния соседней вкладки и возврат к нему — как собственные стеки вкладок
 * expo-router Tabs.
 */
private fun NavHostController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * Profile with the facts behind its row «Show first steps» (0.9.1). The row goes away once every step is known
 * to be done, so it reads the same state the dashboard card does ([rememberFirstStepsState]) with
 * `persist = false`: Profile never stores the card's flags, the dashboard card is their only writer. The hook
 * still asks the server about reminders and the first watering while the card is active.
 */
@Composable
private fun ProfileTab(
    userId: String,
    plants: PlantRepositoryOpener,
    settings: AppPreferencesStore,
    session: SessionManager,
    push: PushTokens,
    pushLanguage: () -> String,
    onlineSession: Boolean,
    connectivity: Connectivity,
    homeWidgets: HomeWidgets?,
    onAddPlant: () -> Unit,
    onDeleteAccount: () -> Unit,
    onShowKeyQr: () -> Unit,
    onOpenProgress: () -> Unit,
    onExportData: (() -> Unit)?,
    onImportData: (() -> Unit)?,
    onShowFirstSteps: () -> Unit,
) {
    val repo = remember(userId) { plants.open(userId) }
    val hasPlants by remember(repo) {
        repo.observePlants()
            .map { it.isNotEmpty() }
            .catch { emit(false) }
    }.collectAsState(initial = null)
    val onlineNow by connectivity.isOnline.collectAsState(initial = false)
    // Like the dashboard: a return to the app re-reads the facts (a widget removed meanwhile, reminders).
    val foreground = remember(repo) { AppForeground() }
    DisposableEffect(foreground) { onDispose { foreground.close() } }
    val resumed by foreground.isResumed.collectAsState()
    // `careWrites` matters where care is written (the plant screen); Profile writes none, so 0 stands.
    val firstSteps = rememberFirstStepsState(
        careWrites = 0,
        userId = userId,
        settings = settings,
        repo = repo,
        hasPlants = hasPlants,
        online = onlineNow && onlineSession,
        resumed = resumed,
        push = push,
        homeWidgets = homeWidgets,
        persist = false,
    )
    ProfileScreen(
        session = session,
        settings = settings,
        push = push,
        pushLanguage = pushLanguage,
        onAddPlant = onAddPlant,
        onDeleteAccount = onDeleteAccount,
        onShowKeyQr = onShowKeyQr,
        onOpenProgress = onOpenProgress,
        onExportData = onExportData,
        onImportData = onImportData,
        onShowFirstSteps = onShowFirstSteps,
        firstSteps = firstSteps.facts,
    )
}

/** Каркас tab-экрана: контент + панель вкладок снизу. */
@Composable
private fun TabShell(
    selected: GtTab,
    onSelect: (GtTab) -> Unit,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background),
    ) {
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            content()
        }
        GtBottomTabs(selected = selected, onSelect = onSelect)
    }
}

/** Заглушка экрана до Stage 7: маршрут + примечание, по центру. */
@Composable
private fun PlaceholderScreen(
    title: String,
    note: String,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .padding(Spacing.lg),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            PlaceholderHeader(title = title, note = note)
        }
    }
}

/** Шапка-заглушка для интерим-экранов с контентом (без full-size). */
@Composable
private fun PlaceholderHeader(
    title: String,
    note: String,
) {
    val scheme = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = scheme.onSurface,
        )
        Spacer(modifier = Modifier.height(Spacing.sm))
        Text(
            text = note,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
    }
}

/**
 * Промежуточный профиль (Stage 6) заменён полноценным экраном
 * [ProfileScreen] (Stage 7 п.4, фича screen-profile): пикеры языка/темы,
 * recovery key, время уведомления, пуши-секция, выход.
 */

/**
 * Smart camera with this account's plants for «Это моё растение?»: the list comes from the local
 * cache, and the save goes through the plant timeline.
 */
@Composable
private fun SmartCameraRoute(
    userId: String?,
    plants: PlantRepositoryOpener,
    initialMode: SmartCameraMode,
    identifier: SpeciesIdentifier?,
    diagnoser: StandaloneDiagnoser?,
    onClose: () -> Unit,
    onAddToMine: (AddPlantDraft) -> Unit,
    owner: ViewModelStoreOwner,
    stillOnTop: () -> Boolean,
) {
    val repo = remember(userId) { userId?.let { plants.open(it) } }
    val myPlants by remember(repo) {
        val source = repo?.observePlants() ?: flowOf(emptyList())
        source
            .map { list -> list.map { SmartCameraPlant(it.id, it.name, it.photoUrl) }.sortedBy { it.name.lowercase() } }
            .catch { emit(emptyList()) }
    }.collectAsState(initial = emptyList())
    val journal = remember(repo) {
        repo?.let { r -> DiagnosisJournalSaver { id, uri, caption -> r.timeline.addPhoto(id, uri, caption) } }
    }
    SmartCameraScreen(
        initialMode = initialMode,
        identifier = identifier,
        diagnoser = diagnoser,
        onClose = onClose,
        onAddToMine = onAddToMine,
        myPlants = myPlants,
        journal = journal,
        onModeChange = SmartCameraModeMemory.App::remember,
        owner = owner,
        stillOnTop = stillOnTop,
    )
}

/** The plant as found in this account's cache; null plant = not one of its plants. */
private data class CameraPlantLookup(val plant: PlantDto?)

/**
 * «Что с растением?» / «Проверить на болезни» of one plant: the smart camera in «Болезнь» with the plant chip.
 * The plant is looked up in this account's cache only, so a foreign or deleted id opens a plant-less check without
 * a chip. [useCover] starts on the after-shot screen with the plant cover.
 */
@Composable
private fun PlantCameraRoute(
    userId: String,
    plantId: String,
    plants: PlantRepositoryOpener,
    identifier: SpeciesIdentifier?,
    plantDiagnoser: PlantDiagnoser,
    useCover: Boolean,
    onClose: () -> Unit,
    onAddToMine: (AddPlantDraft) -> Unit,
    owner: ViewModelStoreOwner,
    stillOnTop: () -> Boolean,
) {
    val repo = remember(userId) { plants.open(userId) }
    // Looked up once: a later list change must not rebuild the open camera.
    var lookup by remember(repo, plantId) { mutableStateOf<CameraPlantLookup?>(null) }
    LaunchedEffect(repo, plantId) {
        lookup = CameraPlantLookup(
            try {
                repo.observePlants().first().firstOrNull { it.id == plantId }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                null
            },
        )
    }
    val myPlants by remember(repo) {
        repo.observePlants()
            .map { list -> list.map { SmartCameraPlant(it.id, it.name, it.photoUrl) }.sortedBy { it.name.lowercase() } }
            .catch { emit(emptyList()) }
    }.collectAsState(initial = emptyList())
    val plant = (lookup ?: return).plant
    val journal = remember(repo) { DiagnosisJournalSaver { id, uri, caption -> repo.timeline.addPhoto(id, uri, caption) } }
    val chip = remember(plant) { plant?.let { SmartCameraPlant(it.id, it.name, it.photoUrl) } }
    val cover = plant?.photoUrl?.takeIf { useCover && it.isNotBlank() }
    SmartCameraScreen(
        initialMode = SmartCameraMode.Disease,
        identifier = identifier,
        diagnoser = plantDiagnoser as? StandaloneDiagnoser,
        onClose = onClose,
        onAddToMine = onAddToMine,
        myPlants = myPlants,
        journal = journal,
        onModeChange = SmartCameraModeMemory.App::remember,
        plant = chip,
        plantDiagnoser = plantDiagnoser,
        initialPhoto = cover?.let { url -> { DiagnosisLogic.coverPhoto(url, plantDiagnoser::fetchPhoto) } },
        owner = owner,
        stillOnTop = stillOnTop,
    )
}
