package site.xmpp.greenthumb.core.storage

/** iOS never had the Expo app, so there is no handoff file to read. */
public actual class LegacyHandoff actual constructor(appContext: Any) : HandoffSource {
    actual override fun readHandoff(): HandoffPayload? = null

    actual override fun clearHandoff() = Unit
}
