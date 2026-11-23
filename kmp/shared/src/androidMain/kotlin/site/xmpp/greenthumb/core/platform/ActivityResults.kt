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
 * A registry key for one request. The token differs in every process: an answer that the system kept
 * for a request of a dead process is restored under the old key and matches no new request.
 */
internal fun newActivityResultKey(prefix: String): String = "$prefix-$processToken-${requestCounter.incrementAndGet()}"

/**
 * Launches [contract] from the current Activity and waits for its answer, also when the Activity is
 * recreated while the system screen is open (tablet rotation). [key] comes from [newActivityResultKey].
 */
internal suspend fun <I, O> awaitActivityResult(key: String, contract: ActivityResultContract<I, O>, input: I): O =
    withContext(Dispatchers.Main.immediate) {
        awaitActivityResult(AppActivityHolder.activities.map { it?.activityResultRegistry }, key, contract, input)
    }

/**
 * Launches [contract] in the first registry of [registries] and waits for its answer. Every later
 * registry belongs to a recreated Activity: it restored the request under [key] from the saved state, so
 * registering the same key there receives the answer, even one that arrived before the registration.
 * The system screen is opened once. Runs on the caller's thread, which must be the main thread.
 *
 * Public only for its unit test: local Android tests live in the androidApp module, which sees no internals of
 * this one. App code calls the overload that takes the registries from [AppActivityHolder].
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
            // Registering hands over an answer the registry already holds; then there is nothing to open.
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
