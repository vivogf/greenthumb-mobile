package site.xmpp.greenthumb.core.platform

/**
 * iOS placeholder until m2-qr-secure: a blank (all light) grid of a version-1 code with its
 * quiet zone, so the QR screen renders without crashing. It encodes nothing.
 */
public actual fun encodeQr(text: String): QrMatrix {
    val size = 21 + 2 * QR_QUIET_ZONE_MODULES
    return QrMatrix(size, BooleanArray(size * size))
}
