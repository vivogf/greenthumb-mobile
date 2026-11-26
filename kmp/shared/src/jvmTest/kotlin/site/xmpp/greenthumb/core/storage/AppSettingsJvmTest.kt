package site.xmpp.greenthumb.core.storage

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import site.xmpp.greenthumb.core.network.UserDto
import site.xmpp.greenthumb.core.platform.AppLanguageMirror
import site.xmpp.greenthumb.core.platform.SettledLanguage
import site.xmpp.greenthumb.core.platform.rememberAppLanguageMirror
import site.xmpp.greenthumb.core.platform.settledAppLanguage
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * VAL-STOR-002 (jvm-половина): AppSettings — дефолты отсутствующих ключей,
 * roundtrip всех ключей, персистенция между инстансами (паритет рестарта),
 * реактивность Flow, cached_user roundtrip + изолированная чистка,
 * устойчивость к мусору, применение handoff-значений.
 *
 * JvmAppSettingsStorage — инжектируемый каталог (public constructor для
 * jvmTest); default-конструктор AppSettings() использует ~/.greenthumb.
 * DataStore «один активный инстанс на файл» — все хранилища закрываются
 * в @AfterTest (см. kmp-toolchain.md, дополнение m3).
 */
@OptIn(ExperimentalPathApi::class)
class AppSettingsJvmTest {

    private val storageDir = createTempDirectory(prefix = "gt-app-settings")
    private val storageFile = storageDir / "settings.preferences_pb"

    /** Хранилища текущего теста; закрываются в cleanup (DataStore-синглтон на файл). */
    private val activeStores = mutableListOf<JvmAppSettingsStorage>()

    @AfterTest
    fun cleanup() {
        activeStores.forEach { it.close() }
        activeStores.clear()
        storageDir.deleteRecursively()
    }

    private fun newStorage(): JvmAppSettingsStorage =
        JvmAppSettingsStorage(storageDir.toFile()).also { activeStores.add(it) }

    private fun testUser(): UserDto = UserDto(
        id = "24",
        name = "kmp-val-settings",
        notificationTime = "09:00",
        timezone = "Europe/Moscow",
        lastNotifiedDate = null,
        recoveryKey = "gtk_probe_key_42",
        createdAt = "2026-09-22T10:00:00.000Z",
    )

    @Test
    fun defaults_are_absent_before_any_write() = runBlocking {
        val storage = newStorage()

        assertNull(storage.getLanguage())
        assertNull(storage.getLayoutMode())
        assertNull(storage.getTheme())
        assertFalse(storage.isIntroSeen())
        assertNull(storage.getCachedUser())
        assertFalse(storage.introSeen.first())
        // DataStore создаёт файл при первой ЗАПИСИ, чистое чтение — нет.
        assertFalse(storageFile.exists())
    }

    @Test
    fun session_ended_marker_persists_across_instances_and_clears() = runBlocking {
        val writer = newStorage()
        assertFalse(writer.isSessionEnded())
        writer.setSessionEnded(true)
        writer.close()
        activeStores.remove(writer)

        val reader = newStorage()
        assertTrue(reader.isSessionEnded(), "отметка переживает рестарт")
        reader.setSessionEnded(false)
        assertFalse(reader.isSessionEnded())
    }

    @Test
    fun push_language_sync_is_per_user_and_mirror_record_and_language_clear_persist() = runBlocking {
        val writer = newStorage()
        assertEquals(emptySet(), writer.pushLanguageSyncedUsers())
        writer.setPushLanguageSent("90", "en")
        writer.setPushLanguageSent("91", "ru")
        writer.setLanguage(AppLanguage.Ru)
        writer.setMirroredAppLanguage("ru")
        writer.close()
        activeStores.remove(writer)

        val reader = newStorage()
        assertEquals("en", reader.getPushLanguageSent("90"))
        assertEquals("ru", reader.getPushLanguageSent("91"))
        assertNull(reader.getPushLanguageSent("92"))
        assertEquals(setOf("90", "91"), reader.pushLanguageSyncedUsers())
        assertEquals("ru", reader.getMirroredAppLanguage())
        reader.clearLanguage()
        reader.setMirroredAppLanguage(null)
        assertNull(reader.getLanguage())
        assertNull(reader.language.first())
        assertNull(reader.getMirroredAppLanguage())
        assertEquals("en", reader.getPushLanguageSent("90"), "сброс языка не трогает сверки пушей")
    }

    @Test
    fun interrupted_system_reset_does_not_readopt_the_old_android_override() = runBlocking {
        val writer = newStorage()
        writer.setLanguage(AppLanguage.Ru)
        writer.setMirroredAppLanguage("ru")
        writer.requestAppLanguageMirror(null, "ru")
        rememberAppLanguageMirror(writer, null) { false }
        writer.close()
        activeStores.remove(writer)

        val reader = newStorage()
        assertEquals("ru", reader.getAppLanguageMirrorBaseline())
        assertEquals("ru", reader.getMirroredAppLanguage())
        assertEquals(SettledLanguage(null, null), settledAppLanguage(reader, "ru").first())
        rememberAppLanguageMirror(reader, null) { true }
        assertNull(reader.getAppLanguageMirrorBaseline())
        assertNull(reader.getMirroredAppLanguage())
        assertEquals(SettledLanguage(null, null), settledAppLanguage(reader, null).first())
    }

    @Test
    fun explicit_language_supersedes_a_pending_reset() = runBlocking {
        val storage = newStorage()
        storage.setLanguage(AppLanguage.Ru)
        storage.setMirroredAppLanguage("ru")
        storage.requestAppLanguageMirror(null, "ru")
        storage.requestAppLanguageMirror(AppLanguage.En, "ru")
        assertEquals(SettledLanguage(AppLanguage.En, AppLanguage.En), settledAppLanguage(storage, "ru").first())
        rememberAppLanguageMirror(storage, "en") { true }
        storage.finishAppLanguageMirror(null)
        assertNull(storage.getAppLanguageMirrorBaseline())
        assertEquals(AppLanguage.En, storage.getLanguage())
        assertEquals("en", storage.getMirroredAppLanguage())
    }

    @Test
    fun android_settings_choice_supersedes_a_pending_system_reset() = runBlocking {
        val storage = newStorage()
        storage.setLanguage(AppLanguage.Ru)
        storage.setMirroredAppLanguage("ru")
        storage.requestAppLanguageMirror(null, "ru")
        assertEquals(SettledLanguage(AppLanguage.En, null), settledAppLanguage(storage, "en").first())
        assertNull(storage.getAppLanguageMirrorBaseline())
    }

    @Test
    fun reselecting_system_retries_a_rejected_setter_without_a_new_language_emission() = runBlocking {
        val storage = newStorage()
        storage.setLanguage(AppLanguage.Ru)
        storage.setMirroredAppLanguage("ru")
        var os: String? = "ru"
        var calls = 0
        val mirror = AppLanguageMirror({ os }) { tag ->
            if (++calls == 1) false else {
                os = tag
                true
            }
        }
        mirror.choose(storage, null)
        assertEquals("ru", os)
        assertEquals("ru", storage.getMirroredAppLanguage())
        mirror.choose(storage, null)
        assertEquals(2, calls)
        assertNull(os)
        assertNull(storage.getMirroredAppLanguage())
        assertNull(storage.getAppLanguageMirrorBaseline())
    }

    @Test
    fun overlapping_choices_write_android_before_the_next_choice_captures_its_baseline() = runBlocking {
        val storage = newStorage()
        storage.setLanguage(AppLanguage.Ru)
        storage.setMirroredAppLanguage("ru")
        val firstSaved = CompletableDeferred<Unit>()
        val completeFirst = CompletableDeferred<Unit>()
        val delayedStore = object : AppPreferencesStore by storage {
            override suspend fun requestAppLanguageMirror(language: AppLanguage?, systemOverride: String?) {
                storage.requestAppLanguageMirror(language, systemOverride)
                if (language == null) {
                    firstSaved.complete(Unit)
                    completeFirst.await()
                }
            }
        }
        var os: String? = "ru"
        val mirror = AppLanguageMirror({ os }) { tag ->
            if (tag == "en") false else {
                os = tag
                true
            }
        }
        val reset = launch { mirror.choose(delayedStore, null) }
        firstSaved.await()
        val english = launch(start = CoroutineStart.UNDISPATCHED) { mirror.choose(delayedStore, AppLanguage.En) }
        val whileResetInFlight = storage.getLanguage()
        completeFirst.complete(Unit)
        reset.join()
        english.join()
        assertNull(whileResetInFlight)
        assertNull(os)
        assertEquals("", storage.getAppLanguageMirrorBaseline())
        assertEquals(SettledLanguage(AppLanguage.En, AppLanguage.En), settledAppLanguage(storage, os).first())
    }

    @Test
    fun recreated_activity_reads_android_only_after_the_in_flight_picker_write() = runBlocking {
        val storage = newStorage()
        storage.setLanguage(AppLanguage.Ru)
        storage.setMirroredAppLanguage("ru")
        val pickerSaved = CompletableDeferred<Unit>()
        val finishPicker = CompletableDeferred<Unit>()
        val delayedStore = object : AppPreferencesStore by storage {
            override suspend fun requestAppLanguageMirror(language: AppLanguage?, systemOverride: String?) {
                storage.requestAppLanguageMirror(language, systemOverride)
                pickerSaved.complete(Unit)
                finishPicker.await()
            }
        }
        var os: String? = "ru"
        val reads = mutableListOf<String?>()
        val mirror = AppLanguageMirror({ os.also { reads += it } }) { tag ->
            os = tag
            true
        }
        val picker = launch { mirror.choose(delayedStore, AppLanguage.En) }
        pickerSaved.await()
        val recreated = async(start = CoroutineStart.UNDISPATCHED) { mirror.settle(storage) }
        val readsWhilePickerWasWaiting = reads.toList()
        finishPicker.complete(Unit)
        picker.join()
        assertEquals(AppLanguage.En, recreated.await())
        assertEquals(listOf<String?>("ru"), readsWhilePickerWasWaiting)
        assertEquals(listOf<String?>("ru", "en"), reads.toList())
        assertEquals(AppLanguage.En, storage.getLanguage())
        assertEquals("en", os)
    }

    @Test
    fun set_then_read_roundtrip_all_fields() = runBlocking {
        val storage = newStorage()

        storage.setLanguage(AppLanguage.Ru)
        storage.setLayoutMode(LayoutMode.Grid)
        storage.setTheme(ThemePreference.Dark)
        storage.setIntroSeen()
        storage.setCachedUser(testUser())

        assertEquals(AppLanguage.Ru, storage.getLanguage())
        assertEquals(LayoutMode.Grid, storage.getLayoutMode())
        assertEquals(ThemePreference.Dark, storage.getTheme())
        assertTrue(storage.isIntroSeen())
        assertEquals(testUser(), storage.getCachedUser())
    }

    @Test
    fun settings_persist_across_storage_instances() = runBlocking {
        val writer = newStorage()
        writer.setLanguage(AppLanguage.Ru)
        writer.setLayoutMode(LayoutMode.Card)
        writer.setTheme(ThemePreference.Light)
        writer.setIntroSeen()
        writer.setCachedUser(testUser())
        writer.close()
        activeStores.remove(writer)

        // «Рестарт»: новый инстанс на том же файле — значения те же
        val reader = newStorage()
        assertEquals(AppLanguage.Ru, reader.getLanguage())
        assertEquals(LayoutMode.Card, reader.getLayoutMode())
        assertEquals(ThemePreference.Light, reader.getTheme())
        assertTrue(reader.isIntroSeen())
        assertEquals(testUser(), reader.getCachedUser())
    }

    @Test
    fun flows_reflect_updates_without_restart() = runBlocking {
        val storage = newStorage()

        assertNull(storage.language.first())
        storage.setLanguage(AppLanguage.En)
        assertEquals(AppLanguage.En, storage.language.first())
        storage.setLanguage(AppLanguage.Ru)
        assertEquals(AppLanguage.Ru, storage.language.first())

        assertNull(storage.layoutMode.first())
        storage.setLayoutMode(LayoutMode.Grid)
        assertEquals(LayoutMode.Grid, storage.layoutMode.first())

        assertFalse(storage.introSeen.first())
        storage.setIntroSeen()
        assertTrue(storage.introSeen.first())

        assertNull(storage.cachedUser.first())
        storage.setCachedUser(testUser())
        assertEquals(testUser(), storage.cachedUser.first())
    }

    @Test
    fun non_shipped_saved_language_reads_as_absent() = runBlocking {
        val storage = newStorage()
        storage.setLanguage(AppLanguage.Ar)

        assertNull(storage.getLanguage())
        assertNull(storage.language.first())

        storage.applyLegacyHandoffValues(
            language = AppLanguage.Ar,
            theme = null,
            layoutMode = null,
            introSeen = null,
        )
        assertNull(storage.getLanguage())
        assertNull(storage.language.first())
    }

    @Test
    fun clear_cached_user_keeps_other_settings() = runBlocking {
        val storage = newStorage()
        storage.setLanguage(AppLanguage.Ru)
        storage.setLayoutMode(LayoutMode.Grid)
        storage.setIntroSeen()
        storage.setCachedUser(testUser())

        // signOut-семантика (VAL-DATA-008): cached_user стирается,
        // предпочтения (язык/тема/сетка/интро) НЕ тронуты.
        storage.clearCachedUser()

        assertNull(storage.getCachedUser())
        assertEquals(AppLanguage.Ru, storage.getLanguage())
        assertEquals(LayoutMode.Grid, storage.getLayoutMode())
        assertTrue(storage.isIntroSeen())
    }

    @Test
    fun corrupted_storage_reads_as_defaults() = runBlocking {
        val writer = newStorage()
        writer.setLanguage(AppLanguage.Ru)
        writer.setCachedUser(testUser())
        writer.close()
        activeStores.remove(writer)

        // Мусор вместо preferences_pb — порча DataStore сбрасывается в пустое
        // хранилище (ReplaceFileCorruptionHandler), а не крэшится.
        storageFile.toFile().writeBytes("not-a-preferences-file".encodeToByteArray())

        val reader = newStorage()
        assertNull(reader.getLanguage())
        assertNull(reader.getCachedUser())
        assertFalse(reader.isIntroSeen())
    }

    @Test
    fun fromWire_unknown_values_are_null() {
        assertNull(AppLanguage.fromWire(null))
        assertNull(AppLanguage.fromWire("sv"))
        assertNull(AppLanguage.fromWire("xx"))
        assertNull(AppLanguage.fromWire(""))
        assertEquals(AppLanguage.Fr, AppLanguage.fromWire("fr"))
        assertEquals(AppLanguage.Ru, AppLanguage.fromWire("RU"))
        assertEquals(AppLanguage.En, AppLanguage.fromWire("en"))
        assertEquals(AppLanguage.Ru, AppLanguage.fromWire("ru"))

        assertNull(ThemePreference.fromWire(null))
        assertNull(ThemePreference.fromWire("system"))
        assertEquals(ThemePreference.Auto, ThemePreference.fromWire("auto"))
        assertEquals(ThemePreference.Light, ThemePreference.fromWire("light"))
        assertEquals(ThemePreference.Dark, ThemePreference.fromWire("dark"))

        assertNull(LayoutMode.fromWire(null))
        assertNull(LayoutMode.fromWire("gridx"))
        assertEquals(LayoutMode.List, LayoutMode.fromWire("list"))
        assertEquals(LayoutMode.Card, LayoutMode.fromWire("card"))
        assertEquals(LayoutMode.Grid, LayoutMode.fromWire("grid"))
    }

    @Test
    fun applyLegacyHandoffValues_applies_values_and_skips_nulls() = runBlocking {
        val storage = newStorage()
        // Уже существующие настройки не даунгрейдятся: false из handoff
        // не стирает уже увиденное интро; null-значения не перезаписывают.
        storage.setIntroSeen()

        storage.applyLegacyHandoffValues(
            language = AppLanguage.Ru,
            theme = null,
            layoutMode = LayoutMode.Grid,
            introSeen = false,
        )

        assertEquals(AppLanguage.Ru, storage.getLanguage())
        assertNull(storage.getTheme())
        assertEquals(LayoutMode.Grid, storage.getLayoutMode())
        assertTrue(storage.isIntroSeen())
    }

    @Test
    fun applyLegacyHandoffValues_persists_across_instances() = runBlocking {
        val writer = newStorage()
        writer.applyLegacyHandoffValues(
            language = AppLanguage.Ru,
            theme = ThemePreference.Dark,
            layoutMode = LayoutMode.Grid,
            introSeen = true,
        )
        writer.close()
        activeStores.remove(writer)

        val reader = newStorage()
        assertEquals(AppLanguage.Ru, reader.getLanguage())
        assertEquals(ThemePreference.Dark, reader.getTheme())
        assertEquals(LayoutMode.Grid, reader.getLayoutMode())
        assertTrue(reader.isIntroSeen())
    }

    @Test
    fun watering_suggestion_marks_are_per_user_and_plant_and_survive_restart_and_sign_out() = runBlocking {
        val first = newStorage()
        assertNull(first.getWateringSuggestionMark("24", "p1"))
        first.setWateringSuggestionMark("24", "p1", "2026-11-16T09:00:00.000Z e5")
        first.setCachedUser(testUser())
        first.clearCachedUser()
        assertNull(first.getWateringSuggestionMark("24", "p2"))
        assertNull(first.getWateringSuggestionMark("25", "p1"))
        first.close()
        activeStores.remove(first)

        val second = newStorage()
        assertEquals("2026-11-16T09:00:00.000Z e5", second.getWateringSuggestionMark("24", "p1"))
        second.setWateringSuggestionMark("24", "p1", "2026-11-20T09:00:00.000Z e9")
        assertEquals("2026-11-20T09:00:00.000Z e9", second.getWateringSuggestionMark("24", "p1"))
    }
}
