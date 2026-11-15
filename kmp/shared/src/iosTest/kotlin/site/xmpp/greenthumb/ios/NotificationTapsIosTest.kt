package site.xmpp.greenthumb.ios

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Notification taps and their request identifiers (VAL-LINK-018). A cold start can hand the same tap
 * over twice, through `UIScene.ConnectionOptions.notificationResponse` and through `didReceive`: the
 * plant opens once. Any other repeat of an identifier is a new tap and opens the plant again
 * (Android `onNewIntent` parity).
 */
class NotificationTapsIosTest {

    private val payload: Map<Any?, *> = mapOf<Any?, Any?>("plant_id" to "p-1")

    @Test
    fun sameIdentifierAfterConsumeOpensAgain() {
        val links = PendingPlantLink()
        links.handleNotificationTap("req-1", payload, coldStart = false)
        assertEquals("p-1", links.plantId)
        links.consume("p-1")
        links.handleNotificationTap("req-1", payload, coldStart = false)
        assertEquals("p-1", links.plantId)
    }

    @Test
    fun sameIdentifierAfterLeavingTheAppOpensAgain() {
        val links = PendingPlantLink()
        links.handleNotificationTap("req-1", payload, coldStart = false)
        links.consume("p-1")
        links.appLeftForeground()
        links.handleNotificationTap("req-1", payload, coldStart = false)
        assertEquals("p-1", links.plantId)
    }

    @Test
    fun coldStartTapOpensOnceWhenDidReceiveRepeatsIt() {
        val links = PendingPlantLink()
        links.handleNotificationTap("req-1", payload, coldStart = true)
        assertEquals("p-1", links.plantId)
        links.consume("p-1")
        links.handleNotificationTap("req-1", payload, coldStart = false)
        assertNull(links.plantId)
    }

    @Test
    fun coldStartTapOpensOnceWhenDidReceiveCameFirst() {
        val links = PendingPlantLink()
        links.handleNotificationTap("req-1", payload, coldStart = false)
        links.consume("p-1")
        links.handleNotificationTap("req-1", payload, coldStart = true)
        assertNull(links.plantId)
    }

    @Test
    fun aLaterTapAfterTheColdStartCopyOpensAgain() {
        val links = PendingPlantLink()
        links.handleNotificationTap("req-1", payload, coldStart = true)
        links.consume("p-1")
        links.handleNotificationTap("req-1", payload, coldStart = false)
        assertNull(links.plantId)
        links.handleNotificationTap("req-1", payload, coldStart = false)
        assertEquals("p-1", links.plantId)
    }

    @Test
    fun coldStartCopyIsForgottenWhenTheAppLeavesTheForeground() {
        // iOS delivered the cold-start tap only once; a re-tap from Notification Center later is new.
        val links = PendingPlantLink()
        links.handleNotificationTap("req-1", payload, coldStart = true)
        links.consume("p-1")
        links.appLeftForeground()
        links.handleNotificationTap("req-1", payload, coldStart = false)
        assertEquals("p-1", links.plantId)
    }

    @Test
    fun anotherIdentifierAfterAColdStartOpens() {
        val links = PendingPlantLink()
        links.handleNotificationTap("req-1", payload, coldStart = true)
        links.consume("p-1")
        links.handleNotificationTap("req-2", mapOf<Any?, Any?>("plant_id" to "p-2"), coldStart = false)
        assertEquals("p-2", links.plantId)
    }

    @Test
    fun aTapWithoutAPlantKeepsTheWaitingLink() {
        val links = PendingPlantLink()
        links.handleNotificationTap("req-1", payload, coldStart = false)
        links.handleNotificationTap("req-2", mapOf<Any?, Any?>("aps" to emptyMap<String, Any>()), coldStart = false)
        assertEquals("p-1", links.plantId)
    }
}
