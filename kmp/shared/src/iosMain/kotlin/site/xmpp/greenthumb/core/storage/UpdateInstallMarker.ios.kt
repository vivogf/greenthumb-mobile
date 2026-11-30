package site.xmpp.greenthumb.core.storage

/** iOS never had the Expo app: no install is an update over it. */
public actual fun isUpdateInstall(): Boolean = false
