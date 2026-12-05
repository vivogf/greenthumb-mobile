package site.xmpp.greenthumb.core.storage

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import site.xmpp.greenthumb.core.network.UserDto

private val appLanguageMirrorBaselineKey = stringPreferencesKey("app_language_mirror_baseline")

/**
 * Кроссплатформенное хранилище настроек поверх androidx.datastore-preferences
 * 1.2.1 — architecture.md §6, VAL-STOR-002.
 *
 * Содержимое:
 * - язык интерфейса ([AppLanguage]) — рантайм-переключение в Stage 6;
 * - режим сетки дашборда ([LayoutMode]) — персист выбора из RN Phase 3;
 * - тема ([ThemePreference]) — light/dark/auto, Stage 6;
 * - флаг «карусель интро пройдена/пропущена» (RN setHasSeenIntro);
 * - `cached_user` — сериализованный [UserDto] для офлайн-сессии (Stage 3 п.5).
 *
 * cached_user — [UserDto] без `recovery_key`: SessionManager обнуляет ключ
 * перед записью, ключ живёт только в [SecureStore]. Файлы старых сборок ещё
 * могут хранить plaintext-ключ в cached_user — SessionManager.startup стирает
 * его один раз. Не эквивалент RN AsyncStorage: в RN объект User живёт только
 * в React state, AsyncStorage хранит язык, тему, сетку и интро. Автологин
 * читает ключ из [SecureStore], а cached_user нужен офлайн-старту.
 * На Android файл `greenthumb_settings.preferences_pb` исключён из Auto Backup,
 * cloud-backup и device-transfer вместе с SecureStore-файлом (решение
 * пользователя 2026-09-25, VAL-STOR-003). Правила чистки при выходе —
 * [clearCachedUser] (SessionManager.signOut, VAL-DATA-008).
 *
 * Старый RN AsyncStorage напрямую НЕ читается (на Android это SQLite
 * `RKStorage`) — старые значения приезжают только через handoff-файл
 * Stage 0 ([applyLegacyHandoffValues] вызывается фичей kmp-legacy-handoff).
 *
 * Контракт:
 * - геттеры возвращают null при отсутствии ключа (дефолт решает UI-слой,
 *   как в RN: language = системный/en, theme = auto, layout = list);
 * - Flow — null при отсутствии; обновления без перезапуска (реактивность);
 * - [applyLegacyHandoffValues] — единственная запись, отличная от явных
 *   user-действий: перезаписывает только ПЕРЕДАННЫЕ значения (null = «в RN
 *   не задано» → не трогать); intro_seen=false существующий флаг не
 *   даунгрейдит (уже увиденное интро не переигрывается);
 * - [clearCachedUser] стирает только cached_user (signOut-семантика
 *   VAL-DATA-008: язык/тема/сетка/интро НЕ тронуты);
 * - порча файла → пустое хранилище (ReplaceFileCorruptionHandler), не крэш.
 *
 * DataStore: один активный инстанс на файл на процесс (семафора
 * datastore-core 1.2.1) — actual'ы создают один инстанс в объекте.
 *
 * Платформенные actual'ы:
 * - jvmMain: ~/.greenthumb/settings.preferences_pb (desktop-харнесс; Android
 *   backup-правила к нему не относятся);
 * - androidMain: filesDir/greenthumb_settings.preferences_pb (domain "file").
 *   Файл исключён из Auto Backup, cloud-backup и device-transfer: старые
 *   сборки писали в cached_user plaintext recovery_key, а cached_user —
 *   данные аккаунта. На устройстве файл остаётся и переживает рестарт процесса;
 * - iosMain: Application Support/settings/greenthumb_settings.preferences_pb,
 *   файл и каталог исключены из iCloud-бэкапа (NSURLIsExcludedFromBackupKey).
 */
public expect class AppSettings(appContext: Any) : AppPreferencesStore {
    /** Поставляемый язык интерфейса или null (не задан либо сохранено скрытое/неизвестное значение). */
    override suspend fun getLanguage(): AppLanguage?

    override suspend fun setLanguage(language: AppLanguage)

    override suspend fun clearLanguage()

    /** Режим отображения дашборда или null (не задан; RN-дефолт list). */
    override suspend fun getLayoutMode(): LayoutMode?

    override suspend fun setLayoutMode(mode: LayoutMode)

    /** Выбор темы или null (не задан; RN-дефолт auto). */
    override suspend fun getTheme(): ThemePreference?

    override suspend fun setTheme(theme: ThemePreference)

    /** True, если карусель интро пройдена или пропущена. */
    override suspend fun isIntroSeen(): Boolean

    /** Идемпотентная фиксация флага интро (RN setHasSeenIntro). */
    override suspend fun setIntroSeen()

    /** Последний известный пользователь (офлайн-сессия) или null. */
    override suspend fun getCachedUser(): UserDto?

    override suspend fun setCachedUser(user: UserDto)

    /** Сброс cached_user (выход из аккаунта); предпочтения не тронуты. */
    override suspend fun clearCachedUser()

    override suspend fun isSessionEnded(): Boolean

    override suspend fun setSessionEnded(ended: Boolean)

    /** Отметка решения по подсказке полива для user + plant или null. */
    override suspend fun getWateringSuggestionMark(userId: String, plantId: String): String?

    override suspend fun setWateringSuggestionMark(userId: String, plantId: String, mark: String)

    override fun observeFirstSteps(userId: String): Flow<String?>

    override suspend fun setFirstSteps(userId: String, value: String)

    override suspend fun getPushLanguageSent(userId: String): String?

    override suspend fun setPushLanguageSent(userId: String, language: String)

    override suspend fun pushLanguageSyncedUsers(): Set<String>

    override suspend fun getMirroredAppLanguage(): String?

    override suspend fun setMirroredAppLanguage(tag: String?)

    /** Реактивное чтение (null = не задано) — без перезапуска процесса. */
    override val language: Flow<AppLanguage?>
    override val layoutMode: Flow<LayoutMode?>
    override val theme: Flow<ThemePreference?>
    override val introSeen: Flow<Boolean>
    override val cachedUser: Flow<UserDto?>

    /**
     * Применение значений из handoff-файла Stage 0 (kmp-legacy-handoff):
     * перезаписывает только переданные значения; null не трогает ничего.
     */
    override suspend fun applyLegacyHandoffValues(
        language: AppLanguage?,
        theme: ThemePreference?,
        layoutMode: LayoutMode?,
        introSeen: Boolean?,
    )
}

/**
 * Имена ключей AppSettings (значения — из RN lib/constants.ts, переносятся
 * 1:1; это единая документированная конвенция имён — аналог lib/constants.ts).
 * Уникальность в рамках одного DataStore-файла обеспечена префиксом.
 */
public object AppSettingsKeys {
    /** Язык интерфейса (LANGUAGE_STORE_KEY в RN). */
    public const val LANGUAGE: String = "greenthumb_language"

    /** Режим отображения дашборда (LAYOUT_MODE_STORE_KEY в RN). */
    public const val LAYOUT_MODE: String = "greenthumb_layout_mode"

    /** Выбор темы (THEME_STORE_KEY в RN). */
    public const val THEME: String = "greenthumb_theme"

    /** Флаг «интро пройдено» (INTRO_SEEN_STORE_KEY в RN, значение "1"). */
    public const val INTRO_SEEN: String = "greenthumb_intro_seen"

    /** Кэш последнего известного пользователя (новый ключ, Stage 3 п.5). */
    public const val CACHED_USER: String = "cached_user"

    /**
     * Отметка «сессия завершена в KMP» (выход, удаление, 401 по ключу), значение "1".
     * Не INTRO_SEEN: тот флаг ставит и handoff из Expo.
     */
    public const val SESSION_ENDED: String = "session_ended"

    /** Префикс ключа языка последней сверки подписки на пуши (PushLanguageFollower), за ним — id пользователя. */
    public const val PUSH_LANGUAGE_SENT_PREFIX: String = "push_language_sent:"

    /** Язык последней сверки подписки на пуши пользователя [userId] на этом устройстве. */
    public fun pushLanguageSent(userId: String): String = PUSH_LANGUAGE_SENT_PREFIX + userId

    /** Последний язык, записанный приложением в системный выбор языка приложения (LocaleManager). */
    public const val MIRRORED_APP_LANGUAGE: String = "app_language_mirrored"

    /** Отметка решения по подсказке полива одного растения одного пользователя. */
    public fun wateringSuggestionMark(userId: String, plantId: String): String =
        "watering_suggestion_mark:$userId:$plantId"

    /** State of the dashboard «First steps» card of one user. */
    public fun firstSteps(userId: String): String = "first_steps:$userId"
}

/**
 * Язык интерфейса. [wire] — код BCP-47: значение `greenthumb_language`, поле `language` подписки пушей и
 * диагностики, `lang` распознавания. Старые сохранённые значения 0.8.2 (`en`, `ru`) читаются как прежде.
 * [nativeName] — подпись в пикере на самом языке (не переводится на язык UI).
 */
public enum class AppLanguage(public val wire: String, public val nativeName: String) {
    En("en", "English"),
    Ru("ru", "Русский"),
    Es("es", "Español"),
    PtBr("pt-BR", "Português (Brasil)"),
    De("de", "Deutsch"),
    Fr("fr", "Français"),
    It("it", "Italiano"),
    Tr("tr", "Türkçe"),
    Pl("pl", "Polski"),
    Uk("uk", "Українська"),
    Id("id", "Bahasa Indonesia"),
    Ja("ja", "日本語"),
    Ko("ko", "한국어"),
    ZhHans("zh-Hans", "简体中文"),
    Hi("hi", "हिन्दी"),
    Ar("ar", "العربية");

    /** Справа налево (LocalLayoutDirection в AppEnvironment). */
    public val isRtl: Boolean get() = this == Ar

    /**
     * Суффиксы папок ресурсов (`values-<суффикс>`, composeResources и androidApp res); у en — основная `values`.
     * pt-BR лежит в `pt` (иначе pt-PT получит английский), zh-Hans — в `zh`, id — в `in` и `id` (одинаковые).
     */
    public val resourceFolders: List<String>
        get() = when (this) {
            En -> emptyList()
            PtBr -> listOf("pt")
            ZhHans -> listOf("zh")
            Id -> listOf("in", "id")
            else -> listOf(wire)
        }

    public companion object {
        /**
         * Языки, у которых есть перевод в сборке. Единственный список: по нему строится пикер профиля, а
         * `androidApp/src/main/res/xml/locales_config.xml` обязан перечислять ровно эти коды
         * (I18nPlumbingTest.localesConfigListsExactlyTheShippedLanguages и kmp/scripts/i18n_check.py). Непереведённый язык не предлагается.
         */
        public val shipped: List<AppLanguage> = listOf(En, Ru, Es, PtBr, De, Fr, It, Tr, Pl, Uk, Id, Ja, Ko, ZhHans, Hi)

        /**
         * Терпимый разбор: регистр и `_` не важны, регион и скрипт отбрасываются (`ru-RU` → ru, `en_US` → en),
         * `pt*` → pt-BR, `zh*` → zh-Hans, устаревший андроидный `in` → id. Неизвестное или пустое — null.
         */
        public fun fromWire(value: String?): AppLanguage? {
            val tag = value?.trim()?.replace('_', '-')?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
            entries.firstOrNull { it.wire.lowercase() == tag }?.let { return it }
            val primary = tag.substringBefore('-')
            if (primary == "in") return Id
            return entries.firstOrNull { it.wire.lowercase().substringBefore('-') == primary }
        }

        /**
         * Терпимый разбор только языков, переведённых в этой сборке. Скрытый код (ar)
         * остаётся в [entries] и [fromWire], но пользовательские пути обязаны идти через этот фильтр.
         */
        public fun shippedFromWire(value: String?): AppLanguage? =
            fromWire(value)?.takeIf { it in shipped }
    }
}

/** Выбор темы; нейминг значений — RN THEME_STORE_KEY (light / dark / auto). */
public enum class ThemePreference(public val wire: String) {
    Auto("auto"),
    Light("light"),
    Dark("dark");

    public companion object {
        /** Из строки провода handoff/AsyncStorage; неизвестное — null. */
        public fun fromWire(value: String?): ThemePreference? =
            entries.firstOrNull { it.wire == value }
    }
}

/**
 * Режим отображения дашборда; нейминг значений — RN Phase 3
 * (LAYOUT_MODE_STORE_KEY: list / card / grid).
 */
public enum class LayoutMode(public val wire: String) {
    List("list"),
    Card("card"),
    Grid("grid");

    public companion object {
        /** Из строки провода handoff/AsyncStorage; неизвестное — null. */
        public fun fromWire(value: String?): LayoutMode? =
            entries.firstOrNull { it.wire == value }
    }
}

/**
 * Платформенно-нейтральное ядро [AppSettings]: чтение/запись ключей,
 * конверсия wire-строк, cached_user-сериализация, handoff-применение.
 * Значения лежат plaintext (в отличие от SecureStore, который шифрует):
 * cached_user хранится без recovery_key (его обнуляет SessionManager); на
 * Android файл всё равно исключён из резервных копий (данные аккаунта,
 * следы ключа из старых сборок). Сериализацию не менять.
 *
 * Actual'ы переопределяют только [createDataStore] (путь к файлу —
 * единственная платформенная разница):
 * - jvmMain: [JvmAppSettingsStorage];
 * - androidMain: [AndroidAppSettingsStorage].
 *
 * Public-класс с инжектируемой логикой — как [AndroidSecureStoreStorage]/
 * [JvmSecureStoreStorage]: платформенные тесты и входные точки создают
 * инстансы с нужным каталогом.
 */
public abstract class PreferencesAppSettingsCore : AppPreferencesStore {
    /** Scope хранилища (IO-диспетчер подставляет actual); cancel в [close]. */
    protected abstract val scope: CoroutineScope

    private val dataStore: DataStore<Preferences> by lazy { createDataStore() }
    private val writeMutex = Mutex()

    /**
     * DataStore-файл хранилища. Вызывается лениво, один раз на инстанс:
     * один активный DataStore на файл на процесс — фактическая
     * ответственность за уникальность пути на actual'е.
     */
    protected abstract fun createDataStore(): DataStore<Preferences>

    /** Освободить хранилище (тестам; DataStore-синглтон на файл снимается). */
    public fun close() {
        scope.cancel()
    }

    // ------------------------------------------------------------------
    // Геттеры / сеттеры
    // ------------------------------------------------------------------

    public override suspend fun getLanguage(): AppLanguage? =
        AppLanguage.shippedFromWire(readString(AppSettingsKeys.LANGUAGE))

    public override suspend fun setLanguage(language: AppLanguage) {
        writeLanguageChoice(language, mirrorBaseline = null)
    }

    public override suspend fun clearLanguage() {
        writeLanguageChoice(null, mirrorBaseline = null)
    }

    public override suspend fun requestAppLanguageMirror(language: AppLanguage?, systemOverride: String?) {
        writeLanguageChoice(language, mirrorBaseline = systemOverride.orEmpty())
    }

    private suspend fun writeLanguageChoice(language: AppLanguage?, mirrorBaseline: String?) {
        val languageKey = stringPreferencesKey(AppSettingsKeys.LANGUAGE)
        dataStore.edit { prefs ->
            if (language == null) prefs.remove(languageKey) else prefs[languageKey] = language.wire
            if (mirrorBaseline == null) prefs.remove(appLanguageMirrorBaselineKey)
            else prefs[appLanguageMirrorBaselineKey] = mirrorBaseline
        }
    }

    public override suspend fun getAppLanguageMirrorBaseline(): String? = dataStore.data.first()[appLanguageMirrorBaselineKey]

    public override suspend fun finishAppLanguageMirror(tag: String?) {
        val languageKey = stringPreferencesKey(AppSettingsKeys.LANGUAGE)
        val mirrorKey = stringPreferencesKey(AppSettingsKeys.MIRRORED_APP_LANGUAGE)
        dataStore.edit { prefs ->
            // Новый выбор мог заменить запрос, пока LocaleManager пересоздавал Activity.
            if (AppLanguage.shippedFromWire(prefs[languageKey])?.wire == tag) {
                if (tag == null) prefs.remove(mirrorKey) else prefs[mirrorKey] = tag
                prefs.remove(appLanguageMirrorBaselineKey)
            }
        }
    }

    public override suspend fun getLayoutMode(): LayoutMode? =
        LayoutMode.fromWire(readString(AppSettingsKeys.LAYOUT_MODE))

    public override suspend fun setLayoutMode(mode: LayoutMode) {
        writeString(AppSettingsKeys.LAYOUT_MODE, mode.wire)
    }

    public override suspend fun getTheme(): ThemePreference? =
        ThemePreference.fromWire(readString(AppSettingsKeys.THEME))

    public override suspend fun setTheme(theme: ThemePreference) {
        writeString(AppSettingsKeys.THEME, theme.wire)
    }

    public override suspend fun isIntroSeen(): Boolean =
        readString(AppSettingsKeys.INTRO_SEEN) == INTRO_SEEN_VALUE

    public override suspend fun setIntroSeen() {
        writeString(AppSettingsKeys.INTRO_SEEN, INTRO_SEEN_VALUE)
    }

    public override suspend fun getCachedUser(): UserDto? =
        readString(AppSettingsKeys.CACHED_USER)?.let { payload ->
            runCatching { settingsJson.decodeFromString(UserDto.serializer(), payload) }
                .getOrNull()
        }

    public override suspend fun setCachedUser(user: UserDto) {
        writeString(AppSettingsKeys.CACHED_USER, settingsJson.encodeToString(UserDto.serializer(), user))
    }

    public override suspend fun clearCachedUser() {
        dataStore.edit { it.remove(stringPreferencesKey(AppSettingsKeys.CACHED_USER)) }
    }

    public override suspend fun isSessionEnded(): Boolean =
        readString(AppSettingsKeys.SESSION_ENDED) == SESSION_ENDED_VALUE

    public override suspend fun setSessionEnded(ended: Boolean) {
        writeMutex.withLock {
            dataStore.edit { prefs ->
                val key = stringPreferencesKey(AppSettingsKeys.SESSION_ENDED)
                if (ended) prefs[key] = SESSION_ENDED_VALUE else prefs.remove(key)
            }
        }
    }

    public override suspend fun getWateringSuggestionMark(userId: String, plantId: String): String? =
        readString(AppSettingsKeys.wateringSuggestionMark(userId, plantId))

    public override suspend fun getPushLanguageSent(userId: String): String? =
        readString(AppSettingsKeys.pushLanguageSent(userId))

    public override suspend fun setPushLanguageSent(userId: String, language: String) {
        writeString(AppSettingsKeys.pushLanguageSent(userId), language)
    }

    public override suspend fun pushLanguageSyncedUsers(): Set<String> =
        dataStore.data.first().asMap().keys.map { it.name }
            .filter { it.startsWith(AppSettingsKeys.PUSH_LANGUAGE_SENT_PREFIX) }
            .map { it.removePrefix(AppSettingsKeys.PUSH_LANGUAGE_SENT_PREFIX) }
            .toSet()

    public override suspend fun getMirroredAppLanguage(): String? = readString(AppSettingsKeys.MIRRORED_APP_LANGUAGE)

    public override suspend fun setMirroredAppLanguage(tag: String?) {
        if (tag == null) removeString(AppSettingsKeys.MIRRORED_APP_LANGUAGE)
        else writeString(AppSettingsKeys.MIRRORED_APP_LANGUAGE, tag)
    }

    public override suspend fun setWateringSuggestionMark(userId: String, plantId: String, mark: String) {
        writeString(AppSettingsKeys.wateringSuggestionMark(userId, plantId), mark)
    }

    public override fun observeFirstSteps(userId: String): Flow<String?> =
        dataStore.data.map { it[stringPreferencesKey(AppSettingsKeys.firstSteps(userId))] }.distinctUntilChanged()

    public override suspend fun setFirstSteps(userId: String, value: String) {
        writeString(AppSettingsKeys.firstSteps(userId), value)
    }

    // ------------------------------------------------------------------
    // Flow (реактивность — обновление значения без перезапуска процесса)
    // by lazy: property-инициализатор базового класса не должен форсировать
    // DataStore при конструировании подкласса (до присвоения его scope).
    // ------------------------------------------------------------------

    public override val language: Flow<AppLanguage?> by lazy {
        dataStore.data.map { AppLanguage.shippedFromWire(it[stringPreferencesKey(AppSettingsKeys.LANGUAGE)]) }
            .distinctUntilChanged()
    }

    public override val layoutMode: Flow<LayoutMode?> by lazy {
        dataStore.data.map { LayoutMode.fromWire(it[stringPreferencesKey(AppSettingsKeys.LAYOUT_MODE)]) }
            .distinctUntilChanged()
    }

    public override val theme: Flow<ThemePreference?> by lazy {
        dataStore.data.map { ThemePreference.fromWire(it[stringPreferencesKey(AppSettingsKeys.THEME)]) }
            .distinctUntilChanged()
    }

    public override val introSeen: Flow<Boolean> by lazy {
        dataStore.data.map { it[stringPreferencesKey(AppSettingsKeys.INTRO_SEEN)] == INTRO_SEEN_VALUE }
            .distinctUntilChanged()
    }

    public override val cachedUser: Flow<UserDto?> by lazy {
        dataStore.data.map { prefs ->
            prefs[stringPreferencesKey(AppSettingsKeys.CACHED_USER)]?.let { payload ->
                runCatching { settingsJson.decodeFromString(UserDto.serializer(), payload) }
                    .getOrNull()
            }
        }.distinctUntilChanged()
    }

    // ------------------------------------------------------------------
    // Handoff-применение (вызывается kmp-legacy-handoff, VAL-HANDOFF-IMP-001)
    // ------------------------------------------------------------------

    public override suspend fun applyLegacyHandoffValues(
        language: AppLanguage?,
        theme: ThemePreference?,
        layoutMode: LayoutMode?,
        introSeen: Boolean?,
    ) {
        dataStore.edit { prefs ->
            language?.takeIf { it in AppLanguage.shipped }
                ?.let { prefs[stringPreferencesKey(AppSettingsKeys.LANGUAGE)] = it.wire }
            theme?.let { prefs[stringPreferencesKey(AppSettingsKeys.THEME)] = it.wire }
            layoutMode?.let { prefs[stringPreferencesKey(AppSettingsKeys.LAYOUT_MODE)] = it.wire }
            // Уже увиденное интро не даунгрейдится (false в handoff не стирает).
            if (introSeen == true) {
                prefs[stringPreferencesKey(AppSettingsKeys.INTRO_SEEN)] = INTRO_SEEN_VALUE
            }
        }
    }

    // ------------------------------------------------------------------
    // Внутреннее
    // ------------------------------------------------------------------

    private suspend fun readString(key: String): String? =
        dataStore.data.first()[stringPreferencesKey(key)]

    private suspend fun writeString(key: String, value: String) {
        writeMutex.withLock {
            dataStore.edit { prefs -> prefs[stringPreferencesKey(key)] = value }
        }
    }

    private suspend fun removeString(key: String) {
        writeMutex.withLock {
            dataStore.edit { prefs -> prefs.remove(stringPreferencesKey(key)) }
        }
    }

    private companion object {
        /** Значение флага интро — «1», как в RN setHasSeenIntro (handoff intro_seen=true). */
        const val INTRO_SEEN_VALUE = "1"

        const val SESSION_ENDED_VALUE = "1"
    }
}

/** JSON настроек: cached_user-сериализация + парсинг значений из handoff. */
internal val settingsJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}
