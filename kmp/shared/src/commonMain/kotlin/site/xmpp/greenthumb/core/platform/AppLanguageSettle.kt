package site.xmpp.greenthumb.core.platform

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import site.xmpp.greenthumb.core.log.GtLog
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.core.storage.AppPreferencesStore

/**
 * Язык приложения, выбранный в системных настройках «язык приложения» (Android 13+, LocaleManager), или null:
 * выбора нет, или платформа его не поддерживает (Android ниже 13, iOS, desktop).
 */
internal expect fun systemAppLanguageOverride(): String?

internal expect val canChooseSystemAppLanguage: Boolean

internal expect suspend fun chooseAppLanguage(settings: AppPreferencesStore, language: AppLanguage?)

/** Сверить и отразить выбор на старте; вернуть язык, сохранённый до сверки. */
internal expect suspend fun settlePlatformAppLanguage(settings: AppPreferencesStore): AppLanguage?

/** Сохранённый язык после сверки на старте; [savedBefore] — значение в настройках до сверки. */
public data class SettledLanguage(val language: AppLanguage?, val savedBefore: AppLanguage?)

internal fun observeAppLanguage(settings: AppPreferencesStore): Flow<SettledLanguage> = flow {
    val savedBefore = settlePlatformAppLanguage(settings)
    emitAll(settings.language.map { SettledLanguage(it, savedBefore) })
}

/** Решение сверки сохранённого языка с системным выбором языка приложения. */
public sealed interface LanguageSettle {
    /** Сохранённый выбор остаётся. */
    public data object Keep : LanguageSettle

    /** Системный выбор отличается от сохранённого и побеждает. */
    public data class Adopt(val language: AppLanguage) : LanguageSettle

    /** В системных настройках выбрано «по умолчанию системы»: выбор приложения сбрасывается. */
    public data object SystemReset : LanguageSettle
}

/**
 * Чистое решение сверки. [systemOverride] — системный выбор языка приложения (null — пусто),
 * [mirroredBefore] — последний язык, записанный приложением в этот системный выбор (null — не записывали).
 *
 * Пустой системный выбор сам по себе не значит ничего: Android ниже 13 и версии до зеркала его не заполняли.
 * Пустой выбор после записи зеркала значит, что пользователь сбросил его в системных настройках.
 * Системный выбор непоставляемого языка (возможен только через adb) не принимается.
 */
public fun languageSettleAction(saved: AppLanguage?, systemOverride: String?, mirroredBefore: String?): LanguageSettle {
    if (systemOverride.isNullOrBlank()) {
        return if (mirroredBefore != null && saved != null) LanguageSettle.SystemReset else LanguageSettle.Keep
    }
    val system = AppLanguage.shippedFromWire(systemOverride) ?: return LanguageSettle.Keep
    return if (system != saved) LanguageSettle.Adopt(system) else LanguageSettle.Keep
}

/**
 * Сохранённый язык после сверки с системным выбором языка приложения на старте.
 *
 * Выбор в приложении зеркалируется в LocaleManager (AppLocale.remember, Android 13+), поэтому расхождение на
 * старте значит, что пользователь сменил язык приложения в системных настройках, — и этот выбор побеждает;
 * пустой выбор после зеркала — «по умолчанию системы», и сохранённый выбор стирается
 * ([languageSettleAction]). Решение записывается в настройки ДО первого значения потока: прежний выбор не
 * успевает попасть в зеркало и затереть системный.
 */
public fun settledAppLanguage(settings: AppPreferencesStore, systemOverride: String?): Flow<SettledLanguage> = flow {
    val saved = settings.language.first()
    val mirrorBaseline = settings.getAppLanguageMirrorBaseline()
    val action = when {
        // Если запись из приложения прервалась, неизменившийся системный выбор не перебивает новый.
        mirrorBaseline == systemOverride.orEmpty() -> LanguageSettle.Keep
        mirrorBaseline != null && systemOverride.isNullOrEmpty() -> LanguageSettle.SystemReset
        else -> languageSettleAction(saved, systemOverride, settings.getMirroredAppLanguage())
    }
    when (action) {
        is LanguageSettle.Adopt -> settings.setLanguage(action.language)
        LanguageSettle.SystemReset -> {
            settings.clearLanguage()
            settings.setMirroredAppLanguage(null)
        }
        LanguageSettle.Keep -> Unit
    }
    emitAll(settings.language.map { SettledLanguage(it, saved) })
}

/**
 * Запомнить только успешную запись системного выбора, чтобы следующий старт отличил сброс
 * в системных настройках от отсутствия зеркала.
 */
internal suspend fun rememberAppLanguageMirror(
    settings: AppPreferencesStore,
    tag: String?,
    mirror: (String?) -> Boolean,
) {
    if (!mirror(tag)) return
    // LocaleManager может пересоздать Activity: запись должна пережить отмену её композиции.
    withContext(NonCancellable) { settings.finishAppLanguageMirror(tag) }
}

/** Пикер и стартовая сверка не могут записывать LocaleManager одновременно. */
internal class AppLanguageMirror(
    private val readOverride: () -> String?,
    private val writeOverride: (String?) -> Boolean,
) {
    private val mutex = Mutex()

    suspend fun choose(settings: AppPreferencesStore, language: AppLanguage?) = withContext(NonCancellable) {
        mutex.withLock {
            settings.requestAppLanguageMirror(language, readOverride())
            // Повторный выбор тоже пробует запись, даже если Flow языка не изменился.
            rememberAppLanguageMirror(settings, language?.wire, writeOverride)
        }
    }

    suspend fun settle(settings: AppPreferencesStore): AppLanguage? = mutex.withLock {
        // Снимок для первого кадра может устареть при пересоздании Activity.
        val settled = settledAppLanguage(settings, readOverride()).first()
        rememberAppLanguageMirror(settings, settled.language?.wire, writeOverride)
        settled.savedBefore
    }
}

/**
 * Переподписка пушей при смене языка (architecture §9 Q3): сервер хранит язык подписки, и пуши должны приходить
 * на новом языке без повторного включения тумблера.
 *
 * Живёт на процесс ([forPush]) и работает в своём scope: смена языка на Android 13+ пересоздаёт Activity
 * (зеркало LocaleManager), и запрос, начатый в композиции, отменился бы вместе с ней.
 *
 * Сверка ведётся на пользователя: подписка с её языком хранится на сервере у аккаунта. Прежний язык подписки
 * пользователя берётся из памяти процесса (если сверялся тот же пользователь), иначе из настроек
 * ([AppPreferencesStore.getPushLanguageSent], переживает рестарт). Если записи для него нет:
 * - на устройстве ещё никто не сверялся — это подписка версии до выбора из 16 языков, прежний язык = [primeWith]
 *   (сохранённый до сверки язык, а без него "ru" — так подписывали те версии);
 * - сверялся другой пользователь — сохранённый язык описывает его, а не этого: прежний язык неизвестен, и
 *   включённая подписка переподписывается один раз.
 * Отличие от действующего языка переподписывает устройство, если подписка включена; сверенный язык
 * записывается в настройки, неудача (сеть) повторяется на следующем старте. Вызовы выполняются строго по
 * очереди.
 */
public class PushLanguageFollower(
    private val push: PushTokens,
    private val settings: AppPreferencesStore? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val mutex = Mutex()
    // Только сверенный язык: после неудачи следующий вызов в том же процессе (пересоздание Activity) повторяет.
    private var lastSyncedUser: String? = null
    private var lastSynced: String? = null

    public fun onLanguage(userId: String, language: String, primeWith: String): Job =
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            mutex.withLock {
                try {
                    // Вход обычно уже прошёл shipped-фильтр; follower — последний рубеж перед сервером.
                    val target = AppLanguage.shippedFromWire(language)?.wire ?: AppLanguage.En.wire
                    val memory = lastSynced.takeIf { lastSyncedUser == userId }
                    val stored = if (memory == null) settings?.getPushLanguageSent(userId) else null
                    val otherUserSynced = (lastSyncedUser != null && lastSyncedUser != userId) ||
                        settings?.pushLanguageSyncedUsers()?.any { it != userId } == true
                    val previous = memory ?: stored ?: primeWith.takeUnless { otherUserSynced }
                    val synced = when {
                        previous == target -> true
                        push.subscriptionStatus() -> push.resubscribe(target) is PushOutcome.Subscribed
                        else -> true // выключенные пуши не включаются сами; включение подпишет действующим языком
                    }
                    if (synced) {
                        lastSyncedUser = userId
                        lastSynced = target
                        if (stored != target) settings?.setPushLanguageSent(userId, target)
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (failure: Exception) {
                    GtLog.warn("push language resync failed: ${GtLog.describe(failure)}")
                    // Статус недоступен (сеть): настройки не тронуты, сверка повторится на следующем старте.
                }
            }
        }

    public companion object {
        /** Язык подписки версий, где без сохранённого выбора на сервер уходил "ru". */
        public const val LEGACY_PUSH_LANGUAGE: String = "ru"

        private val followers = HashMap<PushTokens, PushLanguageFollower>()

        /** Один на экземпляр [PushTokens] (на Android — на процесс, SessionGraph.push). */
        public fun forPush(push: PushTokens, settings: AppPreferencesStore): PushLanguageFollower =
            followers.getOrPut(push) { PushLanguageFollower(push, settings) }
    }
}
