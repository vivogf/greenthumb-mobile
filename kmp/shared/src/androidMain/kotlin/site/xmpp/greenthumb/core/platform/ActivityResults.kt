package site.xmpp.greenthumb.core.platform

import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Launches [contract] from the current Activity and waits for its answer, also when the Activity is
 * recreated while the system screen is open (tablet rotation). The recreated Activity restores the
 * request under [key] from its saved state, so registering the same key there receives the answer,
 * even one that arrived before the registration. [key] must be unique per request.
 */
internal suspend fun <I, O> awaitActivityResult(key: String, contract: ActivityResultContract<I, O>, input: I): O =
    withContext(Dispatchers.Main.immediate) {
        val answer = CompletableDeferred<O>()
        var launcher: ActivityResultLauncher<I>? = null
        var launched = false
        val follow = launch {
            AppActivityHolder.activities.filterNotNull().collect { activity ->
                launcher?.unregister()
                val registered = activity.activityResultRegistry.register(key, contract) { answer.complete(it) }
                launcher = registered
                if (!launched) {
                    launched = true
                    registered.launch(input)
                }
            }
        }
        try {
            answer.await()
        } finally {
            follow.cancel()
            launcher?.unregister()
        }
    }
