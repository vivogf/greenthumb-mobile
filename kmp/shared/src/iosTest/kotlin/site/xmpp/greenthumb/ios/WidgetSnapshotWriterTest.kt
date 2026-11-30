package site.xmpp.greenthumb.ios

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import site.xmpp.greenthumb.data.PlantClocks
import site.xmpp.greenthumb.data.PlantWidgetSource
import site.xmpp.greenthumb.data.WidgetAccount
import site.xmpp.greenthumb.data.WidgetPlant
import site.xmpp.greenthumb.data.WidgetSnapshot
import site.xmpp.greenthumb.season.SeasonMode
import site.xmpp.greenthumb.season.TzLatitudes

/** When [WidgetSnapshotWriter] writes widget-snapshot.json and asks WidgetKit to reload. */
@OptIn(ExperimentalCoroutinesApi::class)
class WidgetSnapshotWriterTest {

    private val signedOut = WidgetSnapshot(language = null, account = null)
    private val withPlant = WidgetSnapshot(
        language = null,
        account = WidgetAccount("24", SeasonMode.Off, listOf(WidgetPlant("p1", "Monstera", "2026-01-01", 7))),
    )

    private class Harness(scope: TestScope, initial: WidgetSnapshot, storeOk: Boolean = true) {
        val snapshots = MutableStateFlow(initial)
        val foreground = MutableSharedFlow<Unit>()
        val events = mutableListOf<String>()
        val written = mutableListOf<String>()
        var nowMillis = 1_789_000_000_000L
        val writer = WidgetSnapshotWriter(
            source = object : PlantWidgetSource {
                override fun observe() = snapshots
            },
            foregroundReturns = foreground,
            store = { json ->
                written += json
                events += "store"
                storeOk
            },
            reload = { events += "reload" },
            clocks = { PlantClocks(nowMillis = { nowMillis }, zone = TimeZone.of("Europe/Moscow")) },
            deviceLanguage = { "en" },
            latitudes = { TzLatitudes.Empty },
        )

        init {
            scope.backgroundScope.launch { writer.run() }
            scope.runCurrent()
        }
    }

    private fun states(json: String): Set<String> =
        Json.parseToJsonElement(json).jsonObject.getValue("days").jsonArray
            .map { it.jsonObject.getValue("state").jsonPrimitive.content }.toSet()

    private fun generatedAt(json: String): String =
        Json.parseToJsonElement(json).jsonObject.getValue("generatedAt").jsonPrimitive.content

    @Test
    fun firstValueIsWrittenThenReloaded() = runTest {
        val h = Harness(this, signedOut)
        assertEquals(listOf("store", "reload"), h.events)
        assertEquals(setOf("signedOut"), states(h.written.single()))
    }

    @Test
    fun eachSourceChangeIsWritten_signOutWritesSignedOut() = runTest {
        val h = Harness(this, signedOut)
        h.snapshots.value = withPlant
        runCurrent()
        assertEquals("rows", Json.parseToJsonElement(h.written.last()).jsonObject.getValue("days").jsonArray[0].jsonObject.getValue("state").jsonPrimitive.content)
        h.snapshots.value = signedOut
        runCurrent()
        assertEquals(3, h.written.size)
        assertEquals(setOf("signedOut"), states(h.written.last()))
        assertEquals(listOf("store", "reload", "store", "reload", "store", "reload"), h.events)
    }

    @Test
    fun foregroundReturnRewritesWithALaterGeneratedAt() = runTest {
        val h = Harness(this, withPlant)
        h.nowMillis += 5_000
        h.foreground.emit(Unit)
        runCurrent()
        assertEquals(2, h.written.size)
        assertTrue(generatedAt(h.written[1]) > generatedAt(h.written[0]))
        h.nowMillis += 5_000
        h.foreground.emit(Unit)
        runCurrent()
        assertEquals(3, h.written.size)
    }

    @Test
    fun failedWriteDoesNotReload() = runTest {
        val h = Harness(this, signedOut, storeOk = false)
        assertEquals(listOf("store"), h.events)
    }

    @Test
    fun failingWriteKeepsWritingLaterValues() = runTest {
        val h = Harness(this, signedOut)
        h.snapshots.value = WidgetSnapshot(
            language = null,
            account = WidgetAccount("24", SeasonMode.Off, listOf(WidgetPlant("p1", "Monstera", "", 7))),
        )
        runCurrent()
        assertEquals(1, h.written.size)
        h.snapshots.value = withPlant
        runCurrent()
        assertEquals(2, h.written.size)
        h.snapshots.value = signedOut
        runCurrent()
        assertEquals(3, h.written.size)
        assertEquals(setOf("signedOut"), states(h.written.last()))
    }

    @Test
    fun throwingStoreOrReloadKeepsWriting() = runTest {
        var calls = 0
        val written = mutableListOf<String>()
        val source = MutableStateFlow(signedOut)
        val writer = WidgetSnapshotWriter(
            source = object : PlantWidgetSource {
                override fun observe() = source
            },
            foregroundReturns = MutableSharedFlow(),
            store = { json ->
                calls++
                if (calls == 1) error("disk full")
                written += json
                true
            },
            reload = { if (calls == 2) error("no widget center") },
            clocks = { PlantClocks(nowMillis = { 0L }, zone = TimeZone.UTC) },
            deviceLanguage = { "en" },
            latitudes = { TzLatitudes.Empty },
        )
        backgroundScope.launch { writer.run() }
        runCurrent()
        source.value = withPlant
        runCurrent()
        source.value = signedOut
        runCurrent()
        assertEquals(3, calls)
        assertEquals(2, written.size)
        assertEquals(setOf("signedOut"), states(written.last()))
    }

    @Test
    fun failingSourceIsRetried() = runTest {
        var attempts = 0
        val written = mutableListOf<String>()
        val writer = WidgetSnapshotWriter(
            source = object : PlantWidgetSource {
                override fun observe() = flow {
                    attempts++
                    if (attempts == 1) error("database not ready")
                    emit(signedOut)
                }
            },
            foregroundReturns = MutableSharedFlow(),
            store = { json -> written += json; true },
            reload = {},
            clocks = { PlantClocks(nowMillis = { 0L }, zone = TimeZone.UTC) },
            deviceLanguage = { "en" },
            latitudes = { TzLatitudes.Empty },
        )
        backgroundScope.launch { writer.run() }
        runCurrent()
        assertEquals(0, written.size)
        advanceTimeBy(WIDGET_SOURCE_RETRY_MS + 1)
        runCurrent()
        assertEquals(2, attempts)
        assertEquals(1, written.size)
    }
}
