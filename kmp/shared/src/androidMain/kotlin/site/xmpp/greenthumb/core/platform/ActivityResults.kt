package site.xmpp.greenthumb.core.platform

import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.contract.ActivityResultContract
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

private val processToken = Random.nextLong().toULong().toString(16)

private val requestCounter = AtomicInteger()

/**
 * Ключ registry для одного запроса. Токен отличается в каждом процессе: ответ, который
 * система сохранила для запроса умершего процесса, восстанавливается под старым ключом
 * и не совпадает ни с одним новым запросом.
 */
internal fun newActivityResultKey(prefix: String): String = "$prefix-$processToken-${requestCounter.incrementAndGet()}"

/**
 * Запускает [contract] из текущей Activity и ждёт ответ, в том числе когда Activity
 * пересоздаётся, пока системный экран открыт (поворот планшета). [key] берётся из
 * [newActivityResultKey].
 */
internal suspend fun <I, O> awaitActivityResult(key: String, contract: ActivityResultContract<I, O>, input: I): O =
    withContext(Dispatchers.Main.immediate) {
        awaitActivityResult(AppActivityHolder.activities.map { it?.activityResultRegistry }, key, contract, input)
    }

/**
 * Запускает [contract] в первом registry из [registries] и ждёт ответ. Каждый следующий
 * registry принадлежит пересозданной Activity: он восстановил запрос под [key] из
 * сохранённого состояния, поэтому регистрация того же ключа получает ответ, даже пришедший
 * до регистрации. Системный экран открывается один раз. Работает на потоке вызывающего,
 * который обязан быть главным.
 *
 * Публично только ради unit-теста: локальные Android-тесты живут в модуле androidApp и
 * не видят internal этого модуля. Код приложения вызывает перегрузку, которая берёт
 * registry из [AppActivityHolder].
 */
public suspend fun <I, O> awaitActivityResult(
    registries: Flow<ActivityResultRegistry?>,
    key: String,
    contract: ActivityResultContract<I, O>,
    input: I,
): O = coroutineScope {
    val answer = CompletableDeferred<O>()
    var launcher: ActivityResultLauncher<I>? = null
    var launched = false
    val follow = launch {
        registries.filterNotNull().collect { registry ->
            launcher?.unregister()
            val registered = registry.register(key, contract) { answer.complete(it) }
            launcher = registered
            // Регистрация отдаёт ответ, который registry уже держит; тогда открывать нечего.
            if (!launched && !answer.isCompleted) registered.launch(input)
            launched = true
        }
    }
    try {
        answer.await()
    } finally {
        follow.cancel()
        launcher?.unregister()
    }
}
