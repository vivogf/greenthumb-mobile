package site.xmpp.greenthumb.core.platform

/** iOS placeholder until m3-firebase-killswitch: fail-open, the kill switch is never active. */
public actual open class RemoteKillSwitch {
    public actual constructor()

    public actual open suspend fun fetchMinimumSupportedBuild(): Long = DEFAULT_MIN_SUPPORTED_BUILD
}
