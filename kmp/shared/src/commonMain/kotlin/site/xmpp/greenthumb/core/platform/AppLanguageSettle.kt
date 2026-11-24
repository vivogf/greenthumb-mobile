package site.xmpp.greenthumb.core.platform

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.core.storage.AppPreferencesStore

/**
 * Язык приложения, выбранный в системных настройках «язык приложения» (Android 13+, LocaleManager), или null:
 * выбора нет, или платформа его не поддерживает (Android ниже 13, iOS, desktop).
 */
internal expect fun systemAppLanguageOverride(): String?

/** Сохранённый язык после сверки на старте; [savedBefore] — значение в настройках до сверки. */
public data class SettledLanguage(val language: AppLanguage?, val savedBefore: AppLanguage?)

/**
 * Сохранённый язык после сверки с системным выбором языка приложения на старте.
 *
 * Выбор в приложении зеркалируется в LocaleManager (AppLocale.remember, Android 13+), поэтому расхождение на
 * старте значит, что пользователь сменил язык приложения в системных настройках, — и этот выбор побеждает.
 * Он записывается в настройки ДО первого значения потока: прежний выбор не успевает попасть в зеркало и
 * затереть системный. Системный выбор непоставляемого языка (возможен только через adb) не принимается.
 */
public fun settledAppLanguage(settings: AppPreferencesStore, systemOverride: String?): Flow<SettledLanguage> = flow {
    val saved = settings.language.first()
    val system = AppLanguage.fromWire(systemOverride)?.takeIf { it in AppLanguage.shipped }
    if (system != null && system != saved) settings.setLanguage(system)
    emitAll(settings.language.map { SettledLanguage(it, saved) })
}

/**
 * Переподписка пушей при смене языка (architecture §9 Q3): сервер хранит язык подписки, и пуши должны приходить
 * на новом языке без повторного включения тумблера.
 *
 * Живёт на процесс ([forPush]) и работает в своём scope: смена языка на Android 13+ пересоздаёт Activity
 * (зеркало LocaleManager), и запрос, начатый в композиции, отменился бы вместе с ней. Первый вызов только
 * запоминает язык (значение до сверки — язык, с которым подписка, скорее всего, уже сохранена); каждый
 * следующий, отличный от прежнего, переподписывает устройство, если подписка включена. Вызовы выполняются
 * строго по очереди.
 */
public class PushLanguageFollower(
    private val push: PushTokens,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val mutex = Mutex()
    private var last: String? = null

    public fun onLanguage(language: String, primeWith: String): Job =
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            mutex.withLock {
                val previous = last ?: primeWith
                last = language
                if (previous == language) return@withLock
                try {
                    if (push.subscriptionStatus()) push.resubscribe(language)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    // Статус недоступен (сеть): язык подписки обновится при следующем включении тумблера.
                }
            }
        }

    public companion object {
        private val followers = HashMap<PushTokens, PushLanguageFollower>()

        /** Один на экземпляр [PushTokens] (на Android — на процесс, SessionGraph.push). */
        public fun forPush(push: PushTokens): PushLanguageFollower =
            followers.getOrPut(push) { PushLanguageFollower(push) }
    }
}
