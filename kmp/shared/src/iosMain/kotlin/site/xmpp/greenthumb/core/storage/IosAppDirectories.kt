@file:OptIn(ExperimentalForeignApi::class)

package site.xmpp.greenthumb.core.storage

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask
import platform.Foundation.numberWithBool

/** `Library/Application Support` of the app container (created if missing). */
internal fun applicationSupportDirectory(): String =
    NSFileManager.defaultManager.URLForDirectory(
        directory = NSApplicationSupportDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    )?.path ?: error("Application Support directory is not available")

internal fun createDirectory(path: String) {
    NSFileManager.defaultManager.createDirectoryAtPath(
        path,
        withIntermediateDirectories = true,
        attributes = null,
        error = null,
    )
}

/** Sets NSURLIsExcludedFromBackupKey (iCloud / Finder backup); false if iOS refused. */
internal fun excludeFromBackup(path: String, isDirectory: Boolean): Boolean =
    NSURL.fileURLWithPath(path, isDirectory = isDirectory)
        .setResourceValue(NSNumber.numberWithBool(true), forKey = NSURLIsExcludedFromBackupKey, error = null)
