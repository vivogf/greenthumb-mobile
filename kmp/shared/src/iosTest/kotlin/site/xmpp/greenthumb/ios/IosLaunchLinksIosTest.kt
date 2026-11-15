package site.xmpp.greenthumb.ios

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSJSONSerialization
import platform.Foundation.NSNumber
import platform.Foundation.create

/**
 * Notification taps and URL links (architecture §4.1, §11; VAL-LINK-002): `plant_id` is a string or a
 * number like Android `extractPlantId` (`MainActivity.kt:126`), and only `<scheme>://plant/<id>` opens a plant.
 */
class IosLaunchLinksIosTest {

    /** `userInfo` as iOS builds it from an APNs payload: JSON parsed by Foundation. */
    @OptIn(BetaInteropApi::class, kotlinx.cinterop.ExperimentalForeignApi::class)
    private fun payload(json: String): Map<Any?, *> {
        val bytes = json.encodeToByteArray()
        val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
        @Suppress("UNCHECKED_CAST")
        return NSJSONSerialization.JSONObjectWithData(data, 0u, null) as Map<Any?, *>
    }

    @Test
    fun stringPlantIdOpensThePlant() {
        assertEquals("123", plantIdFromNotification(mapOf("plant_id" to "123")))
        assertEquals("123", plantIdFromNotification(payload("""{"aps":{},"plant_id":"123"}""")))
    }

    @Test
    fun stringPlantIdIsTrimmed() {
        assertEquals("abc-1", plantIdFromNotification(mapOf("plant_id" to "  abc-1 ")))
    }

    @Test
    fun numberPlantIdHasNoFraction() {
        assertEquals("123", plantIdFromNotification(mapOf("plant_id" to NSNumber(int = 123))))
        assertEquals("123", plantIdFromNotification(mapOf("plant_id" to NSNumber(longLong = 123L))))
        assertEquals("123", plantIdFromNotification(mapOf("plant_id" to NSNumber(double = 123.0))))
        assertEquals("123", plantIdFromNotification(payload("""{"aps":{},"plant_id":123}""")))
        assertEquals("1.5", plantIdFromNotification(mapOf("plant_id" to NSNumber(double = 1.5))))
    }

    @Test
    fun kotlinNumberPlantIdHasNoFraction() {
        assertEquals("42", plantIdFromNotification(mapOf("plant_id" to 42)))
        assertEquals("42", plantIdFromNotification(mapOf("plant_id" to 42.0)))
    }

    @Test
    fun payloadsWithoutAUsablePlantIdGiveNothing() {
        // M3-P2 population (validation contract).
        assertNull(plantIdFromNotification(payload("""{"aps":{}}""")))
        assertNull(plantIdFromNotification(payload("""{"aps":{},"plant_id":""}""")))
        assertNull(plantIdFromNotification(payload("""{"aps":{},"plant_id":"   "}""")))
        assertNull(plantIdFromNotification(payload("""{"aps":{},"plant_id":true}""")))
        assertNull(plantIdFromNotification(payload("""{"aps":{},"plant_id":{"id":1}}""")))
        assertNull(plantIdFromNotification(payload("""{"aps":{},"plant_id":null}""")))
        assertNull(plantIdFromNotification(mapOf("plant_id" to NSNumber(bool = true))))
        assertNull(plantIdFromNotification(mapOf("plant_id" to NSNumber(bool = false))))
        assertNull(plantIdFromNotification(mapOf("plant_id" to true)))
        assertNull(plantIdFromNotification(mapOf("plant_id" to listOf("1"))))
        assertNull(plantIdFromNotification(emptyMap<Any?, Any?>()))
    }

    @Test
    fun plantUrlOpensThePlant() {
        assertEquals("123", plantIdFromUrl("greenthumbdebug://plant/123", listOf("greenthumbdebug")))
        assertEquals(
            "00000000-0000-4000-8000-000000000000",
            plantIdFromUrl("greenthumb://plant/00000000-0000-4000-8000-000000000000", listOf("greenthumb")),
        )
        // Schemes are case-insensitive.
        assertEquals("7", plantIdFromUrl("GreenThumbDebug://plant/7", listOf("greenthumbdebug")))
    }

    @Test
    fun otherUrlsOnlyOpenTheApp() {
        val schemes = listOf("greenthumbdebug")
        // M3-P1 population (validation contract).
        assertNull(plantIdFromUrl("greenthumbdebug://plant/", schemes))
        assertNull(plantIdFromUrl("greenthumbdebug://plant", schemes))
        assertNull(plantIdFromUrl("greenthumbdebug://unknown/1", schemes))
        assertNull(plantIdFromUrl("greenthumbdebug://", schemes))
        assertNull(plantIdFromUrl("greenthumbdebug://plant/1/2", schemes))
        assertNull(plantIdFromUrl("greenthumbdebug://plant/%3Fx%3D1", schemes))
        assertNull(plantIdFromUrl("greenthumbdebug://plant/1?x=1", schemes))
        assertNull(plantIdFromUrl("greenthumbdebug://plant/1#x", schemes))
        assertNull(plantIdFromUrl("greenthumbdebug:plant/1", schemes))
        // Another configuration's scheme or a web link.
        assertNull(plantIdFromUrl("greenthumb://plant/1", schemes))
        assertNull(plantIdFromUrl("https://plant/1", schemes))
        assertNull(plantIdFromUrl("", schemes))
    }

    @Test
    fun pendingLinkIsUsedOnce() {
        val links = PendingPlantLink()
        links.open("p-1")
        assertEquals("p-1", links.plantId)
        links.consume("p-1")
        assertNull(links.plantId)
    }

    @Test
    fun consumingAnOlderLinkKeepsTheNewerOne() {
        val links = PendingPlantLink()
        links.open("p-1")
        links.open("p-2")
        links.consume("p-1")
        assertEquals("p-2", links.plantId)
    }

    @Test
    fun aLinkWithoutAPlantKeepsTheWaitingOne() {
        val links = PendingPlantLink()
        links.open("p-1")
        links.handleNotification(mapOf("aps" to emptyMap<String, Any>()))
        links.handleUrl("greenthumbdebug://unknown/1", listOf("greenthumbdebug"))
        assertEquals("p-1", links.plantId)
        links.handleUrl("greenthumbdebug://plant/p-3", listOf("greenthumbdebug"))
        assertEquals("p-3", links.plantId)
        links.handleNotification(mapOf("plant_id" to "p-4"))
        assertEquals("p-4", links.plantId)
    }
}
