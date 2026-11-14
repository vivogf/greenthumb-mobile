@file:OptIn(ExperimentalForeignApi::class)

package site.xmpp.greenthumb.core.storage

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlantDatabasesIosTest {
    private val dir = NSTemporaryDirectory() + "gt-db-" + NSUUID().UUIDString
    private val fm = NSFileManager.defaultManager

    @AfterTest
    fun cleanUp() {
        fm.removeItemAtPath(dir, null)
    }

    @Test
    fun eachAccountGetsItsOwnFileInTheDirectory() {
        val dbs = IosPlantDatabases(dir)
        val a = dbs.absolutePath("101")
        val b = dbs.absolutePath("202")
        assertNotEquals(a, b)
        assertEquals("$dir/plants_101.db", a)
        assertEquals("$dir/plants_202.db", b)
    }

    @Test
    fun openCreatesTheAccountFileAndDataPersists() = runBlocking {
        val dbs = IosPlantDatabases(dir)
        assertFalse(dbs.exists("101"))
        val db = dbs.open("101")
        db.syncMeta().upsert(SyncMetaEntity(key = "k", updatedAtMillis = 42L))
        db.close()
        assertTrue(dbs.exists("101"))
        assertFalse(dbs.exists("202"))
        val again = dbs.open("101")
        assertEquals(42L, again.syncMeta().get("k")?.updatedAtMillis)
        again.close()
    }

    @Test
    fun deleteRemovesDbWalShmJournalAndLockButNotOtherAccounts() = runBlocking {
        val dbs = IosPlantDatabases(dir)
        val db = dbs.open("101")
        db.syncMeta().upsert(SyncMetaEntity(key = "k", updatedAtMillis = 42L))
        db.close()
        val siblings = plantDatabaseRelatedFileNames("101") + "plants_101.db.lck"
        siblings.forEach { name ->
            val path = "$dir/$name"
            if (!fm.fileExistsAtPath(path)) assertTrue(fm.createFileAtPath(path, null, null))
        }
        val other = dbs.open("202")
        other.syncMeta().upsert(SyncMetaEntity(key = "k", updatedAtMillis = 7L))
        other.close()

        dbs.delete("101")

        siblings.forEach { name -> assertFalse(fm.fileExistsAtPath("$dir/$name"), "$name left behind") }
        assertFalse(dbs.exists("101"))
        assertTrue(dbs.exists("202"))
        val reopened = dbs.open("101")
        assertNull(reopened.syncMeta().get("k"))
        reopened.close()
    }

    @Test
    fun actualKeepsDatabasesInApplicationSupport() {
        assertTrue(PlantDatabases(Any()).absolutePath("1").endsWith("/Library/Application Support/databases/plants_1.db"))
    }

    @Test
    fun deleteOfMissingAccountIsANoOp() {
        IosPlantDatabases(dir).delete("303")
    }
}
