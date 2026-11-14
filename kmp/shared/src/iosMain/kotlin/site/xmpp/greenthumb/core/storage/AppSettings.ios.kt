package site.xmpp.greenthumb.core.storage

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import site.xmpp.greenthumb.core.network.UserDto

/**
 * iOS placeholder until m1-ios-storage: the common [PreferencesAppSettingsCore] over an
 * in-memory store, so settings last only for the process.
 */
public actual class AppSettings actual constructor(appContext: Any) : AppPreferencesStore {
    private val delegate = InMemoryAppSettings()

    actual override suspend fun getLanguage(): AppLanguage? = delegate.getLanguage()

    actual override suspend fun setLanguage(language: AppLanguage) = delegate.setLanguage(language)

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

private class InMemoryAppSettings : PreferencesAppSettingsCore() {
    override val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun createDataStore(): DataStore<Preferences> = InMemoryPreferencesStore()
}

private class InMemoryPreferencesStore : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    private val mutex = Mutex()

    override val data: Flow<Preferences> = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        mutex.withLock {
            transform(state.value).toPreferences().also { state.value = it }
        }
}
