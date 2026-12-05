package site.xmpp.greenthumb.core.storage

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import okio.Path.Companion.toPath
import site.xmpp.greenthumb.core.network.UserDto

/**
 * iOS-actual AppSettings (architecture §4.2): DataStore file
 * `Application Support/settings/greenthumb_settings.preferences_pb`.
 *
 * The file and its directory are excluded from iCloud backup, like the Android file is
 * excluded from Auto Backup: cached_user is account data, and old builds kept the key there.
 * One instance per process (DataStore rule): IosAppGraph builds it once.
 */
public actual class AppSettings actual constructor(appContext: Any) : AppPreferencesStore {
    private val delegate = IosAppSettingsStorage("${applicationSupportDirectory()}/settings")

    actual override suspend fun getLanguage(): AppLanguage? = delegate.getLanguage()

    actual override suspend fun setLanguage(language: AppLanguage) = delegate.setLanguage(language)

    actual override suspend fun clearLanguage() = delegate.clearLanguage()

    actual override suspend fun getLayoutMode(): LayoutMode? = delegate.getLayoutMode()

    actual override suspend fun setLayoutMode(mode: LayoutMode) = delegate.setLayoutMode(mode)

    actual override suspend fun getTheme(): ThemePreference? = delegate.getTheme()

    actual override suspend fun setTheme(theme: ThemePreference) = delegate.setTheme(theme)

    actual override suspend fun isIntroSeen(): Boolean = delegate.isIntroSeen()

    actual override suspend fun setIntroSeen() = delegate.setIntroSeen()

    actual override suspend fun getCachedUser(): UserDto? = delegate.getCachedUser()

    actual override suspend fun setCachedUser(user: UserDto) = delegate.setCachedUser(user)

    actual override suspend fun clearCachedUser() = delegate.clearCachedUser()

    actual override suspend fun isSessionEnded(): Boolean = delegate.isSessionEnded()

    actual override suspend fun setSessionEnded(ended: Boolean) = delegate.setSessionEnded(ended)

    actual override suspend fun getWateringSuggestionMark(userId: String, plantId: String): String? =
        delegate.getWateringSuggestionMark(userId, plantId)

    actual override suspend fun setWateringSuggestionMark(userId: String, plantId: String, mark: String) =
        delegate.setWateringSuggestionMark(userId, plantId, mark)

    actual override fun observeFirstSteps(userId: String): Flow<String?> = delegate.observeFirstSteps(userId)

    actual override suspend fun setFirstSteps(userId: String, value: String) = delegate.setFirstSteps(userId, value)

    actual override suspend fun getPushLanguageSent(userId: String): String? = delegate.getPushLanguageSent(userId)

    actual override suspend fun setPushLanguageSent(userId: String, language: String) =
        delegate.setPushLanguageSent(userId, language)

    actual override suspend fun pushLanguageSyncedUsers(): Set<String> = delegate.pushLanguageSyncedUsers()

    actual override suspend fun getMirroredAppLanguage(): String? = delegate.getMirroredAppLanguage()

    actual override suspend fun setMirroredAppLanguage(tag: String?) = delegate.setMirroredAppLanguage(tag)

    actual override val language: Flow<AppLanguage?> = delegate.language
    actual override val layoutMode: Flow<LayoutMode?> = delegate.layoutMode
    actual override val theme: Flow<ThemePreference?> = delegate.theme
    actual override val introSeen: Flow<Boolean> = delegate.introSeen
    actual override val cachedUser: Flow<UserDto?> = delegate.cachedUser

    actual override suspend fun applyLegacyHandoffValues(
        language: AppLanguage?,
        theme: ThemePreference?,
        layoutMode: LayoutMode?,
        introSeen: Boolean?,
    ) = delegate.applyLegacyHandoffValues(language, theme, layoutMode, introSeen)
}

/** iOS settings store in [directory] (tests pass a temporary directory). */
public class IosAppSettingsStorage(
    private val directory: String,
) : PreferencesAppSettingsCore() {

    override val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun createDataStore(): DataStore<Preferences> {
        createDirectory(directory)
        excludeFromBackup(directory, isDirectory = true)
        val file = "$directory/$DATA_FILE_NAME"
        val store = PreferenceDataStoreFactory.createWithPath(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = scope,
            produceFile = { file.toPath() },
        )
        return BackupExcludedDataStore(store, file)
    }

    private companion object {
        const val DATA_FILE_NAME = "greenthumb_settings.preferences_pb"
    }
}

/**
 * DataStore writes a temp file and renames it over the old one, so a flag set on the file
 * is lost on every write. The directory flag covers the contents; the file flag is set again
 * after each write so the file itself also reports the exclusion.
 */
private class BackupExcludedDataStore(
    private val delegate: DataStore<Preferences>,
    private val file: String,
) : DataStore<Preferences> {
    override val data: Flow<Preferences> = delegate.data

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        delegate.updateData(transform).also { excludeFromBackup(file, isDirectory = false) }
}
