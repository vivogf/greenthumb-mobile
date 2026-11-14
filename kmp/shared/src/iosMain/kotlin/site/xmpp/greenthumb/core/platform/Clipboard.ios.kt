package site.xmpp.greenthumb.core.platform

/** iOS placeholder until m1-auth-flows: copying does nothing yet. */
public actual object Clipboard {
    public actual fun copy(value: String) = Unit
}
