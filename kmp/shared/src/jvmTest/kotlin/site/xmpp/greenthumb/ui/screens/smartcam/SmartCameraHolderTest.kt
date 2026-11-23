package site.xmpp.greenthumb.ui.screens.smartcam

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import site.xmpp.greenthumb.core.platform.CameraStatus
import site.xmpp.greenthumb.core.platform.PickResult

/**
 * [SmartCameraHolder] без экрана: когда хранитель отдаёт прежнюю камеру, а когда закрывает её и создаёт новую,
 * и какую форму кадра он помнит между привязкой камеры и её готовностью.
 */
class SmartCameraHolderTest {

    private val plantless = SmartCameraSeams(
        plantId = null,
        identify = true,
        diagnose = true,
        plantDiagnose = false,
        journal = false,
        presetPhoto = false,
    )

    private class World {
        val deleted = mutableListOf<String>()
        val scopes = mutableListOf<CoroutineScope>()
        var created = 0

        fun create(scope: CoroutineScope): SmartCameraController {
            created++
            scopes += scope
            val shot = created
            return SmartCameraController(
                initialMode = SmartCameraMode.Plant,
                identifier = null,
                diagnoser = null,
                pick = { PickResult.Cancelled },
                preparePlant = { it },
                prepareDisease = { it },
                catalog = { null },
                capture = { PickResult.Picked(byteArrayOf(1, 2, 3), capturePath = "/shots/$shot.jpg") },
                deleteCapture = { deleted += it },
            )
        }
    }

    private fun SmartCameraHolder.shoot() {
        val controller = controller!!
        controller.onCameraStatus(CameraStatus.Ready(hasFlash = false))
        controller.shutter(requestScope())
        assertEquals(SmartCameraPhase.Captured, controller.phase, "the shot is on the after-shot screen")
    }

    @Test
    fun theSameSeamsGetTheKeptControllerAndNothingIsCreatedAgain() {
        val world = World()
        val holder = SmartCameraHolder()
        val first = holder.controller(plantless, Dispatchers.Unconfined, world::create)
        holder.shoot()

        // A recreated Activity builds an equal value from new request objects.
        val again = holder.controller(plantless.copy(), Dispatchers.Unconfined, world::create)

        assertSame(first, again)
        assertEquals(1, world.created)
        assertEquals(SmartCameraPhase.Captured, again.phase)
        assertTrue(world.deleted.isEmpty(), "the kept shot stays: ${world.deleted}")
        assertTrue(world.scopes.single().isActive)
    }

    @Test
    fun changedSeamsCloseTheKeptControllerDeleteItsShotAndStartANewCamera() {
        val world = World()
        val holder = SmartCameraHolder()
        val first = holder.controller(plantless, Dispatchers.Unconfined, world::create)
        holder.shoot()
        val firstScope = holder.requestScope()

        val second = holder.controller(plantless.copy(plantId = "p1", plantDiagnose = true), Dispatchers.Unconfined, world::create)

        assertNotSame(first, second)
        assertSame(second, holder.controller)
        assertEquals(2, world.created)
        assertEquals(listOf("/shots/1.jpg"), world.deleted, "the shot of the closed camera is deleted")
        assertFalse(firstScope.isActive, "the requests of the closed camera are stopped")
        assertEquals(SmartCameraPhase.Viewfinder, first.phase)
        first.selectMode(SmartCameraMode.Disease)
        assertEquals(SmartCameraMode.Plant, first.mode, "the closed controller takes no more input")
        assertEquals(SmartCameraPhase.Viewfinder, second.phase, "the new camera starts on the viewfinder")
        assertNotSame(firstScope, holder.requestScope())
        assertTrue(holder.requestScope().isActive)
    }

    @Test
    fun everySeamCountsAsAChange() {
        val variants = listOf(
            plantless.copy(plantId = "p1"),
            plantless.copy(identify = false),
            plantless.copy(diagnose = false),
            plantless.copy(plantDiagnose = true),
            plantless.copy(journal = true),
            plantless.copy(presetPhoto = true),
        )
        for (variant in variants) {
            val world = World()
            val holder = SmartCameraHolder()
            val first = holder.controller(plantless, Dispatchers.Unconfined, world::create)
            assertNotSame(first, holder.controller(variant, Dispatchers.Unconfined, world::create), "$variant")
            assertEquals(2, world.created, "$variant")
        }
    }

    @Test
    fun theHolderKnowsNoFrameShapeUntilTheCameraReportsOne() {
        val holder = SmartCameraHolder()
        assertNull(holder.frameAspect(wide = true))
        assertNull(holder.frameAspect(wide = false))
    }

    @Test
    fun theReportedFrameShapeIsKeptForTheSameWindowShapeAndTurnedForTheOther() {
        val holder = SmartCameraHolder()
        holder.frameReported(wide = true, aspect = 3f / 4f)
        assertEquals(3f / 4f, holder.frameAspect(wide = true))
        assertEquals(4f / 3f, holder.frameAspect(wide = false)!!, 0.0001f)

        // The camera of the turned window reports its own shape; that one counts from then on.
        holder.frameReported(wide = false, aspect = 16f / 9f)
        assertEquals(16f / 9f, holder.frameAspect(wide = false))
        assertEquals(9f / 16f, holder.frameAspect(wide = true)!!, 0.0001f)
    }

    @Test
    fun theFrameShapeOutlivesTheEndOfACamera() {
        val world = World()
        val holder = SmartCameraHolder()
        holder.controller(plantless, Dispatchers.Unconfined, world::create)
        holder.frameReported(wide = true, aspect = 3f / 4f)

        holder.end()

        assertNull(holder.controller)
        assertEquals(3f / 4f, holder.frameAspect(wide = true), "the sensor is still mounted the same way")
    }

    @Test
    fun aShapeThatIsNotAPositiveNumberIsNotKept() {
        val holder = SmartCameraHolder()
        holder.frameReported(wide = true, aspect = 3f / 4f)
        for (bad in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) holder.frameReported(wide = false, aspect = bad)
        assertEquals(3f / 4f, holder.frameAspect(wide = true))
    }
}
