package site.xmpp.greenthumb.core.storage

import androidx.room.Room
import platform.Foundation.NSTemporaryDirectory

/**
 * iOS placeholder until m1-ios-storage: every [open] returns a fresh in-memory database, no file
 * is written, and [exists] is always false.
 */
public actual class PlantDatabases actual constructor(appContext: Any) {
    actual fun open(userId: String): GreenThumbDb {
        // Same userId validation as the file-backed actuals, even though nothing is written.
        plantDatabaseFileName(userId)
        return Room.inMemoryDatabaseBuilder<GreenThumbDb>().openGreenThumb()
    }

    actual fun delete(userId: String) = Unit

    actual fun absolutePath(userId: String): String = NSTemporaryDirectory() + plantDatabaseFileName(userId)

    actual fun exists(userId: String): Boolean = false
}
