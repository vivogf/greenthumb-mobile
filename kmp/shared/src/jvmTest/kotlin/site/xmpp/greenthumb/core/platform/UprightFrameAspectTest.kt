package site.xmpp.greenthumb.core.platform

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Форма кадра камеры, как он стоит на экране: буфер сенсора лежит вдоль длинной стороны сенсора, а сенсор
 * бывает установлен под любым из четырёх углов к естественному положению устройства.
 */
class UprightFrameAspectTest {

    private val lying = 4f / 3f
    private val standing = 3f / 4f

    private fun aspect(sensorDegrees: Int, displayRotation: Int) =
        uprightFrameAspect(bufferWidth = 1600, bufferHeight = 1200, sensorDegrees = sensorDegrees, displayRotation = displayRotation)

    @Test
    fun aSensorAcrossTheNaturalOrientationStandsAtRotation0And180AndLiesAt90And270() {
        // A phone, and a landscape-natural tablet whose sensor is mounted like a phone's (the tablet emulator).
        for (sensor in listOf(90, 270)) {
            assertEquals(standing, aspect(sensor, displayRotation = 0), "sensor $sensor, display 0°")
            assertEquals(lying, aspect(sensor, displayRotation = 1), "sensor $sensor, display 90°")
            assertEquals(standing, aspect(sensor, displayRotation = 2), "sensor $sensor, display 180°")
            assertEquals(lying, aspect(sensor, displayRotation = 3), "sensor $sensor, display 270°")
        }
    }

    @Test
    fun aSensorAlongTheNaturalOrientationLiesAtRotation0And180AndStandsAt90And270() {
        // A tablet whose sensor lies along the long side of its landscape-natural screen.
        for (sensor in listOf(0, 180)) {
            assertEquals(lying, aspect(sensor, displayRotation = 0), "sensor $sensor, display 0°")
            assertEquals(standing, aspect(sensor, displayRotation = 1), "sensor $sensor, display 90°")
            assertEquals(lying, aspect(sensor, displayRotation = 2), "sensor $sensor, display 180°")
            assertEquals(standing, aspect(sensor, displayRotation = 3), "sensor $sensor, display 270°")
        }
    }

    @Test
    fun theBufferSizeGivesTheShape() {
        assertEquals(16f / 9f, uprightFrameAspect(1920, 1080, sensorDegrees = 0, displayRotation = 0))
        assertEquals(9f / 16f, uprightFrameAspect(1920, 1080, sensorDegrees = 90, displayRotation = 0))
        assertEquals(1f, uprightFrameAspect(1080, 1080, sensorDegrees = 90, displayRotation = 0))
    }

    @Test
    fun anUnknownBufferSizeCountsAsTheSensorsFourToThree() {
        for ((width, height) in listOf(0 to 0, 0 to 1200, 1600 to 0, -1 to -1)) {
            assertEquals(lying, uprightFrameAspect(width, height, sensorDegrees = 0, displayRotation = 0), "$width×$height")
            assertEquals(standing, uprightFrameAspect(width, height, sensorDegrees = 90, displayRotation = 0), "$width×$height")
        }
    }
}
