package site.xmpp.greenthumb.data

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * VAL-APP-101: живая отправка и досылка подтверждаются одними хелперами, а не копиями.
 * Поведение проверяют остальные тесты репозитория; этот следит только, чтобы копии не вернулись.
 */
class PlantRepositoryShapeTest {
    private val source = File("src/commonMain/kotlin/site/xmpp/greenthumb/data/PlantRepository.kt").readText()

    private fun count(text: String): Int = Regex(Regex.escape(text)).findAll(source).count()

    @Test
    fun addUpdateAndDeleteConfirmThroughOneHelperEach() {
        for (name in listOf("confirmAdd", "confirmUpdate", "confirmDelete")) {
            assertEquals(1, count("private suspend fun $name("), name)
            // Живой путь (runOptimistic onSuccess) и досылка (sendOne).
            assertTrue(count(name) >= 3, name)
        }
        assertEquals(1, count("replacePlantDropPending(localId,"))
    }

    @Test
    fun oneDrainLoopAndOneHeldThrow() {
        assertFalse("drainAll" in source)
        assertFalse("drainBefore" in source)
        assertEquals(1, count("while (true)"))
        assertEquals(1, count("private fun throwIfHeld("))
        assertEquals(0, count("Held -> throw"))
        assertEquals(0, count("throw older.cause"))
        assertFalse("keepForReplay(" in source)
    }

    @Test
    fun missingCachedPlantHasOneMessage() {
        assertEquals(1, count("is not in the local cache"))
    }
}
