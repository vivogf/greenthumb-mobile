package site.xmpp.greenthumb.core.platform

/**
 * iOS placeholder until m3-notifications: no permission request and no server call.
 * [requestSubscribe] answers [PushOutcome.Denied], so the enable-notifications screen shows its
 * hint and continues; the Profile switch reads off.
 */
public actual open class PushTokens {
    public actual constructor() : this(null)

    public actual constructor(@Suppress("UNUSED_PARAMETER") subscriptions: PushSubscriptions?)

    public actual open suspend fun requestSubscribe(language: String): PushOutcome = PushOutcome.Denied

    public actual open suspend fun subscriptionStatus(): Boolean = false

    public actual open suspend fun unsubscribe() = Unit

    public actual open suspend fun sendLocalTestNotification() = Unit
}
