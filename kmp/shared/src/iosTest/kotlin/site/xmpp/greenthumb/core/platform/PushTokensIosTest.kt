package site.xmpp.greenthumb.core.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import site.xmpp.greenthumb.ios.IosNotificationCenter
import site.xmpp.greenthumb.ios.IosPushOffFlag
import site.xmpp.greenthumb.ios.LocalNotification
import site.xmpp.greenthumb.ios.NotificationAuthorization
import site.xmpp.greenthumb.ios.notificationAuthorizationOf

/**
 * iOS push without APNs/FCM (architecture §8.3, §11): the switch follows the notification permission minus the
 * local "turned off" flag, and nothing goes to the server.
 */
class PushTokensIosTest {

    private class FakeCenter(
        var status: NotificationAuthorization,
        private val grantOnRequest: Boolean = true,
        private val failure: String? = null,
    ) : IosNotificationCenter {
        var requests = 0
        val scheduled = mutableListOf<LocalNotification>()

        override suspend fun authorization(): NotificationAuthorization = status

        override suspend fun requestAuthorization(): Boolean {
            requests++
            failure?.let { error(it) }
            // iOS shows the prompt only while the status is not determined.
            if (status == NotificationAuthorization.NotDetermined) {
                status = if (grantOnRequest) NotificationAuthorization.Granted else NotificationAuthorization.Denied
            }
            return status == NotificationAuthorization.Granted
        }

        override suspend fun schedule(notification: LocalNotification) {
            scheduled += notification
        }
    }

    private class MemoryFlag(override var turnedOff: Boolean = false) : IosPushOffFlag

    @Test
    fun allowOnThePromptSubscribesLocally() = runTest {
        val center = FakeCenter(NotificationAuthorization.NotDetermined)
        val push = PushTokens(center, MemoryFlag())
        assertIs<PushOutcome.Subscribed>(push.requestSubscribe("en"))
        assertEquals(1, center.requests)
        assertTrue(push.subscriptionStatus())
    }

    @Test
    fun denyOnThePromptGivesDenied() = runTest {
        val center = FakeCenter(NotificationAuthorization.NotDetermined, grantOnRequest = false)
        val push = PushTokens(center, MemoryFlag())
        assertEquals(PushOutcome.Denied, push.requestSubscribe("ru"))
        assertFalse(push.subscriptionStatus())
    }

    @Test
    fun deniedEarlierStaysDenied() = runTest {
        val push = PushTokens(FakeCenter(NotificationAuthorization.Denied), MemoryFlag())
        assertEquals(PushOutcome.Denied, push.requestSubscribe("en"))
        assertFalse(push.subscriptionStatus())
    }

    @Test
    fun switchFollowsThePermission() = runTest {
        assertTrue(PushTokens(FakeCenter(NotificationAuthorization.Granted), MemoryFlag()).subscriptionStatus())
        assertFalse(PushTokens(FakeCenter(NotificationAuthorization.NotDetermined), MemoryFlag()).subscriptionStatus())
        assertFalse(PushTokens(FakeCenter(NotificationAuthorization.Denied), MemoryFlag()).subscriptionStatus())
    }

    @Test
    fun turningOffKeepsTheSwitchOffWhilePermissionStaysGranted() = runTest {
        val flag = MemoryFlag()
        val center = FakeCenter(NotificationAuthorization.Granted)
        PushTokens(center, flag).unsubscribe()
        assertTrue(flag.turnedOff)
        // A new instance stands for a relaunch: the flag is what survives.
        assertFalse(PushTokens(center, flag).subscriptionStatus())
    }

    @Test
    fun turningOnAgainNeedsNoPromptAndClearsTheFlag() = runTest {
        val flag = MemoryFlag(turnedOff = true)
        val center = FakeCenter(NotificationAuthorization.Granted)
        val push = PushTokens(center, flag)
        assertIs<PushOutcome.Subscribed>(push.requestSubscribe("en"))
        assertEquals(0, center.requests)
        assertFalse(flag.turnedOff)
        assertTrue(push.subscriptionStatus())
    }

    @Test
    fun deniedWhileTurnedOffKeepsTheFlag() = runTest {
        val flag = MemoryFlag(turnedOff = true)
        val push = PushTokens(FakeCenter(NotificationAuthorization.Denied), flag)
        assertEquals(PushOutcome.Denied, push.requestSubscribe("en"))
        assertTrue(flag.turnedOff)
    }

    @Test
    fun aFailingRequestGivesError() = runTest {
        val center = FakeCenter(NotificationAuthorization.NotDetermined, failure = "Notifications are not allowed")
        val outcome = PushTokens(center, MemoryFlag()).requestSubscribe("en")
        assertEquals(PushOutcome.Error("Notifications are not allowed"), outcome)
    }

    @Test
    fun testNotificationIsScheduledWithoutPlantId() = runTest {
        val center = FakeCenter(NotificationAuthorization.Granted)
        PushTokens(center, MemoryFlag()).sendLocalTestNotification()
        val sent = center.scheduled.single()
        assertEquals("GreenThumb 💚", sent.title)
        assertEquals("Уведомления работают! 🌿", sent.body)
        assertEquals(5.0, sent.afterSeconds)
        assertTrue(sent.userInfo.isEmpty())
    }

    @Test
    fun everyTestNotificationGetsItsOwnId() = runTest {
        val center = FakeCenter(NotificationAuthorization.Granted)
        val push = PushTokens(center, MemoryFlag())
        push.sendLocalTestNotification()
        push.sendLocalTestNotification()
        val ids = center.scheduled.map { it.id }
        assertEquals(2, ids.toSet().size)
        assertTrue(ids.all { it.startsWith("gt-test-") })
    }

    @Test
    fun testNotificationFailsVisiblyWithoutThePermission() = runTest {
        // Revoked in iOS Settings while Profile is open: Profile must show its error, not "Test sent".
        for (status in listOf(NotificationAuthorization.Denied, NotificationAuthorization.NotDetermined)) {
            val center = FakeCenter(status)
            val push = PushTokens(center, MemoryFlag(), deniedMessage = { "Turn notifications on" })
            val error = assertFailsWith<IllegalStateException> { push.sendLocalTestNotification() }
            assertEquals("Turn notifications on", error.message)
            assertTrue(center.scheduled.isEmpty())
        }
    }

    @Test
    fun authorizationStatusMapping() {
        assertEquals(NotificationAuthorization.NotDetermined, notificationAuthorizationOf(0))
        assertEquals(NotificationAuthorization.Denied, notificationAuthorizationOf(1))
        assertEquals(NotificationAuthorization.Granted, notificationAuthorizationOf(2))
        // Provisional and ephemeral deliver notifications too.
        assertEquals(NotificationAuthorization.Granted, notificationAuthorizationOf(3))
        assertEquals(NotificationAuthorization.Granted, notificationAuthorizationOf(4))
        assertEquals(NotificationAuthorization.Denied, notificationAuthorizationOf(99))
    }
}
