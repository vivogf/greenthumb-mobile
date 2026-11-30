package com.greenthumbplantcare

import android.content.Context
import android.content.Intent
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import java.io.IOException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import site.xmpp.greenthumb.core.platform.PickResult
import site.xmpp.greenthumb.core.platform.UnsupportedImageException
import site.xmpp.greenthumb.core.platform.awaitPickedImage

/**
 * The gallery pick across an Activity recreation (tablet rotation with the system photo picker open): the
 * photo chosen on the recreated Activity is the result of the pick, and the picker is opened once.
 */
class GalleryPickAcrossRecreationTest {

    private class Registry : ActivityResultRegistry() {
        val launches = mutableListOf<Int>()

        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            launches += requestCode
        }
    }

    /** Stands for the photo picker; a String stands for the content Uri, which the plain JVM cannot build. */
    private val picker = object : ActivityResultContract<String, String?>() {
        override fun createIntent(context: Context, input: String): Intent = throw UnsupportedOperationException()

        override fun parseResult(resultCode: Int, intent: Intent?): String? = null
    }

    /** What a recreated Activity restores from its saved state: the key is known as launched, without a callback. */
    private fun Registry.restored(key: String): Int {
        val launcher = register(key, picker) { }
        launcher.launch("restored")
        launcher.unregister()
        return launches.removeAt(0)
    }

    private val photo = byteArrayOf(1, 2, 3)

    @Test
    fun thePhotoPickedOnTheSameActivityIsReturned() = runBlocking {
        val first = Registry()
        val registries = MutableStateFlow<ActivityResultRegistry?>(first)
        val read = mutableListOf<String>()
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            awaitPickedImage(registries, "g1", picker, "images") { uri -> read += uri; photo }
        }
        yield()
        assertTrue(first.dispatchResult(first.launches.single(), "content://photo/1"))
        val picked = waiting.await() as PickResult.Picked
        assertArrayEquals(photo, picked.bytes)
        assertNull(picked.capturePath)
        assertEquals(listOf("content://photo/1"), read)
    }

    @Test
    fun thePhotoPickedOnTheRecreatedActivityIsReturnedAndThePickerOpensOnce() = runBlocking {
        val first = Registry()
        val second = Registry()
        val requestCode = second.restored("g2")
        val registries = MutableStateFlow<ActivityResultRegistry?>(first)
        val read = mutableListOf<String>()
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            awaitPickedImage(registries, "g2", picker, "images") { uri -> read += uri; photo }
        }
        yield()
        assertEquals(1, first.launches.size)

        // Rotation with the picker open: the old Activity is gone, then the new one is current.
        registries.value = null
        yield()
        registries.value = second
        yield()
        assertFalse(waiting.isCompleted)
        assertTrue(second.dispatchResult(requestCode, "content://photo/7"))

        val picked = waiting.await() as PickResult.Picked
        assertArrayEquals(photo, picked.bytes)
        assertEquals(listOf("content://photo/7"), read)
        assertEquals(1, first.launches.size)
        assertTrue(second.launches.isEmpty())
    }

    @Test
    fun aPhotoDeliveredBeforeTheNewActivityIsCurrentIsReturned() = runBlocking {
        val first = Registry()
        val second = Registry()
        val requestCode = second.restored("g3")
        val registries = MutableStateFlow<ActivityResultRegistry?>(first)
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            awaitPickedImage(registries, "g3", picker, "images") { photo }
        }
        yield()

        registries.value = null
        yield()
        assertTrue(second.dispatchResult(requestCode, "content://photo/early"))
        registries.value = second

        assertArrayEquals(photo, (waiting.await() as PickResult.Picked).bytes)
        assertTrue(second.launches.isEmpty())
    }

    @Test
    fun aPickerClosedWithoutAPhotoOnTheRecreatedActivityIsACancelledPick() = runBlocking {
        val first = Registry()
        val second = Registry()
        val requestCode = second.restored("g4")
        val registries = MutableStateFlow<ActivityResultRegistry?>(first)
        var reads = 0
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            awaitPickedImage(registries, "g4", picker, "images") { reads++; photo }
        }
        yield()
        registries.value = second
        yield()
        assertTrue(second.dispatchResult<String?>(requestCode, null))

        assertEquals(PickResult.Cancelled, waiting.await())
        assertEquals(0, reads)
        assertEquals(1, first.launches.size)
        assertTrue(second.launches.isEmpty())
    }

    @Test
    fun aPhotoThatCannotBeReadFailsThePickInsteadOfCrashingTheCallback() = runBlocking<Unit> {
        val unreadable: List<(String) -> ByteArray?> = listOf({ null }, { ByteArray(0) }, { throw IOException("revoked") })
        unreadable.forEachIndexed { index, read ->
            val registry = Registry()
            val registries = MutableStateFlow<ActivityResultRegistry?>(registry)
            val waiting = async(start = CoroutineStart.UNDISPATCHED) {
                runCatching { awaitPickedImage(registries, "g5-$index", picker, "images", read) }
            }
            yield()
            // The registry calls back on this thread: a throw from the read would surface here.
            assertTrue(registry.dispatchResult(registry.launches.single(), "content://photo/gone"))
            val failure = waiting.await().exceptionOrNull()
            assertTrue("case $index: $failure", failure is UnsupportedImageException)
        }
    }

    @Test
    fun aCancelledPickLeavesNothingRegistered() = runBlocking {
        val registry = Registry()
        val registries = MutableStateFlow<ActivityResultRegistry?>(registry)
        var reads = 0
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            awaitPickedImage(registries, "g6", picker, "images") { reads++; photo }
        }
        yield()
        waiting.cancel()
        yield()
        // The answer of the closed camera is kept by the registry, not read.
        registry.dispatchResult(registry.launches.single(), "content://photo/late")
        assertEquals(0, reads)
        assertTrue(waiting.isCancelled)
    }
}
