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
 * (зеркало LocaleManager), и запрос, начатый в композиции, отменился бы вместе с ней. Прежний язык подписки
 * берётся из памяти процесса, иначе из настроек ([AppPreferencesStore.getPushLanguageSent], переживает
 * рестарт), иначе из [primeWith] (сохранённый до сверки язык, а без него "ru" — так подписывали версии до
 * выбора из 16 языков). Отличие от действующего языка переподписывает устройство, если подписка включена;
 * сверенный язык записывается в настройки, неудача (сеть) повторяется на следующем старте. Вызовы
 * выполняются строго по очереди.
 */
public class PushLanguageFollower(
    private val push: PushTokens,
    private val settings: AppPreferencesStore? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val mutex = Mutex()
    // Только сверенный язык: после неудачи следующий вызов в том же процессе (пересоздание Activity) повторяет.
    private var lastSynced: String? = null

    public fun onLanguage(language: String, primeWith: String): Job =
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            mutex.withLock {
                val stored = if (lastSynced == null) settings?.getPushLanguageSent() else null
                val previous = lastSynced ?: stored ?: primeWith
                try {
                    val synced = when {
                        previous == language -> true
                        push.subscriptionStatus() -> push.resubscribe(language) is PushOutcome.Subscribed
                        else -> true // выключенные пуши не включаются сами; включение подпишет действующим языком
                    }
                    if (synced) {
                        lastSynced = language
                        if (stored != language) settings?.setPushLanguageSent(language)
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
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
