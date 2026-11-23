package com.greenthumbplantcare

import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import site.xmpp.greenthumb.core.platform.awaitActivityResult
import android.content.Context
import android.content.Intent

/** The request that waits for a system screen across an Activity recreation (export save, import pick). */
class ActivityResultAcrossRecreationTest {

    /** A registry of one Activity: records every opened system screen. */
    private class Registry : ActivityResultRegistry() {
        val launches = mutableListOf<Int>()

        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            launches += requestCode
        }
    }

    private val contract = object : ActivityResultContract<String, String?>() {
        override fun createIntent(context: Context, input: String): Intent = throw UnsupportedOperationException()

        override fun parseResult(resultCode: Int, intent: Intent?): String? = null
    }

    /**
     * What a recreated Activity restores from its saved state: the key is known as launched and has no
     * callback yet. The real registry gets there through onRestoreInstanceState.
     */
    private fun Registry.restored(key: String): Int {
        val launcher = register(key, contract) { }
        launcher.launch("restored")
        launcher.unregister()
        return launches.removeAt(0)
    }

    @Test
    fun theAnswerOfTheFirstActivityIsReturnedAndTheScreenOpensOnce() = runBlocking {
        val first = Registry()
        val registries = MutableStateFlow<ActivityResultRegistry?>(first)
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { awaitActivityResult(registries, "k1", contract, "name.zip") }
        yield()
        assertEquals(1, first.launches.size)
        assertTrue(first.dispatchResult(first.launches.single(), "content://saved"))
        assertEquals("content://saved", waiting.await())
    }

    @Test
    fun theAnswerGivenToTheRecreatedActivityIsReturnedAndNoSecondScreenOpens() = runBlocking {
        val first = Registry()
        val second = Registry()
        val requestCode = second.restored("k2")
        val registries = MutableStateFlow<ActivityResultRegistry?>(first)
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { awaitActivityResult(registries, "k2", contract, "name.zip") }
        yield()
        assertEquals(1, first.launches.size)

        // Rotation: the old Activity is gone, then the new one is current.
        registries.value = null
        yield()
        registries.value = second
        yield()
        assertFalse(waiting.isCompleted)
        assertTrue(second.dispatchResult(requestCode, "content://saved"))
        assertEquals("content://saved", waiting.await())
        assertEquals(1, first.launches.size)
        assertTrue(second.launches.isEmpty())
    }

    @Test
    fun anAnswerThatArrivedBeforeTheNewActivityRegisteredIsReturned() = runBlocking {
        val first = Registry()
        val second = Registry()
        val requestCode = second.restored("k3")
        val registries = MutableStateFlow<ActivityResultRegistry?>(first)
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { awaitActivityResult(registries, "k3", contract, "name.zip") }
        yield()

        registries.value = null
        yield()
        // The system delivers the answer to the new Activity before the request follows it there.
        assertTrue(second.dispatchResult(requestCode, "content://early"))
        registries.value = second
        assertEquals("content://early", waiting.await())
        assertTrue(second.launches.isEmpty())
    }

    @Test
    fun anAnswerAlreadyHeldUnderTheKeyOpensNoScreen() = runBlocking {
        val registry = Registry()
        val requestCode = registry.restored("k4")
        assertTrue(registry.dispatchResult(requestCode, "content://stale"))
        val registries = MutableStateFlow<ActivityResultRegistry?>(registry)
        assertEquals("content://stale", awaitActivityResult(registries, "k4", contract, "name.zip"))
        assertTrue(registry.launches.isEmpty())
    }
}
