package site.xmpp.greenthumb.ui.screens.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import site.xmpp.greenthumb.data.FirstStepsFacts
import site.xmpp.greenthumb.data.FirstStepsFlags
import site.xmpp.greenthumb.data.firstStepsRowShown
import org.jetbrains.compose.resources.stringResource
import site.xmpp.greenthumb.core.SUPPORT_EMAIL
import site.xmpp.greenthumb.core.network.ApiError
import site.xmpp.greenthumb.core.platform.AppVersion
import site.xmpp.greenthumb.core.platform.Clipboard
import site.xmpp.greenthumb.core.platform.Haptics
import site.xmpp.greenthumb.core.platform.OpenUrl
import site.xmpp.greenthumb.core.platform.PushOutcome
import site.xmpp.greenthumb.core.platform.PushTokens
import site.xmpp.greenthumb.core.platform.canChooseSystemAppLanguage
import site.xmpp.greenthumb.core.platform.chooseAppLanguage
import site.xmpp.greenthumb.core.platform.platformPushIsLocalOnly
import site.xmpp.greenthumb.core.platform.effectiveAppLanguage
import site.xmpp.greenthumb.core.platform.platformNeedsVisibleBack
import site.xmpp.greenthumb.core.platform.platformPadsTabBarForHomeIndicator
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.core.storage.AppPreferencesStore
import site.xmpp.greenthumb.core.storage.KeyRotation
import site.xmpp.greenthumb.core.storage.MissingRecoveryKeyException
import site.xmpp.greenthumb.core.storage.SignOutCheck
import site.xmpp.greenthumb.core.storage.SessionManager
import site.xmpp.greenthumb.core.storage.SessionState
import site.xmpp.greenthumb.core.storage.ThemePreference
import site.xmpp.greenthumb.ui.components.GtAlertDialog
import site.xmpp.greenthumb.ui.components.GtAlertButton
import site.xmpp.greenthumb.ui.components.GtAlertButtonStyle
import site.xmpp.greenthumb.ui.components.GtBellOutlineMark
import site.xmpp.greenthumb.ui.components.GtCheckMark
import site.xmpp.greenthumb.ui.components.GtChevronDirection
import site.xmpp.greenthumb.ui.components.GtChevronMark
import site.xmpp.greenthumb.ui.components.GtLeafMark
import site.xmpp.greenthumb.ui.components.GtJournalMark
import site.xmpp.greenthumb.ui.components.GtContrastMark
import site.xmpp.greenthumb.ui.components.GtCopyMark
import site.xmpp.greenthumb.ui.components.GtGlobeMark
import site.xmpp.greenthumb.ui.components.GtIconButton
import site.xmpp.greenthumb.ui.components.GtKeyMark
import site.xmpp.greenthumb.ui.components.GtLockMark
import site.xmpp.greenthumb.ui.components.GtModal
import site.xmpp.greenthumb.ui.components.GtMoonMark
import site.xmpp.greenthumb.ui.components.GtPaletteMark
import site.xmpp.greenthumb.ui.components.GtPersonMark
import site.xmpp.greenthumb.ui.components.GtRefreshMark
import site.xmpp.greenthumb.ui.components.GtSendMark
import site.xmpp.greenthumb.ui.components.GtStepsMark
import site.xmpp.greenthumb.ui.components.GtSignOutMark
import site.xmpp.greenthumb.ui.components.GtTrashMark
import site.xmpp.greenthumb.ui.components.GtSunMark
import site.xmpp.greenthumb.ui.components.GtSwitchIndicator
import site.xmpp.greenthumb.ui.components.gtSwitchRow
import site.xmpp.greenthumb.ui.components.borderHairline
import site.xmpp.greenthumb.ui.components.gtReadableWidth
import site.xmpp.greenthumb.ui.res.Res
import site.xmpp.greenthumb.ui.screens.login.SaveKeyToPasswordManager
import site.xmpp.greenthumb.ui.screens.login.rememberVaultSaver
import site.xmpp.greenthumb.ui.res.common_cancel
import site.xmpp.greenthumb.ui.res.data_exportContinue
import site.xmpp.greenthumb.ui.res.data_exportWarningMessage
import site.xmpp.greenthumb.ui.res.data_exportWarningTitle
import site.xmpp.greenthumb.ui.res.profile_dataExport
import site.xmpp.greenthumb.ui.res.profile_dataImport
import site.xmpp.greenthumb.ui.res.profile_dataTitle
import site.xmpp.greenthumb.ui.res.common_error
import site.xmpp.greenthumb.ui.res.handoffModal_copy
import site.xmpp.greenthumb.ui.res.privacy_aboutBody
import site.xmpp.greenthumb.ui.res.privacy_aboutTitle
import site.xmpp.greenthumb.ui.res.profile_sendFeedback
import site.xmpp.greenthumb.ui.res.profile_sendFeedbackBody
import site.xmpp.greenthumb.ui.res.profile_showFirstSteps
import site.xmpp.greenthumb.ui.res.profile_showFirstStepsBody
import site.xmpp.greenthumb.ui.res.profile_anonymous
import site.xmpp.greenthumb.ui.res.profile_appDescription
import site.xmpp.greenthumb.ui.res.profile_chooseLanguage
import site.xmpp.greenthumb.ui.res.profile_chooseTheme
import site.xmpp.greenthumb.ui.res.profile_deleteAccount
import site.xmpp.greenthumb.ui.res.profile_generateNewKey
import site.xmpp.greenthumb.ui.res.profile_generating
import site.xmpp.greenthumb.ui.res.profile_hide
import site.xmpp.greenthumb.ui.res.profile_keyRegenerated
import site.xmpp.greenthumb.ui.res.profile_keyRegeneratedHint
import site.xmpp.greenthumb.ui.res.profile_language
import site.xmpp.greenthumb.ui.res.profile_notificationTime
import site.xmpp.greenthumb.ui.res.profile_notificationEveryDay
import site.xmpp.greenthumb.ui.res.profile_notificationLocalTime
import site.xmpp.greenthumb.ui.res.profile_notificationTimeUpdated
import site.xmpp.greenthumb.ui.res.profile_notifications
import site.xmpp.greenthumb.ui.res.profile_notificationsDisabled
import site.xmpp.greenthumb.ui.res.profile_notificationsDisabledHint
import site.xmpp.greenthumb.ui.res.profile_notificationsDisabledHintLocalOnly
import site.xmpp.greenthumb.ui.res.profile_notificationsEnabled
import site.xmpp.greenthumb.ui.res.profile_notificationsEnabledHint
import site.xmpp.greenthumb.ui.res.profile_notificationsEnabledHintLocalOnly
import site.xmpp.greenthumb.ui.res.profile_iosPushNote
import site.xmpp.greenthumb.ui.res.profile_pickerCancel
import site.xmpp.greenthumb.ui.res.profile_pushPermissionDenied
import site.xmpp.greenthumb.ui.res.profile_keyChangeNotStored
import site.xmpp.greenthumb.ui.res.profile_keyChangeRetry
import site.xmpp.greenthumb.ui.res.profile_keyChangeSuperseded
import site.xmpp.greenthumb.ui.res.profile_keyChangeUnfinished
import site.xmpp.greenthumb.ui.res.profile_currentKeyLabel
import site.xmpp.greenthumb.ui.res.profile_newKeyLabel
import site.xmpp.greenthumb.ui.res.profile_recoveryKey
import site.xmpp.greenthumb.ui.res.profile_signOutAnyway
import site.xmpp.greenthumb.ui.res.profile_signOutSaveKeyFirst
import site.xmpp.greenthumb.ui.res.profile_recoveryKeyHint
import site.xmpp.greenthumb.ui.res.profile_regenerateNoKey
import site.xmpp.greenthumb.ui.res.profile_regenerateUncertain
import site.xmpp.greenthumb.ui.res.profile_regenerateWarning
import site.xmpp.greenthumb.ui.res.profile_settingsSaved
import site.xmpp.greenthumb.ui.res.profile_show
import site.xmpp.greenthumb.ui.res.profile_showKeyQr
import site.xmpp.greenthumb.ui.res.profile_signOut
import site.xmpp.greenthumb.ui.res.profile_signOutConfirm
import site.xmpp.greenthumb.ui.res.profile_signOutWarning
import site.xmpp.greenthumb.ui.res.profile_saving
import site.xmpp.greenthumb.ui.res.profile_testNotification
import site.xmpp.greenthumb.ui.res.profile_testSent
import site.xmpp.greenthumb.ui.res.profile_testSentHint
import site.xmpp.greenthumb.ui.res.profile_theme
import site.xmpp.greenthumb.ui.res.profile_themeAuto
import site.xmpp.greenthumb.ui.res.profile_themeDark
import site.xmpp.greenthumb.ui.res.profile_themeLight
import site.xmpp.greenthumb.ui.res.profile_title
import site.xmpp.greenthumb.ui.res.progress_entry
import site.xmpp.greenthumb.ui.res.session_keyNotFoundTitle
import site.xmpp.greenthumb.ui.res.session_keyNotStored
import site.xmpp.greenthumb.ui.theme.GreenThumbColors
import site.xmpp.greenthumb.ui.theme.GtParagraph
import site.xmpp.greenthumb.ui.theme.Radii
import site.xmpp.greenthumb.ui.theme.Sizes
import site.xmpp.greenthumb.ui.theme.Spacing
import site.xmpp.greenthumb.ui.theme.greenThumbExtendedColors

/**
 * Высота списка пикера времени: RN maxHeight: '70%' экрана (RN-окно ~390dp
 * ширины, ~844 высоты → ~590dp; ближайшие шаги шкалы [Spacing] — 24×25=600).
 * Абсолютная высота: список скроллится, точный потолок не критичен.
 */
private val TimePickerListHeight: Dp = Spacing.xxl * 25

/**
 * Экран профиля (Stage 7 п.4, фича screen-profile) — порт
 * `app/(tabs)/profile.tsx` (736 строк, прочитана целиком). Секции 1:1:
 *
 * - аккаунт-карточка (имя/аноним + подзаголовок приложения);
 * - уведомления: тумблер (состояние подписки [PushTokens.subscriptionStatus],
 *   RN checkExpoSubscription на mount; недоступно → off), время уведомления
 *   (пикер целых часов 00:00–23:00, PATCH `HH:00`, no-op на тот же час,
 *   активен только при включённых пулах — RN `onPress={pushEnabled ? …}`),
 *   тестовое уведомление (только при включённых; активная реализация M9);
 * - язык (пикер-модалка, чекмарк на текущем, немедленное применение —
 *   RN changeLanguage; VAL-I18N-004/006);
 * - тема (пикер light/dark/auto, чекмарк, немедленное применение — RN
 *   setThemePreference; VAL-THEME-002);
 * - recovery key (show/hide, копирование с «скопировано» на 2 с, регенерация
 *   с подтверждающим диалогом — [SessionManager.regenerateRecoveryKey],
 *   новый ключ сохранён и показан — VAL-PROFILE-001);
 * - About & Privacy (текст + support email mailto через [OpenUrl]);
 * - выход (диалог подтверждения → [SessionManager.signOut] — полная
 *   локальная чистка M4, VAL-PROFILE-006);
 * - версия внизу ([AppVersion.name], RN Constants.expoConfig?.version —
 *   VAL-PROFILE-007).
 *
 * Отличия от RN, осознанные по parity-файлу:
 * - Ionicons → Canvas-метки (material-icons в пинах нет, прецедент
 *   GtBottomTabs); иконка копирования [GtIconButton] — как show-key;
 * - `colors.primary + '22'` (альфа-хвост строки) → primaryContainer
 *   (прецедент welcome/login); скопированный checkmark —
 *   [GreenThumbColors.success] (`#22c55e` RN);
 * - RN-гаптика перенесена (M10, VAL-ANIM-004): успех подписки/теста/времени/
 *   регенерации → [Haptics.success], отключение пушей/копия ключа/язык/тема →
 *   [Haptics.light] (RN notificationAsync/impactAsync, 8 точек profile.tsx);
 *   fire-and-forget, тапы не меняют данные (desktop no-op);
 * - RN-ветка isExpoGo («Requires development build») не переносится:
 *   KMP всегда standalone-сборка;
 * - текст предупреждения регенерации — RN-хардкод (англ. строка в исходнике
 *   profile.tsx) заводится ключом `profile.regenerateWarning` в обеих локалях
 *   (RN-хардкод — не баг паритета, а пробел i18n; по решению Stage 7 ключи
 *   портируются);
 * - pushLanguage — лямбда (значение на момент действия): wire-значение
 *   AppLanguage ('ru'/'en'); RN-фолбэк 'ru' при системной локали решает
 *   вызывающий ([site.xmpp.greenthumb.App]), экран не пересчитывает.
 *
 * Экран живёт под [AppLocalizedContent] (GtAppNavGraph): смена языка
 * перекомпоновывает remember-состояние вместе с подписями (VAL-I18N-006).
 */
@Composable
public fun ProfileScreen(
    session: SessionManager,
    settings: AppPreferencesStore,
    push: PushTokens,
    pushLanguage: () -> String,
    onAddPlant: () -> Unit = {},
    /** Удаление аккаунта (Stage 12 п.4): открывает экран подтверждения. */
    onDeleteAccount: () -> Unit = {},
    /** Opens the recovery key QR screen. */
    onShowKeyQr: () -> Unit = {},
    /** Opens streaks and achievements; null hides the entry (no account). */
    onOpenProgress: (() -> Unit)? = null,
    /** Экспорт аккаунта в файл (architecture §5); null скрывает раздел «Данные» (платформа не умеет). */
    onExportData: (() -> Unit)? = null,
    /** Импорт из файла экспорта; null скрывает его строку. */
    onImportData: (() -> Unit)? = null,
    /** After «Show first steps»: go where the card is. */
    onShowFirstSteps: () -> Unit = {},
    /**
     * Live facts behind the «First steps» card of this user, or null when the host has no card. The row
     * «Show first steps» goes away once every step is known to be done ([firstStepsRowShown]); null keeps it.
     */
    firstSteps: FirstStepsFacts? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    // Пользователь из реактивного состояния сессии: applyUser после
    // PATCH/регенерации обновляет и подписи экрана, и cached_user.
    val sessionState by session.state.collectAsState()
    val user = (sessionState as? SessionState.SignedIn)?.user
    // The key comes from secure storage: the server may leave `recovery_key` out.
    val storedKey = rememberStoredRecoveryKey(session)
    // A new key waits for the server's confirm: Profile shows "not finished" with a retry.
    val keyChangePending by session.keyChangePending.collectAsState()
    // The new key of an unfinished change, not yet proven by the server: shown next to the key.
    val unconfirmedKey by session.unconfirmedRecoveryKey.collectAsState()

    // Локальные состояния RN profile.tsx (порядок как у RN).
    var keyVisible by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var newKeyCopied by remember { mutableStateOf(false) }
    var regenerating by remember { mutableStateOf(false) }
    var signingOut by remember { mutableStateOf(false) }
    var pushEnabled by remember { mutableStateOf(false) }
    var pushLoading by remember { mutableStateOf(true) }
    // The server answered the status question, or the toggle changed it here; a failed question stays unknown.
    var pushStatusKnown by remember { mutableStateOf(false) }
    var pushToggling by remember { mutableStateOf(false) }
    var testSending by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var savingTime by remember { mutableStateOf(false) }
    var showLanguagePicker by remember { mutableStateOf(false) }
    var showThemePicker by remember { mutableStateOf(false) }
    var showRegenerateConfirm by remember { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var showExportWarning by remember { mutableStateOf(false) }
    // An unfinished key change at sign-out: the key to save before "Sign out anyway".
    var saveKeyBeforeSignOut by remember { mutableStateOf<SignOutCheck.SaveKeyFirst?>(null) }
    // A key change in flight lost its answer at sign-out (R2-5).
    var signOutUncertain by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<SuccessEvent?>(null) }
    val vaultSaver = rememberVaultSaver()
    // After regeneration the password-manager entry still holds the old key until saved again.
    var keyIsNew by remember { mutableStateOf(false) }

    val themePreference by settings.theme.collectAsState(initial = null)
    val languagePreference by settings.language.collectAsState(initial = null)
    // Язык без перевода в сборке UI рисует ресурсами values/ (английский) — строка и чекмарк показывают его.
    val shownLanguage = effectiveAppLanguage(languagePreference).takeIf { it in AppLanguage.shipped } ?: AppLanguage.En

    // Статус подписки на mount (RN profile.tsx:60-73); недоступен → off.
    LaunchedEffect(user?.id) {
        if (user == null) return@LaunchedEffect
        pushLoading = true
        pushStatusKnown = false
        pushEnabled = try {
            push.subscriptionStatus().also { pushStatusKnown = true }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            // RN checkExpoSubscription().catch(() => setPushEnabled(false)).
            false
        }
        pushLoading = false
    }

    // Тексты модалок — до корутин (stringResource композабелен, catch — нет).
    val errorTitle = stringResource(Res.string.common_error)
    val settingsSavedTitle = stringResource(Res.string.profile_settingsSaved)
    val timeUpdatedText = stringResource(Res.string.profile_notificationTimeUpdated)
    val keyRegeneratedTitle = stringResource(Res.string.profile_keyRegenerated)
    val keyRegeneratedHint = stringResource(Res.string.profile_keyRegeneratedHint)
    val testSentTitle = stringResource(Res.string.profile_testSent)
    val testSentHint = stringResource(Res.string.profile_testSentHint)
    val notificationsEnabledTitle = stringResource(Res.string.profile_notificationsEnabled)
    // Local-only notifications (iOS): the hints promise no watering reminders.
    val notificationsEnabledHint = stringResource(
        if (platformPushIsLocalOnly) {
            Res.string.profile_notificationsEnabledHintLocalOnly
        } else {
            Res.string.profile_notificationsEnabledHint
        },
    )
    val notificationsDisabledTitle = stringResource(Res.string.profile_notificationsDisabled)
    val notificationsDisabledHint = stringResource(
        if (platformPushIsLocalOnly) {
            Res.string.profile_notificationsDisabledHintLocalOnly
        } else {
            Res.string.profile_notificationsDisabledHint
        },
    )
    val permissionDeniedText = stringResource(Res.string.profile_pushPermissionDenied)
    val cancelText = stringResource(Res.string.common_cancel)
    val generateTitle = stringResource(Res.string.profile_generateNewKey)
    val regenerateWarning = stringResource(Res.string.profile_regenerateWarning)
    val regenerateNoKeyText = stringResource(Res.string.profile_regenerateNoKey)
    val regenerateUncertainText = stringResource(Res.string.profile_regenerateUncertain)
    val keyChangeSupersededText = stringResource(Res.string.profile_keyChangeSuperseded)
    val signOutTitle = stringResource(Res.string.profile_signOutConfirm)
    val signOutWarning = stringResource(Res.string.profile_signOutWarning)
    val signOutText = stringResource(Res.string.profile_signOut)
    val signOutAnywayText = stringResource(Res.string.profile_signOutAnyway)
    val signOutSaveKeyFirstText = stringResource(Res.string.profile_signOutSaveKeyFirst)
    val currentKeyLabel = stringResource(Res.string.profile_currentKeyLabel)
    val newKeyLabel = stringResource(Res.string.profile_newKeyLabel)
    val savingLabel = stringResource(Res.string.profile_saving)

    // Время уведомления: RN notification_time ?? '09:00', целые часы.
    val notificationTime = user?.notificationTime ?: "09:00"
    val currentHour = notificationTime.take(2).toIntOrNull()?.coerceIn(0, 23) ?: 0
    val currentTimeLabel = hourLabel(currentHour)

    // Outcome of a key change (regenerate or "Finish key change").
    fun applyKeyChange(result: KeyRotation) {
        when (result) {
            is KeyRotation.Done -> {
                keyVisible = true
                keyIsNew = true
                vaultSaver.resetConfirmation()
                // RN notificationAsync(Success) (profile.tsx:174).
                Haptics.success()
                success = SuccessEvent.KeyRegenerated
            }
            // The new key is on screen with the not-stored warning; the old key still works.
            KeyRotation.NotStored -> keyVisible = true
            // keyChangePending shows the retry.
            KeyRotation.Unfinished, KeyRotation.NothingPending, KeyRotation.Abandoned -> Unit
            KeyRotation.Superseded -> errorText = keyChangeSupersededText
        }
    }

    // ------------------------------------------------------------------
    // Секции
    // ------------------------------------------------------------------

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .statusBarsPadding()
            // Where the tab bar already sits above the home indicator, a second inset would leave a gap.
            .then(if (platformPadsTabBarForHomeIndicator) Modifier else Modifier.navigationBarsPadding())
            .verticalScroll(rememberScrollState())
            .gtReadableWidth()
            .padding(Spacing.xl),
    ) {
        Text(
            text = stringResource(Res.string.profile_title),
            style = MaterialTheme.typography.headlineMedium,
            color = scheme.onSurface,
        )
        Spacer(modifier = Modifier.height(Spacing.xl))

        // Аккаунт (RN SectionCard 1).
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
            ) {
                // The 40 dp avatar is centred on the 24 dp icon column, so the name starts on the row text line.
                Box(modifier = Modifier.size(Sizes.iconSlot), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .requiredSize(Spacing.xl * 2)
                            .background(scheme.primaryContainer, RoundedCornerShape(percent = 50)),
                        contentAlignment = Alignment.Center,
                    ) {
                        GtPersonMark(tint = scheme.secondary, modifier = Modifier.size(Spacing.xxl))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = user?.name?.takeIf { it.isNotBlank() }
                            ?: stringResource(Res.string.profile_anonymous),
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(Res.string.profile_appDescription),
                        modifier = Modifier.testTag("profile_appDescription"),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        // Три строки: на 360 dp при шрифте 2.0 ru/es/pt/fr не помещаются и в две.
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Уведомления (RN SectionCard 2: тумблер, время, тест).
        val onPushToggle: (Boolean) -> Unit = onPushToggle@{ value ->
            if (pushToggling) return@onPushToggle
            scope.launch {
                pushToggling = true
                try {
                    if (value) {
                        // RN-ветка enable: разрешение + подписка.
                        // Каркас: исход решает PushTokens (M9).
                        when (val outcome = push.requestSubscribe(pushLanguage())) {
                            is PushOutcome.Subscribed -> {
                                pushEnabled = true
                                pushStatusKnown = true
                                // RN notificationAsync(Success)
                                // (profile.tsx:95).
                                Haptics.success()
                                success = SuccessEvent.NotificationsEnabled
                            }
                            is PushOutcome.Denied -> errorText = permissionDeniedText
                            is PushOutcome.Error -> errorText = outcome.message
                        }
                    } else {
                        push.unsubscribe()
                        pushEnabled = false
                        pushStatusKnown = true
                        // RN impactAsync(Light) на отключение
                        // (profile.tsx:101).
                        Haptics.light()
                        success = SuccessEvent.NotificationsDisabled
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (e: ApiError) {
                    errorText = e.message
                } catch (other: Throwable) {
                    // M9 (реальный actual): неожиданный сбой
                    // платформенного шва — локализованное
                    // состояние ошибки, не краш UI
                    // (RN-паритет catch(error: any) → message).
                    errorText = other.message ?: other.toString()
                } finally {
                    pushToggling = false
                }
            }
        }
        // One card (M11 owner variant B): title + switch on one line, then «Каждый день в HH:00 ›».
        // Rows carry no horizontal padding of their own: SectionCard already insets 16 dp, so the
        // content edges match «Язык» and «Тема».
        SectionCard {
            ProfileRow(
                label = stringResource(Res.string.profile_notifications),
                icon = { GtBellOutlineMark(tint = scheme.secondary, modifier = it) },
                modifier = if (pushLoading) {
                    Modifier
                } else {
                    Modifier.gtSwitchRow(
                        checked = pushEnabled,
                        enabled = !pushToggling,
                        onCheckedChange = onPushToggle,
                    )
                },
                trailing = {
                    if (pushLoading) {
                        CircularProgressIndicator(
                            color = scheme.secondary,
                            modifier = Modifier.size(Spacing.xl),
                        )
                    } else {
                        GtSwitchIndicator(checked = pushEnabled)
                    }
                },
            )
            ProfileRow(
                label = if (savingTime) {
                    stringResource(Res.string.profile_saving)
                } else {
                    stringResource(Res.string.profile_notificationEveryDay, currentTimeLabel)
                },
                labelColor = if (pushEnabled) greenThumbExtendedColors().accentText else scheme.onSurfaceVariant,
                labelWeight = FontWeight.SemiBold,
                supporting = stringResource(Res.string.profile_notificationLocalTime),
                chevron = true,
                // Off: no click action at all, so TalkBack does not offer a tap that does nothing.
                modifier = if (pushEnabled) Modifier else Modifier.alpha(GreenThumbColors.disabledContentAlpha),
                onClick = if (pushEnabled) ({ showTimePicker = true }) else null,
                enabled = !savingTime,
            )
            if (pushEnabled) {
                RowDivider()
                ProfileRow(
                    label = if (testSending) stringResource(Res.string.profile_saving)
                    else stringResource(Res.string.profile_testNotification),
                    icon = { GtSendMark(tint = scheme.secondary, modifier = it) },
                    enabled = !testSending,
                    onClick = {
                            if (testSending) return@ProfileRow
                            scope.launch {
                                testSending = true
                                try {
                                    push.sendLocalTestNotification()
                                    // RN notificationAsync(Success) (profile.tsx:116).
                                    Haptics.success()
                                    success = SuccessEvent.TestSent
                                } catch (cancellation: CancellationException) {
                                    throw cancellation
                                } catch (error: Throwable) {
                                    // M9 (реальный actual): сбой показа
                                    // (канал/разрешение/сервис) — модалка
                                    // ошибки, не краш UI (RN-паритет
                                    // catch(error: any) → showAlert(error.message)).
                                    errorText = error.message ?: error.toString()
                                } finally {
                                    testSending = false
                                }
                            }
                    },
                )
            }
            if (platformPushIsLocalOnly) {
                Text(
                    text = stringResource(Res.string.profile_iosPushNote),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = ProfileRowTextStart, top = Spacing.xs)
                        .testTag(ProfileRowTags.IOS_PUSH_NOTE),
                )
            }
        }

        // Язык (RN SectionCard 3).
        SectionCard {
            ProfileRow(
                icon = { GtGlobeMark(tint = scheme.secondary, modifier = it) },
                chevron = true,
                label = stringResource(Res.string.profile_language),
                // Название языка — на самом языке (architecture §9 Q2), не на языке UI.
                value = shownLanguage.nativeName,
                onClick = { showLanguagePicker = true },
            )
        }

        // Тема (RN SectionCard 4).
        SectionCard {
            ProfileRow(
                icon = { GtPaletteMark(tint = scheme.secondary, modifier = it) },
                chevron = true,
                label = stringResource(Res.string.profile_theme),
                value = when (themePreference) {
                    ThemePreference.Light -> stringResource(Res.string.profile_themeLight)
                    ThemePreference.Dark -> stringResource(Res.string.profile_themeDark)
                    ThemePreference.Auto, null -> stringResource(Res.string.profile_themeAuto)
                },
                onClick = { showThemePicker = true },
            )
        }

        // Recovery key (RN SectionCard 4).
        SectionCard {
            // Notes under the title start on the row text line (M19).
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                ProfileRow(
                    label = stringResource(Res.string.profile_recoveryKey),
                    icon = { GtKeyMark(tint = scheme.secondary, modifier = it) },
                    trailing = {
                        Text(
                            text = stringResource(
                                if (keyVisible) Res.string.profile_hide else Res.string.profile_show,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.tertiary,
                            modifier = Modifier
                                .heightIn(min = Sizes.touch)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Button,
                                ) { keyVisible = !keyVisible }
                                .wrapContentHeight(Alignment.CenterVertically),
                        )
                    },
                )
                Text(
                    text = stringResource(Res.string.profile_recoveryKeyHint),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = ProfileRowTextStart),
                )
                if (user != null && storedKey is StoredRecoveryKey.Present && !storedKey.savedOnDevice) {
                    Text(
                        text = stringResource(Res.string.session_keyNotStored),
                        style = GtParagraph.of(MaterialTheme.typography.bodySmall),
                        color = scheme.error,
                        modifier = Modifier.padding(start = ProfileRowTextStart),
                    )
                }
                if (user != null && unconfirmedKey != null && !keyChangePending) {
                    // NotStored: the new key is only in memory; the old key still works.
                    Text(
                        text = stringResource(Res.string.profile_keyChangeNotStored),
                        style = GtParagraph.of(MaterialTheme.typography.bodySmall),
                        color = scheme.error,
                        modifier = Modifier.padding(start = ProfileRowTextStart),
                    )
                }
                if (user != null && keyChangePending) {
                    Text(
                        text = stringResource(Res.string.profile_keyChangeUnfinished),
                        style = GtParagraph.of(MaterialTheme.typography.bodySmall),
                        color = scheme.error,
                        modifier = Modifier.padding(start = ProfileRowTextStart),
                    )
                    Text(
                        text = stringResource(Res.string.profile_keyChangeRetry),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.tertiary,
                        modifier = Modifier
                            .padding(start = ProfileRowTextStart)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                enabled = !regenerating,
                            ) {
                                if (!regenerating) {
                                    scope.launch {
                                        regenerating = true
                                        try {
                                            applyKeyChange(session.finishKeyChange())
                                        } catch (cancellation: CancellationException) {
                                            throw cancellation
                                        } catch (e: ApiError) {
                                            errorText = e.message
                                        } finally {
                                            regenerating = false
                                        }
                                    }
                                }
                            }
                            .padding(vertical = Spacing.xxs),
                    )
                }
                if (keyVisible && user != null && storedKey == StoredRecoveryKey.Missing) {
                    Text(
                        text = stringResource(Res.string.session_keyNotFoundTitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                        modifier = Modifier.padding(start = ProfileRowTextStart),
                    )
                }
                if (keyVisible && user != null && storedKey is StoredRecoveryKey.Present) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(scheme.surfaceVariant, RoundedCornerShape(Radii.md))
                            .borderHairline(scheme.outline, RoundedCornerShape(Radii.md))
                            .padding(Spacing.sm),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = storedKey.key,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = scheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        GtIconButton(
                            onClick = {
                                Clipboard.copy(storedKey.key)
                                // RN impactAsync(Light) в handleCopyKey (profile.tsx:156).
                                Haptics.light()
                                copied = true
                                scope.launch {
                                    delay(2000)
                                    copied = false
                                }
                            },
                            contentDescription = stringResource(Res.string.handoffModal_copy),
                        ) {
                            if (copied) {
                                GtCheckMark(tint = GreenThumbColors.success, modifier = Modifier.size(Spacing.lg))
                            } else {
                                GtCopyMark(tint = scheme.onSurface, modifier = Modifier.size(Spacing.lg))
                            }
                        }
                    }
                }
                val newKey = unconfirmedKey
                if (keyVisible && user != null && newKey != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(scheme.surfaceVariant, RoundedCornerShape(Radii.md))
                            .borderHairline(scheme.outline, RoundedCornerShape(Radii.md))
                            .padding(Spacing.sm),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "$newKeyLabel $newKey",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = scheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        // Same copy path as the current key (Android marks the clip sensitive).
                        GtIconButton(
                            onClick = {
                                Clipboard.copy(newKey)
                                Haptics.light()
                                newKeyCopied = true
                                scope.launch {
                                    delay(2000)
                                    newKeyCopied = false
                                }
                            },
                            contentDescription = stringResource(Res.string.handoffModal_copy),
                            modifier = Modifier.testTag("profile_copyNewKey"),
                        ) {
                            if (newKeyCopied) {
                                GtCheckMark(
                                    tint = GreenThumbColors.success,
                                    modifier = Modifier.size(Spacing.lg).testTag("profile_newKeyCopied"),
                                )
                            } else {
                                GtCopyMark(tint = scheme.onSurface, modifier = Modifier.size(Spacing.lg))
                            }
                        }
                    }
                }
                ProfileRow(
                    label = if (regenerating) stringResource(Res.string.profile_generating)
                    else stringResource(Res.string.profile_generateNewKey),
                    icon = { GtRefreshMark(tint = scheme.secondary, modifier = it) },
                    chevron = true,
                    enabled = !regenerating,
                    onClick = { if (!regenerating) showRegenerateConfirm = true },
                )
                if (user != null) {
                    ProfileRow(
                        label = stringResource(Res.string.profile_showKeyQr),
                        icon = { GtKeyMark(tint = scheme.secondary, modifier = it) },
                        chevron = true,
                        tag = "profile_showKeyQr",
                        onClick = { onShowKeyQr() },
                    )
                    // No offer while a change is unproven: a password-manager entry must not trade a
                    // working key for one the server may not accept.
                    if (storedKey is StoredRecoveryKey.Present && storedKey.confirmed && !keyChangePending && unconfirmedKey == null) {
                        SaveKeyToPasswordManager(
                            modifier = Modifier.padding(start = ProfileRowTextStart),
                            saver = vaultSaver,
                            userId = user.id,
                            recoveryKey = storedKey.key,
                            isNewKey = keyIsNew,
                        )
                    }
                }
            }
        }

        // Streaks and achievements (architecture §5.8; RN has none).
        if (onOpenProgress != null) {
            SectionCard {
                ProfileRow(
                    label = stringResource(Res.string.progress_entry),
                    icon = { GtLeafMark(tint = scheme.secondary, modifier = it) },
                    chevron = true,
                    tag = "profile_progress",
                    onClick = { onOpenProgress() },
                )
            }
        }

        // «Данные»: экспорт и импорт файла (architecture §5, §9 Q7). Работает и без сети на входе:
        // экран экспорта сам скажет, что нужен интернет.
        if (onExportData != null || onImportData != null) {
            SectionCard {
                Text(
                    text = stringResource(Res.string.profile_dataTitle),
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = Spacing.xs),
                )
                if (onExportData != null) {
                    ProfileRow(
                        label = stringResource(Res.string.profile_dataExport),
                        icon = { GtSendMark(tint = scheme.secondary, modifier = it) },
                        chevron = true,
                        tag = ProfileDataTags.EXPORT,
                        onClick = { showExportWarning = true },
                    )
                }
                if (onExportData != null && onImportData != null) RowDivider()
                if (onImportData != null) {
                    ProfileRow(
                        label = stringResource(Res.string.profile_dataImport),
                        icon = { GtJournalMark(tint = scheme.secondary, modifier = it) },
                        chevron = true,
                        tag = ProfileDataTags.IMPORT,
                        onClick = { onImportData() },
                    )
                }
            }
        }

        // Сезонный полив (architecture §5.6; в RN нет).
        SectionCard {
            SeasonModeSection(session = session)
        }

        // About & Privacy (RN SectionCard 4).
        SectionCard {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                ProfileRow(
                    label = stringResource(Res.string.privacy_aboutTitle),
                    icon = { GtLockMark(tint = scheme.secondary, modifier = it) },
                )
                Text(
                    text = stringResource(Res.string.privacy_aboutBody),
                    style = GtParagraph.of(MaterialTheme.typography.bodySmall),
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = ProfileRowTextStart),
                )
            }
        }

        // Help (0.9.1): «First steps» again, and feedback by mail (replaces «Found a bug?»).
        SectionCard {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                val userId = user?.id
                // This screen's own reminder status (server on open, then the toggle) is fresher than the card's;
                // when the server could not answer (offline), the card's fact stands.
                val rowFacts = firstSteps?.let { if (pushStatusKnown) it.copy(remindersOn = pushEnabled) else it }
                if (userId != null && (rowFacts == null || firstStepsRowShown(rowFacts))) {
                    ProfileRow(
                        label = stringResource(Res.string.profile_showFirstSteps),
                        supporting = stringResource(Res.string.profile_showFirstStepsBody),
                        icon = { GtStepsMark(tint = scheme.secondary, modifier = it) },
                        chevron = true,
                        tag = ProfileHelpTags.SHOW_FIRST_STEPS,
                        onClick = {
                            scope.launch {
                                val flags = FirstStepsFlags.decode(settings.observeFirstSteps(userId).first())
                                settings.setFirstSteps(userId, flags.showAgain().encode())
                                Haptics.light()
                                onShowFirstSteps()
                            }
                        },
                    )
                    RowDivider()
                }
                ProfileRow(
                    label = stringResource(Res.string.profile_sendFeedback),
                    supporting = stringResource(Res.string.profile_sendFeedbackBody),
                    icon = { GtSendMark(tint = scheme.secondary, modifier = it) },
                    chevron = true,
                    tag = ProfileHelpTags.SEND_FEEDBACK,
                    onClick = { OpenUrl.open(feedbackMailto(AppVersion.name)) },
                )
                Text(
                    text = SUPPORT_EMAIL,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.tertiary,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier
                        .padding(start = ProfileRowTextStart)
                        .heightIn(min = Sizes.touch)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                        ) { OpenUrl.open("mailto:$SUPPORT_EMAIL") }
                        .wrapContentHeight(Alignment.CenterVertically),
                )
            }
        }

        // Выход (RN SectionCard 5).
        SectionCard {
            ProfileRow(
                label = stringResource(Res.string.profile_signOut),
                icon = { GtSignOutMark(tint = scheme.error, modifier = it) },
                labelColor = scheme.error,
                enabled = !signingOut,
                onClick = { if (!signingOut) showSignOutConfirm = true },
            )
        }

        // Удаление аккаунта (Stage 12 п.4, Play-требование; в RN нет —
        // email-путь docs/account-deletion.html). Отдельная карточка:
        // необратимое действие не смешивается с обратимым выходом.
        SectionCard {
            ProfileRow(
                label = stringResource(Res.string.profile_deleteAccount),
                icon = { GtTrashMark(tint = scheme.error, modifier = it) },
                labelColor = scheme.error,
                onClick = { onDeleteAccount() },
            )
        }

        Spacer(modifier = Modifier.height(Spacing.xs))
        Text(
            text = "GreenThumb v" + AppVersion.name,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    // ------------------------------------------------------------------
    // Пикер времени (RN Modal 1: 24 целых часа, чекмарк на текущем,
    // выбор закрывает и PATCH-ит; no-op на тот же час).
    // ------------------------------------------------------------------

    if (showTimePicker) {
        NotificationHourPicker(
            currentHour = currentHour,
            onPick = pick@{ newTime ->
                if (savingTime) return@pick
                showTimePicker = false
                if (newTime == currentTimeLabel) return@pick
                scope.launch {
                    savingTime = true
                    try {
                        session.updateNotificationTime(newTime)
                        // RN notificationAsync(Success)
                        // (profile.tsx:143).
                        Haptics.success()
                        success = SuccessEvent.TimeSaved
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (e: ApiError) {
                        errorText = e.message
                    } finally {
                        savingTime = false
                    }
                }
            },
            onDismiss = { showTimePicker = false },
        )
    }

    // ------------------------------------------------------------------
    // Пикер языка (RN Modal 2: поставляемые языки, чекмарк, немедленное применение).
    // ------------------------------------------------------------------

    if (showLanguagePicker) {
        GtModal(onDismissRequest = { showLanguagePicker = false }) {
            Column(modifier = Modifier.padding(Spacing.xxl), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(
                    text = stringResource(Res.string.profile_chooseLanguage),
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
                PickerOptions(tag = ProfilePickerTags.LANGUAGE_OPTIONS) {
                    if (canChooseSystemAppLanguage) {
                        OptionRow(
                            label = stringResource(Res.string.profile_themeAuto),
                            selected = languagePreference == null,
                            onClick = {
                                showLanguagePicker = false
                                Haptics.light()
                                scope.launch { chooseAppLanguage(settings, null) }
                            },
                        )
                    }
                    // Только языки с переводом в сборке (AppLanguage.shipped = locales_config.xml).
                    AppLanguage.shipped.forEach { language ->
                        val label = language.nativeName
                        val selected = if (canChooseSystemAppLanguage) languagePreference == language else shownLanguage == language
                        OptionRow(
                            label = label,
                            selected = selected,
                            onClick = {
                                showLanguagePicker = false
                                // RN impactAsync(Light) в handleSelectLanguage (profile.tsx:210).
                                Haptics.light()
                                scope.launch { chooseAppLanguage(settings, language) }
                            },
                        )
                    }
                }
                PickerCancelRow(tag = ProfilePickerTags.LANGUAGE_CANCEL) { showLanguagePicker = false }
            }
        }
    }

    // ------------------------------------------------------------------
    // Пикер темы (RN Modal 3: auto/light/dark, чекмарк).
    // ------------------------------------------------------------------

    if (showThemePicker) {
        GtModal(onDismissRequest = { showThemePicker = false }) {
            Column(modifier = Modifier.padding(Spacing.xxl), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(
                    text = stringResource(Res.string.profile_chooseTheme),
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
                val resolvedTheme = themePreference ?: ThemePreference.Auto
                val themeOptions: List<Triple<ThemePreference, String, @Composable () -> Unit>> =
                    listOf(
                        Triple(
                            ThemePreference.Auto,
                            stringResource(Res.string.profile_themeAuto),
                            { GtContrastMark(tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(Spacing.xl)) },
                        ),
                        Triple(
                            ThemePreference.Light,
                            stringResource(Res.string.profile_themeLight),
                            { GtSunMark(tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(Spacing.xl)) },
                        ),
                        Triple(
                            ThemePreference.Dark,
                            stringResource(Res.string.profile_themeDark),
                            { GtMoonMark(tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(Spacing.xl)) },
                        ),
                    )
                PickerOptions(tag = ProfilePickerTags.THEME_OPTIONS) {
                    themeOptions.forEach { (preference, label, icon) ->
                        OptionRow(
                            label = label,
                            selected = resolvedTheme == preference,
                            leadingIcon = icon,
                            onClick = {
                                showThemePicker = false
                                // RN impactAsync(Light) в handleSelectTheme (profile.tsx:224).
                                Haptics.light()
                                scope.launch { settings.setTheme(preference) }
                            },
                        )
                    }
                }
                PickerCancelRow(tag = ProfilePickerTags.THEME_CANCEL) { showThemePicker = false }
            }
        }
    }

    // ------------------------------------------------------------------
    // Диалоги (RN showAlert): регенерация, выход, ошибки/успех.
    // ------------------------------------------------------------------

    if (showRegenerateConfirm) {
        GtAlertDialog(
            title = generateTitle,
            message = regenerateWarning,
            buttons = listOf(
                GtAlertButton(text = cancelText, style = GtAlertButtonStyle.Cancel),
                GtAlertButton(
                    text = generateTitle,
                    style = GtAlertButtonStyle.Destructive,
                    onClick = {
                        scope.launch {
                            regenerating = true
                            try {
                                applyKeyChange(session.regenerateRecoveryKey())
                            } catch (cancellation: CancellationException) {
                                throw cancellation
                            } catch (e: MissingRecoveryKeyException) {
                                // Nothing changed on the phone; the session is alive, so retry now.
                                errorText = regenerateNoKeyText
                            } catch (e: ApiError) {
                                // A lost answer may hide a committed new key: regenerate again
                                // while the session cookie still works.
                                errorText = if (e is ApiError.Network || e is ApiError.Timeout) {
                                    regenerateUncertainText
                                } else {
                                    e.message
                                }
                            } finally {
                                regenerating = false
                            }
                        }
                    },
                ),
            ),
            onDismissRequest = { showRegenerateConfirm = false },
        )
    }

    if (showSignOutConfirm) {
        GtAlertDialog(
            title = signOutTitle,
            message = signOutWarning,
            buttons = listOf(
                GtAlertButton(text = cancelText, style = GtAlertButtonStyle.Cancel),
                GtAlertButton(
                    text = signOutText,
                    style = GtAlertButtonStyle.Destructive,
                    onClick = {
                        signingOut = true
                        scope.launch {
                            // An unfinished key change first: finish it, or ask to save the key.
                            when (val check = session.prepareSignOut()) {
                                SignOutCheck.Clear -> session.signOut()
                                is SignOutCheck.Finished -> {
                                    signingOut = false
                                    applyKeyChange(KeyRotation.Done(check.user))
                                }
                                is SignOutCheck.SaveKeyFirst -> {
                                    signingOut = false
                                    saveKeyBeforeSignOut = check
                                }
                                SignOutCheck.Uncertain -> {
                                    signingOut = false
                                    signOutUncertain = true
                                }
                            }
                        }
                    },
                ),
            ),
            onDismissRequest = { showSignOutConfirm = false },
        )
    }

    // Предупреждение до любого запроса и файла: файл не зашифрован, ключа в нём нет.
    if (showExportWarning && onExportData != null) {
        var confirmed by remember { mutableStateOf(false) }
        GtAlertDialog(
            title = stringResource(Res.string.data_exportWarningTitle),
            message = stringResource(Res.string.data_exportWarningMessage),
            buttons = listOf(
                GtAlertButton(text = cancelText, style = GtAlertButtonStyle.Cancel),
                GtAlertButton(
                    text = stringResource(Res.string.data_exportContinue),
                    onClick = {
                        if (!confirmed) {
                            confirmed = true
                            onExportData()
                        }
                    },
                ),
            ),
            onDismissRequest = { showExportWarning = false },
        )
    }

    if (signOutUncertain) {
        GtAlertDialog(
            title = signOutTitle,
            message = regenerateUncertainText,
            buttons = listOf(
                GtAlertButton(text = cancelText, style = GtAlertButtonStyle.Cancel),
                GtAlertButton(
                    text = signOutAnywayText,
                    style = GtAlertButtonStyle.Destructive,
                    onClick = {
                        signingOut = true
                        scope.launch { session.signOut() }
                    },
                ),
            ),
            onDismissRequest = { signOutUncertain = false },
        )
    }

    saveKeyBeforeSignOut?.let { check ->
        GtAlertDialog(
            title = signOutTitle,
            message = signOutSaveKeyFirstText + "\n\n" + currentKeyLabel + " " + check.key +
                (check.newKey?.let { "\n" + newKeyLabel + " " + it } ?: ""),
            buttons = listOf(
                GtAlertButton(text = cancelText, style = GtAlertButtonStyle.Cancel),
                GtAlertButton(
                    text = signOutAnywayText,
                    style = GtAlertButtonStyle.Destructive,
                    onClick = {
                        signingOut = true
                        scope.launch { session.signOut() }
                    },
                ),
            ),
            onDismissRequest = { saveKeyBeforeSignOut = null },
        )
    }

    if (errorText != null) {
        GtAlertDialog(
            title = errorTitle,
            message = errorText,
            buttons = listOf(GtAlertButton(text = "OK")),
            onDismissRequest = { errorText = null },
        )
    }

    // Успех-модалки (RN showAlert(Settings saved, …) / notificationsEnabled /
    // testSent / keyRegenerated): одна за раз (RN алерты не стакаются).
    when (success) {
        SuccessEvent.TimeSaved ->
            SuccessDialog(title = settingsSavedTitle, message = timeUpdatedText) { success = null }
        SuccessEvent.KeyRegenerated ->
            SuccessDialog(title = keyRegeneratedTitle, message = keyRegeneratedHint) { success = null }
        SuccessEvent.TestSent ->
            SuccessDialog(title = testSentTitle, message = testSentHint) { success = null }
        SuccessEvent.NotificationsEnabled ->
            SuccessDialog(title = notificationsEnabledTitle, message = notificationsEnabledHint) { success = null }
        SuccessEvent.NotificationsDisabled ->
            SuccessDialog(title = notificationsDisabledTitle, message = notificationsDisabledHint) { success = null }
        null -> Unit
    }
}

/** Событие успеха (RN showAlert без ошибки): одна модалка за раз. */
private enum class SuccessEvent {
    TimeSaved,
    KeyRegenerated,
    TestSent,
    NotificationsEnabled,
    NotificationsDisabled,
}

@Composable
private fun SuccessDialog(title: String, message: String, onDismiss: () -> Unit) {
    GtAlertDialog(
        title = title,
        message = message,
        buttons = listOf(GtAlertButton(text = "OK")),
        onDismissRequest = onDismiss,
    )
}

// ---------------------------------------------------------------------------
// Секции-обёртки (RN SectionCard / Row / Divider — локальные, 1:1)
// ---------------------------------------------------------------------------

/** Test tags of the unified Profile rows. */
internal object ProfileRowTags {
    const val ROW = "profile_row"
    const val ICON = "profile_row_icon"
    const val LABEL = "profile_row_label"

    /** Note under the notification rows where notifications are local only (iOS). */
    const val IOS_PUSH_NOTE = "profile_iosPushNote"
}

/** Тестовые теги строк раздела «Данные». */
public object ProfileDataTags {
    public const val EXPORT: String = "profile_data_export"
    public const val IMPORT: String = "profile_data_import"
}

/** Карточка секции: surface + cardBorder, радиус RN 14 → [Radii.lg] (12). */
@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(Radii.lg)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(scheme.surface, shape)
            .borderHairline(greenThumbExtendedColors().cardBorder, shape)
            .padding(Spacing.lg),
    ) {
        content()
    }
    Spacer(modifier = Modifier.height(Spacing.sm))
}

/** Start of row text in a Profile card: the 24 dp icon slot plus the 16 dp gap. */
internal val ProfileRowTextStart: Dp = Sizes.iconSlot + Spacing.lg

/**
 * One Profile row (M19): 24 dp icon slot, 16 dp gap, label in bodyLarge, optional supporting line,
 * value, trailing slot and a right chevron; at least 48 dp tall. Every card uses it, so icons and
 * labels keep one start line each. [icon] receives the slot-filling modifier; null leaves the slot empty.
 */
@Composable
private fun ProfileRow(
    label: String,
    modifier: Modifier = Modifier,
    icon: (@Composable (Modifier) -> Unit)? = null,
    labelColor: Color = MaterialTheme.colorScheme.onSurface,
    labelWeight: FontWeight? = null,
    supporting: String? = null,
    value: String? = null,
    chevron: Boolean = false,
    tag: String = ProfileRowTags.ROW,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.touch)
            .then(
                if (onClick == null) {
                    Modifier
                } else {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        enabled = enabled,
                    ) { onClick() }
                },
            )
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        Box(modifier = Modifier.size(Sizes.iconSlot).testTag(ProfileRowTags.ICON)) {
            icon?.invoke(Modifier.fillMaxSize())
        }
        Column(modifier = Modifier.weight(1f).padding(vertical = Spacing.xxs)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = labelWeight,
                color = labelColor,
                modifier = Modifier.testTag(ProfileRowTags.LABEL),
            )
            if (supporting != null) {
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        if (value != null) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        trailing?.invoke()
        if (chevron) {
            GtChevronMark(
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(Spacing.xl),
                direction = GtChevronDirection.Right,
            )
        }
    }
}

/** Разделитель строк карточки: начинается под текстом строки. */
@Composable
private fun RowDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outline,
        modifier = Modifier.padding(start = ProfileRowTextStart),
    )
}
/** Вертикальная линия между блоками privacy (RN height 1 full width). */
@Composable
private fun HorizontalHairline() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(Spacing.xxs / 4)
            .background(MaterialTheme.colorScheme.outline),
    )
}

/**
 * Picker of the daily reminder hour (RN Modal 1: 24 whole hours, a mark on the current one); a pick
 * closes it. Profile and the dashboard «First steps» card share it.
 */
@Composable
internal fun NotificationHourPicker(currentHour: Int, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    // Top and height of the selected row in the list, once laid out.
    var selectedRow by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    // Opens with the selected hour in the middle; from 00:00 a new user could pick a night hour by accident.
    LaunchedEffect(selectedRow, scroll.viewportSize) {
        val (top, height) = selectedRow ?: return@LaunchedEffect
        if (scroll.viewportSize == 0) return@LaunchedEffect
        scroll.scrollTo((top + height / 2 - scroll.viewportSize / 2).coerceAtLeast(0))
    }
    GtModal(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(Spacing.xxl)) {
            Text(
                text = stringResource(Res.string.profile_notificationTime),
                style = MaterialTheme.typography.titleLarge,
                color = scheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(Spacing.sm))
            // RN: ScrollView внутри maxHeight: '70%' экрана — 24 опции
            // не помещаются в окно целиком.
            // weight: на низком окне список уступает место заголовку и Cancel, а не сжимает их.
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .heightIn(max = TimePickerListHeight)
                    .verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                (0..23).forEach { hour ->
                    val label = hourLabel(hour)
                    val selected = hour == currentHour
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (selected) scheme.primaryContainer else scheme.surfaceVariant,
                                RoundedCornerShape(Radii.md),
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                            ) {
                                onPick(hourLabel(hour))
                            }
                            // RN accessibilityState={{selected}} (пикер
                            // времени app/(tabs)/profile.tsx:578).
                            .semantics { this.selected = selected }
                            .then(
                                if (selected) {
                                    Modifier.onGloballyPositioned { selectedRow = it.positionInParent().y.toInt() to it.size.height }
                                } else {
                                    Modifier
                                },
                            )
                            .padding(Spacing.md + Spacing.xxs),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = scheme.onSurface,
                        )
                        if (selected) {
                            GtCheckMark(tint = scheme.secondary, modifier = Modifier.size(Spacing.xl))
                        }
                    }
                }
            }
            PickerCancelRow(tag = ProfilePickerTags.TIME_CANCEL) { onDismiss() }
        }
    }
}

// ---------------------------------------------------------------------------
// Пикеры-опции (общая строка опции с чекмарком — RN Pressable + checkmark-circle)
// ---------------------------------------------------------------------------

/** Test tags of the Help card rows. */
internal object ProfileHelpTags {
    const val SHOW_FIRST_STEPS = "profile_showFirstSteps"
    const val SEND_FEEDBACK = "profile_sendFeedback"
}

/**
 * Feedback mail: the support address and «GreenThumb <version> feedback» as the subject. Nothing about the user
 * goes into it; the mail app adds only what the user types.
 */
internal fun feedbackMailto(version: String): String {
    val subject = "GreenThumb $version feedback".encodeMailtoPart()
    return "mailto:$SUPPORT_EMAIL?subject=$subject"
}

/** RFC 6068: everything outside the unreserved set is percent-encoded (UTF-8). */
private fun String.encodeMailtoPart(): String = buildString {
    for (byte in this@encodeMailtoPart.encodeToByteArray()) {
        val c = byte.toInt().toChar()
        if (c.isLetterOrDigit() && c.code < 128 || c in "-._~") {
            append(c)
        } else {
            append('%')
            append(HEX[(byte.toInt() shr 4) and 0xF])
            append(HEX[byte.toInt() and 0xF])
        }
    }
}

private const val HEX = "0123456789ABCDEF"

/** Test tags of the iOS-only Cancel rows of the Profile pickers. */
internal object ProfilePickerTags {
    const val TIME_CANCEL = "profile_timePicker_cancel"
    const val LANGUAGE_CANCEL = "profile_languagePicker_cancel"
    const val THEME_CANCEL = "profile_themePicker_cancel"
    const val LANGUAGE_OPTIONS = "profile_languagePicker_options"
    const val THEME_OPTIONS = "profile_themePicker_options"
}

/**
 * Cancel row of a picker, shown only where the platform has no system Back
 * ([platformNeedsVisibleBack]): closes the picker and keeps the current value.
 */
@Composable
private fun PickerCancelRow(tag: String, onClick: () -> Unit) {
    if (!platformNeedsVisibleBack) return
    Text(
        text = stringResource(Res.string.profile_pickerCancel),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Spacing.xxl * 2)
            .clickable(role = Role.Button, onClick = onClick)
            .wrapContentHeight()
            .testTag(tag),
    )
}

/**
 * Опции пикера между заголовком и Cancel. Когда они не помещаются в окно диалога (малый экран,
 * крупный шрифт, больше языков), список прокручивается, а не сжимает последние строки до нуля;
 * когда помещаются — выглядит как раньше.
 */
@Composable
private fun ColumnScope.PickerOptions(tag: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState())
            .testTag(tag),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        content = content,
    )
}

/** Строка опции пикера: лейбл (или иконка+лейбл) + чекмарк на выбранной. */
@Composable
private fun OptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (selected) scheme.primaryContainer else scheme.surfaceVariant,
                RoundedCornerShape(Radii.md),
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
            ) { onClick() }
            // RN accessibilityState={{selected}} (пикеры профиля): чекмарк
            // читается ассистивными поверхностями как состояние выбора.
            .semantics { this.selected = selected }
            .padding(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        if (leadingIcon != null) {
            leadingIcon()
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = scheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            GtCheckMark(tint = scheme.secondary, modifier = Modifier.size(Spacing.xl))
        }
    }
}

/** Метка часа `HH:00` (пикер только целых часов, RN-хелпер saveNotificationHour). */
internal fun hourLabel(hour: Int): String {
    val safe = hour.coerceIn(0, 23)
    return (if (safe < 10) "0" else "") + safe + ":00"
}
