package site.xmpp.greenthumb

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.map
import site.xmpp.greenthumb.core.network.ApiClient
import site.xmpp.greenthumb.core.network.buildImageLoader
import site.xmpp.greenthumb.core.network.installAppImageLoader
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.core.platform.AppForeground
import site.xmpp.greenthumb.core.platform.AppLocaleSyncRoot
import site.xmpp.greenthumb.core.platform.AppVersion
import site.xmpp.greenthumb.core.platform.Clipboard
import site.xmpp.greenthumb.core.platform.Connectivity
import site.xmpp.greenthumb.core.platform.EndKeptRuns
import site.xmpp.greenthumb.core.platform.HomeWidgets
import site.xmpp.greenthumb.core.platform.KillSwitchVerdict
import site.xmpp.greenthumb.core.platform.OpenUrl
import site.xmpp.greenthumb.core.platform.PushLanguageFollower
import site.xmpp.greenthumb.core.platform.PushTokens
import site.xmpp.greenthumb.core.platform.RemoteKillSwitch
import site.xmpp.greenthumb.core.platform.platformStoreUrl
import site.xmpp.greenthumb.core.platform.SyncAppNightMode
import site.xmpp.greenthumb.core.platform.SyncWindowColors
import site.xmpp.greenthumb.core.platform.appNightMode
import site.xmpp.greenthumb.core.platform.effectiveAppLanguage
import site.xmpp.greenthumb.core.platform.isSystemDarkTheme
import site.xmpp.greenthumb.core.platform.lastWindowDark
import site.xmpp.greenthumb.core.platform.LocalAppLocale
import site.xmpp.greenthumb.core.platform.observeAppLanguage
import site.xmpp.greenthumb.core.platform.systemAppLanguageOverride
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.core.storage.AppPreferencesStore
import site.xmpp.greenthumb.core.storage.CurrentRecoveryKey
import site.xmpp.greenthumb.core.storage.SessionManager
import site.xmpp.greenthumb.core.storage.SessionState
import site.xmpp.greenthumb.data.PlantRepositoryOpener
import site.xmpp.greenthumb.data.export.DataTransfer
import site.xmpp.greenthumb.season.TimezoneSync
import site.xmpp.greenthumb.season.TzLatitudesStore
import site.xmpp.greenthumb.ui.nav.GtAppNavGraph
import site.xmpp.greenthumb.ui.screens.species.SpeciesIdentifier
import site.xmpp.greenthumb.ui.screens.diagnosis.PlantDiagnoser
import site.xmpp.greenthumb.ui.nav.GtHandoffImportFailedScreen
import site.xmpp.greenthumb.ui.nav.GtKeyNotFoundScreen
import site.xmpp.greenthumb.ui.nav.GtPageRoot
import site.xmpp.greenthumb.ui.nav.GtSignInRetryScreen
import site.xmpp.greenthumb.ui.nav.GtSplash
import site.xmpp.greenthumb.ui.nav.GtUpdateRequiredScreen
import site.xmpp.greenthumb.ui.nav.NavRoutes
import site.xmpp.greenthumb.ui.nav.PostSignInHost
import site.xmpp.greenthumb.ui.nav.PostSignInSurface
import site.xmpp.greenthumb.ui.nav.StartRoute
import site.xmpp.greenthumb.ui.nav.resolveStartRoute
import site.xmpp.greenthumb.ui.nav.sessionUserIdOrNull
import site.xmpp.greenthumb.ui.screens.login.LoginMode
import site.xmpp.greenthumb.ui.screens.login.SavedKeyOutcome
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme
import site.xmpp.greenthumb.ui.theme.greenThumbExtendedColors
import site.xmpp.greenthumb.ui.components.GtAlertButton
import site.xmpp.greenthumb.ui.components.GtAlertDialog
import site.xmpp.greenthumb.ui.res.Res
import site.xmpp.greenthumb.ui.res.handoffModal_copy
import site.xmpp.greenthumb.ui.res.profile_recoveryKey
import site.xmpp.greenthumb.ui.res.session_keyChangeFailed
import site.xmpp.greenthumb.ui.res.session_keyChangeFinished
import site.xmpp.greenthumb.ui.res.session_keyNotStored
import org.jetbrains.compose.resources.stringResource
import site.xmpp.greenthumb.ui.theme.resolveDarkTheme

/**
 * Корень приложения (Stage 6 п.1–2): тема + стартовая маршрутизация + граф
 * навигации. Заменяет скелет Stage 3/4: статус-строки сессии и dev-форма
 * входа переехали в маршруты ([site.xmpp.greenthumb.ui.nav.GtAppNavGraph]),
 * временная строка «Offline…» НЕ перенесена (наблюдение M4 user-testing —
 * полоса офлайна и replay живут на вкладке дашборда и обновляются без
 * рестарта).
 *
 * Стартовая маршрутизация — [resolveStartRoute] (порт RN `app/index.tsx`):
 * гейт готовности → индикатор без редиректа; пользователь → дашборд;
 * иначе интро; иначе логин. Поверхности [SessionState.KeyNotFound] и
 * [SessionState.HandoffImportFailed] — вне графа (KMP-состояния Stage 3):
 * «ключ не найден» — screen-login ([site.xmpp.greenthumb.ui.screens.login.KeyNotFoundSurface]
 * с кнопками «ввести ключ»/«создать аккаунт», переход в Login-ветку СРАЗУ в
 * выбранный режим — RN setMode login.tsx:82-90),
 * провал handoff — экран ошибки.
 *
 * Окно ПОСЛЕ входа (Stage 7 п.2–3): RN подавлял автопереход на вкладки в
 * режиме show-key (`login.tsx:41-45`) и после подтверждения вёл на
 * enable-notifications (`login.tsx:88`). KMP-эквивалент: [postSignIn] —
 * remember-состояние корня, переживает пересоздание графа при смене состояния
 * сессии (вход/выход); поверхности — [PostSignInSurface] (show-key — полный
 * порт screen-login [site.xmpp.greenthumb.ui.screens.login.ShowKeySurface],
 * enable-notifications — Stage 7 п.2). Окно активно, только
 * пока сессия жива (SignedIn): выход/401 закрывает его. Вне окна
 * enable-notifications недостижима — VAL-INTRO-003 (маршрут `auth/
 * enable-notifications` включается только в этой ветке, из логина напрямую
 * не открыть).
 *
 * Тема (Stage 6 п.3, VAL-THEME-001/002): предпочтение light/dark/auto из
 * AppSettings (`greenthumb_theme`; null = не задано = auto, дефолт RN) +
 * системная схема через [isSystemDarkTheme] (androidMain —
 * LocalConfiguration/UI_MODE_NIGHT_MASK; jvmMain — LocalSystemTheme) —
 * [resolveDarkTheme]. Auto в реальном времени следует за системой: на Android
 * смена uimode обновляет LocalConfiguration без пересоздания Activity
 * (`android:configChanges="uiMode"` в манифесте androidApp), на desktop
 * LocalSystemTheme обновляется опросом.
 *
 * Язык (Stage 6 п.4–5): [AppEnvironment] вокруг всего контента — preference из
 * AppSettings (`greenthumb_language`; null = системная) + CompositionLocal.
 * Платформенная синхронизация языка — вне Compose (M6b VAL-I18N-007):
 * androidMain вписывает выбор в Configuration/LocaleList каждой доставки
 * конфигурации (MainActivity/AppLocale), поэтому uiMode-переключения при
 * невидимом Profile не возвращают подписи к системному языку (r2-anomaly).
 * key() на смену языка НЕ здесь, а в [AppLocalizedContent] вокруг локализованного
 * UI ([site.xmpp.greenthumb.ui.nav.GtAppNavGraph]): NavHost и back stack живут
 * вне ключа, смена языка не сбрасывает выбранную вкладку и не перезапускает
 * сессию (VAL-I18N-006). Старт сессии — вне [AppEnvironment] так же по другой
 * причине: она запускается один раз на жизнь процесса.
 */
@Composable
fun App(
    session: SessionManager,
    connectivity: Connectivity,
    plants: PlantRepositoryOpener,
    settings: AppPreferencesStore,
    push: PushTokens,
    /**
     * Deep-link пуша (Stage 9 п.7, фича kmp-push-offline-routing):
     * `data.plant_id` из launch-intent — извлекает точка входа
     * (MainActivity.onCreate/onNewIntent; desktop-харнесс не передаёт).
     * Маршрутизация к `plant/{id}` — ТОЛЬКО после [SessionState.SignedIn]
     * (без сессии extra не открывает данные и не обходит вход); до того
     * значение живёт в держателе точки входа (переход отложен).
     */
    launchPlantId: String? = null,
    /** id принят графом (переход выполнен или отклонён) — держатель очищает. */
    onLaunchPlantIdConsumed: () -> Unit = {},
    /**
     * Kill-switch (Stage 12 п.1, VAL-REL-001): гейт «обновите приложение».
     * Дефолт — самостоятельный гейт поверх заглушки платформы (тестовые
     * поверхности); прод-точки входа передают [SessionGraph.killSwitch] —
     * вердикт на процесс, переживает пересоздание Activity.
     */
    killSwitch: KillSwitchGate = KillSwitchGate(RemoteKillSwitch(), AppVersion.code),
    /**
     * Process-wide API client: https photos load through its Ktor client
     * (rule K1). Production entry points pass [SessionGraph.client]; UI tests
     * leave null and get a loader without a network fetcher.
     */
    apiClient: ApiClient? = null,
    /** Identification by photo in Add Plant; production passes [ApiSpeciesIdentifier]. */
    speciesIdentifier: SpeciesIdentifier? = null,
    /** Plant diagnosis by photo; production passes [ApiPlantDiagnoser]. */
    plantDiagnoser: PlantDiagnoser? = null,
    /** Экспорт данных аккаунта (передаёт Android; null скрывает Profile «Данные»). */
    dataTransfer: DataTransfer? = null,
    /** Our home-screen widget (passed by Android); null drops the widget step of «First steps». */
    homeWidgets: HomeWidgets? = null,
) {
    // Singleton Coil loader (core/network/Images.kt): https photos through the
    // ApiClient Ktor client + disk cache, data URIs keyed by SHA-256
    // (VAL-PHOTO-005). Must run in the root body before the first AsyncImage:
    // a nested AsyncImage would otherwise create the default loader first and
    // this factory would be ignored.
    remember(apiClient) { installAppImageLoader { context -> buildImageLoader(context, apiClient) } }
    // M6b (VAL-I18N-007): синхронизация выбранной локали с платформой в корне
    // тела — до детей. Android: чтение LocalConfiguration делает корень
    // реактивным к каждой доставке конфигурации (в т.ч. display-ступеням
    // мимо activity-колбэка) и переприменяет выбор ДО композиции подписей;
    // desktop — no-op. Детали — [AppLocaleSyncRoot].
    AppLocaleSyncRoot()
    val themePreference by settings.theme.collectAsState(initial = null)
    val themePreferenceRead by remember(settings) { settings.theme.map { true } }.collectAsState(initial = false)
    val lastWindowDark = lastWindowDark()
    val systemDark = isSystemDarkTheme()
    // Локаль (Stage 6 п.4): preference из AppSettings (greenthumb_language) после сверки с системным выбором
    // языка приложения (Android 13+: выбор в системных настройках побеждает на старте), null = системная.
    // До первого значения (чтение DataStore) кадры идут с системной локалью.
    val startupLanguageOverride = remember(settings) { systemAppLanguageOverride() }
    val languageSettle by remember(settings) { observeAppLanguage(settings) }
        .collectAsState(initial = null)
    val languagePreference = languageSettle?.language
    val sessionState by session.state.collectAsState()
    val signedInUserId = (sessionState as? SessionState.SignedIn)?.user?.id
    // Окно после входа (Stage 7 п.2–3): RN-подавление автоперехода из show-key.
    // remember (не rememberSaveable): после смерти процесса RN-эквивалент тоже
    // потерян (mode в useState) — пользователь повторяет вход.
    var postSignIn by remember { mutableStateOf<PostSignInSurface?>(null) }
    // Экран «ключ не найден» (screen-login, VAL-HANDOFF-IMP-002): кнопки ведут
    // СРАЗУ в выбранный РЕЖИМ логина (RN setMode('login')/'create',
    // login.tsx:82-90 — мимо choose). Два флага: один remember-состояние
    // переживает рекомпозиции графа; тап «создать аккаунт» сбрасывает
    // «ввести ключ» (порядок ветвления ниже). Состояние сессии решает
    // маршрутизацию дальше (SignedIn пересоздаёт граф на вкладки), а SessionManager
    // сохранил признак «сессия жила» (signedOutOrKeyNotFound) — экран «не
    // найден» после действия пользователя больше не показывается.
    // Saved across an Activity recreation: a rotation on the key form must not bring «Key not found» back.
    var keyNotFoundToLoginMode by rememberSaveable { mutableStateOf(false) }
    var keyNotFoundToCreateMode by rememberSaveable { mutableStateOf(false) }
    var keyNotFoundLoginNotice by rememberSaveable(stateSaver = StaleKeyNoticeSaver) { mutableStateOf<SavedKeyOutcome?>(null) }
    // "Use a different key" on the retry screen (SessionState.RetryNeeded) opens key entry.
    var retryToLoginMode by rememberSaveable { mutableStateOf(false) }
    // Потеря сессии (выход/явный 401) закрывает окно и сбрасывает поверхность:
    // ключ нового входа (если пользователь войдёт снова) обязан быть свежим —
    // stale-ключ старого аккаунта не показывается. RN-паритет: после потери
    // сессии continue из show-key всё равно уводил в auth gate (вкладки
    // недостижимы), здесь то же состояние достигается сразу.
    LaunchedEffect(postSignIn != null) {
        if (postSignIn != null && session.state.value !is SessionState.SignedIn) {
            postSignIn = null
        }
    }
    // Единственный запуск стартовой последовательности на жизнь процесса —
    // ВНЕ [AppEnvironment]: поддерево под key(customAppLocale) в
    // [AppLocalizedContent] пересоздаётся при смене языка, и LaunchedEffect
    // внутри перезапустил бы startup() (сплеш-вспышка + повторный me-запрос;
    // транзиентный сбой выкинул бы на логин). Перекомпоновка подписей сессию
    // не трогает (Stage 6 п.5, VAL-I18N-004/006). startupIfNeeded, а не
    // startup(): на Android пересоздание Activity (поворот, масштаб шрифта)
    // монтирует новый состав UI поверх того же менеджера (граф — на процесс,
    // architecture.md §9) — инициализированная сессия не перезапускается
    // (фикс M6 VAL-SHELL-003).
    LaunchedEffect(Unit) { session.startupIfNeeded() }
    // Read alongside the session start, so auto-mode statuses have the table by their first frame.
    LaunchedEffect(Unit) { TzLatitudesStore.loadOrEmpty() }
    // users.timezone follows the device zone on sign-in, cold start and resume (architecture §8.6).
    LaunchedEffect(Unit) {
        val foreground = AppForeground()
        try {
            TimezoneSync(session).run(foreground.isResumed)
        } finally {
            foreground.close()
        }
    }
    // Kill-switch (Stage 12 п.1, VAL-REL-001): параллельно со стартом сессии,
    // СТАРТ НЕ ГЕЙТИТ — пока fetch не решится (короткий таймаут android-actual),
    // UI работает как обычно; решённый Blocked заменяет всё содержимое ниже.
    LaunchedEffect(Unit) { killSwitch.checkIfNeeded() }
    // Вердикт на процесс (гейт живёт в SessionGraph — пересоздание Activity
    // не перечитывает конфиг и не мигает контентом).
    val killSwitchVerdict by killSwitch.verdict.collectAsState()
    // Системный выбор языка приложения тоже проходит shipped-фильтр: через adb его можно
    // поставить в скрытый ar, но пользовательская локаль обязана остаться поставляемой.
    val uiLocale = if (languageSettle == null) {
        startupLanguageOverride?.let { AppLanguage.shippedFromWire(it)?.wire }
    } else {
        languagePreference?.wire
    }
    AppEnvironment(customAppLocale = uiLocale) {
        // Системный выбор читается после установки локали UI, а не из прежней локали процесса.
        val pushLanguage = effectiveAppLanguage(languagePreference, LocalAppLocale.current).wire
        // Сверка ведётся на пользователя, поэтому вход другого аккаунта тоже её запускает.
        LaunchedEffect(languageSettle, signedInUserId, pushLanguage) {
            val settle = languageSettle ?: return@LaunchedEffect
            val userId = signedInUserId ?: return@LaunchedEffect
            val before = settle.savedBefore?.wire ?: PushLanguageFollower.LEGACY_PUSH_LANGUAGE
            PushLanguageFollower.forPush(push, settings).onLanguage(userId, pushLanguage, primeWith = before)
        }
        val darkTheme = resolveDarkTheme(themePreference, systemDark, themePreferenceRead, lastWindowDark)
        GreenThumbTheme(darkTheme = darkTheme) {
            SyncWindowColors(page = greenThumbExtendedColors().page, dark = darkTheme)
            if (themePreferenceRead) SyncAppNightMode(appNightMode(themePreference))
            // Блокирующий экран обновления ВЫШЕ маршрутизации и сессии (план
            // Stage 12 п.1): отозванная версия не показывает ни растений, ни
            // входа — только ссылку в стор. Пока Allowed/проверка идёт —
            // обычный старт.
            if (killSwitchVerdict is KillSwitchVerdict.Blocked) {
                EndKeptRuns()
                GtPageRoot {
                    GtUpdateRequiredScreen(
                        onOpenStore = { OpenUrl.open(platformStoreUrl) },
                    )
                }
                return@GreenThumbTheme
            }
            val state by session.state.collectAsState()
            val introSeen by settings.introSeen.collectAsState(initial = null)
            val route = resolveStartRoute(state, introSeen)
            if (state is SessionState.SignedIn) {
                // Вход состоялся — флаги режимов «ключ не найден» больше не
                // нужны (fresh remember при следующем KeyNotFound после потери
                // сессии: RN mode тоже терялся).
                keyNotFoundToLoginMode = false
                keyNotFoundToCreateMode = false
                keyNotFoundLoginNotice = null
                retryToLoginMode = false
            }
            // Окно после входа активно, только пока пользователь действительно
            // вошёл и маршрутизация ведёт на вкладки (RN: user && mode ==
            // 'show-key' — подавление; выход/401 закрывают окно).
            val windowActive = state is SessionState.SignedIn && route == StartRoute.Dashboard
            if (windowActive && postSignIn != null) {
                // Дашборд отложен до завершения окна (RN: вкладки не показываются
                // из show-key). Смена языка пересчитывает route от того же
                // состояния — окно не теряется.
                EndKeptRuns()
                GtPageRoot {
                    PostSignInHost(
                        surface = postSignIn!!,
                        userId = (state as SessionState.SignedIn).user.id,
                        push = push,
                        pushLanguage = pushLanguage,
                        onDone = { postSignIn = null },
                    )
                }
            } else {
                // KeyNotFound после тапа кнопки показывается как ветка логина с
                // СРАЗУ выбранным режимом (RN setMode — мимо choose); тап
                // «создать аккаунт» сбрасывает «ввести ключ» (если оба — пользователь
                // жмёт последнюю кнопку).
                val effectiveRoute =
                    if (route == StartRoute.KeyNotFound && (keyNotFoundToLoginMode || keyNotFoundToCreateMode)) {
                        StartRoute.Login
                    } else if (route == StartRoute.RetrySignIn && retryToLoginMode) {
                        StartRoute.Login
                    } else {
                        route
                    }
                // Запуск, оставленный поворотом экрану графа аккаунта (экспорт, импорт, камера), забрать некому, когда
                // новая Activity показывает другой экран. Loading не в счёт: это первый кадр до чтения настроек.
                if (effectiveRoute != StartRoute.Dashboard && effectiveRoute != StartRoute.Loading) EndKeptRuns()
                when (effectiveRoute) {
                    StartRoute.Loading -> GtSplash()
                    StartRoute.RetrySignIn -> GtPageRoot {
                        GtSignInRetryScreen(
                            onRetry = { session.retryStartup() },
                            onOtherKey = { retryToLoginMode = true },
                        )
                    }
                    is StartRoute.HandoffImportFailed -> GtPageRoot {
                        GtHandoffImportFailedScreen(recoveryKey = effectiveRoute.recoveryKey)
                    }
                    StartRoute.KeyNotFound ->
                        // Кнопки экрана (screen-login): «ввести ключ» → режим
                        // login, «создать аккаунт» → режим create (RN setMode,
                        // login.tsx:82-90). Граф пересоздаётся со стартом в
                        // выбранном режиме; смена состояния на SignedIn сама
                        // сменяет маршрутизацию.
                        GtPageRoot {
                            GtKeyNotFoundScreen(
                                session = session,
                                onEnterLogin = {
                                    keyNotFoundToCreateMode = false
                                    keyNotFoundToLoginMode = true
                                },
                                onEnterCreate = {
                                    keyNotFoundToLoginMode = false
                                    keyNotFoundToCreateMode = true
                                },
                                onStaleSavedKey = {
                                    keyNotFoundToCreateMode = false
                                    keyNotFoundToLoginMode = true
                                    keyNotFoundLoginNotice = SavedKeyOutcome.StaleKey
                                },
                            )
                        }
                    StartRoute.Dashboard -> GtAppNavGraph(
                        startDestination = NavRoutes.TABS_DASHBOARD,
                        sessionUserId = state.sessionUserIdOrNull(),
                        onlineSession = state is SessionState.SignedIn,
                        session = session,
                        connectivity = connectivity,
                        plants = plants,
                        settings = settings,
                        push = push,
                        pushLanguage = { pushLanguage },
                        // Deep-link пуша и виджета (Stage 9 п.7, §5.8): id
                        // получает только ветка с аккаунтом — SignedIn или
                        // Offline (сохранённый ключ + cached_user, карточка из
                        // Room). Без сессии вход не обходится: welcome/login
                        // extra не читают, id ждёт входа.
                        pendingPlantId = if (state is SessionState.SignedIn || state is SessionState.Offline) {
                            launchPlantId
                        } else {
                            null
                        },
                        onPendingPlantIdConsumed = onLaunchPlantIdConsumed,
                        speciesIdentifier = speciesIdentifier,
                        plantDiagnoser = plantDiagnoser,
                        dataTransfer = dataTransfer,
                        homeWidgets = homeWidgets,
                    )
                    StartRoute.Welcome -> GtAppNavGraph(
                        startDestination = NavRoutes.WELCOME,
                        sessionUserId = null,
                        onlineSession = false,
                        session = session,
                        connectivity = connectivity,
                        plants = plants,
                        settings = settings,
                    )
                    // Ветка логина — единственный производитель ключа (RN
                    // handleCreateAccount → setMode('show-key')); колбэк открывает
                    // окно после входа, подавляя автопереход на вкладки. Стартовый
                    // режим: из экрана «ключ не найден» — выбранный кнопкой
                    // (RN setMode login.tsx:82-90), иначе choose.
                    StartRoute.Login -> GtAppNavGraph(
                        startDestination = NavRoutes.LOGIN,
                        sessionUserId = null,
                        onlineSession = false,
                        session = session,
                        connectivity = connectivity,
                        plants = plants,
                        settings = settings,
                        initialLoginMode = when {
                            keyNotFoundToLoginMode || retryToLoginMode -> LoginMode.Login
                            keyNotFoundToCreateMode -> LoginMode.Create
                            else -> LoginMode.Choose
                        },
                        initialLoginNotice = keyNotFoundLoginNotice,
                        onAccountCreated = { recoveryKey ->
                            val current = session.recoveryKey.value
                            postSignIn = PostSignInSurface.ShowKey(
                                recoveryKey,
                                keyNotStored = current is CurrentRecoveryKey.Present && !current.savedOnDevice,
                            )
                        },
                    )
                }
            }
            // A sign-in (typed or saved key) whose key the phone could not store: warn at once,
            // not only inside Profile, so the user saves it before the app is closed.
            val keyNotStoredNotice by session.keyNotStoredNotice.collectAsState()
            val currentKey by session.recoveryKey.collectAsState()
            val unstoredKey = (currentKey as? CurrentRecoveryKey.Present)?.takeIf { !it.savedOnDevice }?.key
            if (keyNotStoredNotice && state is SessionState.SignedIn && unstoredKey != null) {
                GtAlertDialog(
                    title = stringResource(Res.string.profile_recoveryKey),
                    message = stringResource(Res.string.session_keyNotStored) + "\n\n" + unstoredKey,
                    buttons = listOf(
                        GtAlertButton(
                            text = stringResource(Res.string.handoffModal_copy),
                            onClick = {
                                Clipboard.copy(unstoredKey)
                                session.dismissKeyNotStoredNotice()
                            },
                        ),
                        GtAlertButton(text = "OK", onClick = { session.dismissKeyNotStoredNotice() }),
                    ),
                    onDismissRequest = { session.dismissKeyNotStoredNotice() },
                )
            }
            // A sign-in finished a key change in the background: the key the user saved is dead.
            val keyChangeFinishedNotice by session.keyChangeFinishedNotice.collectAsState()
            val finishedKey = (currentKey as? CurrentRecoveryKey.Present)?.key
            if (keyChangeFinishedNotice && !keyNotStoredNotice && state is SessionState.SignedIn && finishedKey != null) {
                GtAlertDialog(
                    title = stringResource(Res.string.profile_recoveryKey),
                    message = stringResource(Res.string.session_keyChangeFinished) + "\n\n" + finishedKey,
                    buttons = listOf(
                        GtAlertButton(
                            text = stringResource(Res.string.handoffModal_copy),
                            onClick = {
                                Clipboard.copy(finishedKey)
                                session.dismissKeyChangeFinishedNotice()
                            },
                        ),
                        GtAlertButton(text = "OK", onClick = { session.dismissKeyChangeFinishedNotice() }),
                    ),
                    onDismissRequest = { session.dismissKeyChangeFinishedNotice() },
                )
            }
            // The server proved a new key dead without a tap: the key on screen is the one to keep.
            val keyChangeFailedNotice by session.keyChangeFailedNotice.collectAsState()
            if (keyChangeFailedNotice && !keyNotStoredNotice && !keyChangeFinishedNotice &&
                state is SessionState.SignedIn && finishedKey != null
            ) {
                GtAlertDialog(
                    title = stringResource(Res.string.profile_recoveryKey),
                    message = stringResource(Res.string.session_keyChangeFailed) + "\n\n" + finishedKey,
                    buttons = listOf(
                        GtAlertButton(
                            text = stringResource(Res.string.handoffModal_copy),
                            onClick = {
                                Clipboard.copy(finishedKey)
                                session.dismissKeyChangeFailedNotice()
                            },
                        ),
                        GtAlertButton(text = "OK", onClick = { session.dismissKeyChangeFailedNotice() }),
                    ),
                    onDismissRequest = { session.dismissKeyChangeFailedNotice() },
                )
            }
        }
    }
}

/** Only [SavedKeyOutcome.StaleKey] is ever shown as the login notice, so one flag restores it. */
internal val StaleKeyNoticeSaver: Saver<SavedKeyOutcome?, Boolean> = Saver(
    save = { it == SavedKeyOutcome.StaleKey },
    restore = { stale -> if (stale) SavedKeyOutcome.StaleKey else null },
)
