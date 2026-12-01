package site.xmpp.greenthumb.core.storage

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import site.xmpp.greenthumb.core.network.UserDto

/**
 * Сеам handoff-источника для [SessionManager] (Stage 3 п.4, фича
 * kmp-startup-session): чтение/удаление файла Stage 0 без платформенного
 * expect-класса.
 *
 * Реализован android-actual'ом [LegacyHandoff] (filesDir/gt-handoff.json —
 * файл, оставленный Expo-приложением) и jvm-actual'ом [LegacyHandoff]
 * (всегда null/no-op — desktop-харнесс Expo-сборкой не был). expect-класс
 * не может выступать супертипом интерфейса (actual с наследованием от
 * общего интерфейса несовместим с Beta expect/actual-классами), поэтому
 * сессия зависит от интерфейса, а подстановка actual'ов — в точке сборки
 * (SessionGraph / jvmTest-двойник).
 */
public interface HandoffSource {
    /** [HandoffPayload] или null = «handoff отсутствует» (нет файла/мусор). */
    public fun readHandoff(): HandoffPayload?

    /** Идempotentное удаление файла; вызывается ТОЛЬКО после проверенной записи ключа. */
    public fun clearHandoff()
}

/**
 * Интерфейс secure-хранилища для сессионного слоя (Stage 3 п.4). Реализован
 * jvm-делегатом [JvmSecureStoreStorage] и android-делегатом
 * [AndroidSecureStoreStorage]; контракт каждого метода — [SecureStore]
 * (get = null при провале чтения, set = Boolean-провал видим, remove бросает
 * IO-ошибку — чистку ключа нельзя проглотить молча).
 *
 * SessionManager зависит от интерфейса, а не от expect-класса: jvmTest
 * подставляет либо реальный jvm-делегат на temp-каталоге, либо фейк
 * (инжекция провала записи / подмены при перечитывании).
 */
public interface SecureKeyValueStore {
    public suspend fun get(key: String): String?

    /** @return true = запись надёжно сохранена; false = провал (виден вызывающему). */
    public suspend fun set(key: String, value: String): Boolean

    public suspend fun remove(key: String)
}

/**
 * Интерфейс настроек для сессионного слоя: применение значений handoff-файла
 * и кэш последнего пользователя (cached_user). Полный [AppSettings] API
 * (включая Flow-реактивность) реализует [PreferencesAppSettingsCore]; UI (Stage 6)
 * читает настройки из того же инстанса графа, чтобы не создавать второй
 * DataStore на тот же файл (один активный DataStore на файл на процесс —
 * kmp-toolchain.md, дополнение m3).
 */
/** Stored «First steps» flags that keep the card hidden (`FirstStepsFlags(hidden = true).encode()`). */
public const val FIRST_STEPS_HIDDEN: String = """{"hidden":true}"""

public interface AppPreferencesStore {
    public suspend fun getLanguage(): AppLanguage?

    public suspend fun setLanguage(language: AppLanguage)

    public suspend fun getLayoutMode(): LayoutMode?

    public suspend fun setLayoutMode(mode: LayoutMode)

    public suspend fun getTheme(): ThemePreference?

    public suspend fun setTheme(theme: ThemePreference)

    public suspend fun isIntroSeen(): Boolean

    public suspend fun setIntroSeen()

    public suspend fun getCachedUser(): UserDto?

    public suspend fun setCachedUser(user: UserDto)

    public suspend fun clearCachedUser()

    /**
     * Сессия закончилась в этом приложении (выход, удаление аккаунта, 401 по
     * ключу). Переживает рестарт процесса: отличает пустоту после действия
     * пользователя от пустоты после обновления Expo → KMP ([SessionState.KeyNotFound]).
     * Тела по умолчанию — для тестовых двойников, которым отметка не нужна.
     */
    public suspend fun isSessionEnded(): Boolean = false

    public suspend fun setSessionEnded(ended: Boolean) {}

    /**
     * Отметка решения по подсказке полива (`SuggestionMark.encode`) для пары user + plant; null — решения
     * не было. Лежит в настройках, а не в базе аккаунта: база стирается при выходе, а отметка должна
     * пережить выход и вход тем же аккаунтом. Тела по умолчанию — для тестовых двойников.
     */
    public suspend fun getWateringSuggestionMark(userId: String, plantId: String): String? = null

    public suspend fun setWateringSuggestionMark(userId: String, plantId: String, mark: String) {}

    /**
     * «First steps» card state of [userId] (`FirstStepsFlags.encode`); null — nothing stored yet. Like the
     * suggestion mark it lives in settings, so it survives sign-out and sign-in with the same account.
     * Default bodies are for test doubles: a store that cannot keep the flags reports the card hidden, because
     * a «Hide» there would be lost and the card would come back on the next start.
     */
    public fun observeFirstSteps(userId: String): Flow<String?> = flowOf(FIRST_STEPS_HIDDEN)

    public suspend fun setFirstSteps(userId: String, value: String) {}

    /** Сброс выбора языка: приложение следует системе. Тело по умолчанию — для тестовых двойников. */
    public suspend fun clearLanguage() {}

    /** Сохранить выбор из пикера и текущее значение LocaleManager до подтверждения зеркала. */
    public suspend fun requestAppLanguageMirror(language: AppLanguage?, systemOverride: String?) {
        if (language == null) clearLanguage() else setLanguage(language)
    }

    /** Значение LocaleManager до незавершённой записи; пустая строка — override не был задан. */
    public suspend fun getAppLanguageMirrorBaseline(): String? = null

    /** Записать подтверждённое зеркало и завершить запрос, если выбор ещё актуален. */
    public suspend fun finishAppLanguageMirror(tag: String?) { setMirroredAppLanguage(tag) }

    /**
     * Язык, с которым подписка пользователя [userId] на этом устройстве последний раз сверена (или выключенные
     * пуши сверены), либо null: сверки для него ещё не было. Ключ на пользователя: подписка живёт на сервере
     * у аккаунта, и сверка одного аккаунта ничего не говорит о подписке другого, вошедшего на том же устройстве.
     * Тела по умолчанию — для тестовых двойников.
     */
    public suspend fun getPushLanguageSent(userId: String): String? = null

    public suspend fun setPushLanguageSent(userId: String, language: String) {}

    /** Пользователи, для которых на устройстве записана сверка языка пушей. */
    public suspend fun pushLanguageSyncedUsers(): Set<String> = emptySet()

    /**
     * Последний язык, который приложение записало в системный выбор языка приложения (LocaleManager,
     * Android 13+), либо null. Пустой системный выбор при записанном зеркале значит, что пользователь выбрал
     * «по умолчанию системы» в системных настройках. Тела по умолчанию — для тестовых двойников.
     */
    public suspend fun getMirroredAppLanguage(): String? = null

    /** null стирает запись. */
    public suspend fun setMirroredAppLanguage(tag: String?) {}

    public val language: Flow<AppLanguage?>
    public val layoutMode: Flow<LayoutMode?>
    public val theme: Flow<ThemePreference?>
    public val introSeen: Flow<Boolean>
    public val cachedUser: Flow<UserDto?>

    /**
     * Применение значений из handoff-файла Stage 0: перезаписывает только
     * переданные значения (null = «в RN не задано» → не трогать).
     */
    public suspend fun applyLegacyHandoffValues(
        language: AppLanguage?,
        theme: ThemePreference?,
        layoutMode: LayoutMode?,
        introSeen: Boolean?,
    )
}
