@file:OptIn(ExperimentalForeignApi::class)

package site.xmpp.greenthumb.core.storage

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSFileManager
import platform.Foundation.NSNumber
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppSettingsIosTest {
    private val dir = NSTemporaryDirectory() + "gt-settings-" + NSUUID().UUIDString
    private val file = "$dir/greenthumb_settings.preferences_pb"

    @AfterTest
    fun cleanUp() {
        NSFileManager.defaultManager.removeItemAtPath(dir, null)
    }

    @Test
    fun settingsFileAndItsDirectoryAreExcludedFromBackup() = runBlocking {
        val settings = IosAppSettingsStorage(dir)
        settings.setLanguage(AppLanguage.Ru)
        assertTrue(NSFileManager.defaultManager.fileExistsAtPath(file))
        assertTrue(isExcludedFromBackup(dir, isDirectory = true), "directory not excluded")
        assertTrue(isExcludedFromBackup(file, isDirectory = false), "file not excluded after first write")

        // DataStore replaces the file on every write (temp file + rename).
        settings.setTheme(ThemePreference.Dark)
        assertTrue(isExcludedFromBackup(file, isDirectory = false), "file not excluded after rewrite")
        settings.close()
    }

    @Test
    fun valuesAreReadBackFromTheFile() = runBlocking {
        val settings = IosAppSettingsStorage(dir)
        settings.setLanguage(AppLanguage.Ru)
        settings.setIntroSeen()
        assertEquals(AppLanguage.Ru, settings.getLanguage())
        assertTrue(settings.isIntroSeen())
        settings.close()
    }

    private fun isExcludedFromBackup(path: String, isDirectory: Boolean): Boolean {
        val url = NSURL.fileURLWithPath(path, isDirectory = isDirectory)
        val values = url.resourceValuesForKeys(listOf(NSURLIsExcludedFromBackupKey), null)
        return (values?.get(NSURLIsExcludedFromBackupKey) as? NSNumber)?.boolValue == true
    }
}
