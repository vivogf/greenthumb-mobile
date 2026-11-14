package site.xmpp.greenthumb.core.storage

import androidx.room.Room
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager

/**
 * iOS-actual: `Application Support/databases/plants_${userId}.db` (absolute path for Room,
 * BundledSQLiteDriver from [openGreenThumb]).
 */
public actual class PlantDatabases actual constructor(appContext: Any) {
    private val delegate = IosPlantDatabases("${applicationSupportDirectory()}/databases")

    actual fun open(userId: String): GreenThumbDb = delegate.open(userId)

    actual fun delete(userId: String) = delegate.delete(userId)

    actual fun absolutePath(userId: String): String = delegate.absolutePath(userId)

    actual fun exists(userId: String): Boolean = delegate.exists(userId)
}

/**
 * Per-account databases in [directory] (tests pass a temporary directory).
 * The caller owns and closes the instance before [delete].
 */
public class IosPlantDatabases(
    private val directory: String,
) {
    public fun open(userId: String): GreenThumbDb {
        val path = absolutePath(userId)
        createDirectory(directory)
        return Room.databaseBuilder<GreenThumbDb>(name = path).openGreenThumb()
    }

    /** Removes the db with its `-wal` / `-shm` / `-journal` files and the `.lck` lock file. */
    @OptIn(ExperimentalForeignApi::class)
    public fun delete(userId: String) {
        val names = plantDatabaseRelatedFileNames(userId) + (plantDatabaseFileName(userId) + ".lck")
        names.forEach { name -> NSFileManager.defaultManager.removeItemAtPath("$directory/$name", null) }
    }

    public fun absolutePath(userId: String): String = "$directory/${plantDatabaseFileName(userId)}"

    public fun exists(userId: String): Boolean = NSFileManager.defaultManager.fileExistsAtPath(absolutePath(userId))
}
