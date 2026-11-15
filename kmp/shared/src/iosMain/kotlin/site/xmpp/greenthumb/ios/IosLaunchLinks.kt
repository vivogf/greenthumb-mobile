package site.xmpp.greenthumb.ios

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.floor
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import platform.Foundation.NSBundle
import platform.Foundation.NSNumber

/**
 * Plant links from notification taps and `<scheme>://plant/<id>` URLs (architecture §4.1), the iOS
 * mirror of Android `MainActivity.launchPlantId`. Swift (`NotificationDelegate`, `SceneDelegate`) calls
 * the handlers on the main thread; [MainViewController] feeds [pendingPlantId] into `App(launchPlantId)`.
 *
 * The common nav graph opens the plant only when there is an account (SignedIn or Offline), so a link
 * never bypasses sign-in or the update screen: it waits here until then. A link without a usable plant
 * id only opens the app and keeps a link that is still waiting (Android `onNewIntent` parity).
 */
public object IosLaunchLinks {
    private val links = PendingPlantLink()

    /** URL schemes of this build from Info.plist: `greenthumbdebug` in Debug, `greenthumb` in Release. */
    private val appUrlSchemes: List<String> by lazy {
        (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleURLTypes") as? List<*>).orEmpty()
            .flatMap { type -> ((type as? Map<*, *>)?.get("CFBundleURLSchemes") as? List<*>).orEmpty() }
            .filterIsInstance<String>()
    }

    /** Read in composition: a new link recomposes `App`. */
    public val pendingPlantId: String? get() = links.plantId

    public fun openPlant(id: String) {
        links.open(id)
    }

    /** The nav graph used [id] (opened it or rejected it). A newer link that arrived meanwhile stays. */
    public fun consume(id: String?) {
        links.consume(id)
    }

    public fun handleNotification(userInfo: Map<Any?, *>) {
        links.handleNotification(userInfo)
    }

    public fun handleUrl(url: String) {
        links.handleUrl(url, appUrlSchemes)
    }
}

/** The waiting plant id, used once. Compose state, so the UI sees each new link. */
internal class PendingPlantLink {
    var plantId: String? by mutableStateOf(null)
        private set

    fun open(id: String) {
        id.trim().takeIf { it.isNotEmpty() }?.let { plantId = it }
    }

    fun consume(id: String?) {
        if (id != null && plantId == id) plantId = null
    }

    fun handleNotification(userInfo: Map<Any?, *>) {
        plantIdFromNotification(userInfo)?.let(::open)
    }

    fun handleUrl(url: String, schemes: List<String>) {
        plantIdFromUrl(url, schemes)?.let(::open)
    }
}

private const val PLANT_ID_KEY = "plant_id"
private const val PLANT_PATH = "plant/"

/** Server plant ids are UUIDs or digits. Anything else (`/`, `?`, `%`, `#`) is not a plant link. */
private val PLANT_ID = Regex("[A-Za-z0-9_-]{1,128}")

/**
 * `plant_id` of a notification payload: a trimmed non-empty string, or a number without a `.0` tail
 * (Android `extractPlantId`). A JSON boolean arrives as an `NSNumber` too and is not an id.
 */
internal fun plantIdFromNotification(userInfo: Map<Any?, *>): String? = when (val value = userInfo[PLANT_ID_KEY]) {
    is String -> value.trim().takeIf { it.isNotEmpty() }
    is NSNumber -> nsNumberToPlantId(value)
    is Boolean -> null
    is Number -> numberToPlantId(value.toDouble(), isFraction = value is Double || value is Float, whole = value.toLong())
    else -> null
}

@OptIn(ExperimentalForeignApi::class)
private fun nsNumberToPlantId(value: NSNumber): String? = when (value.objCType?.toKString()) {
    // `c` is what NSNumber(bool:) and a parsed JSON true/false report; `B` is C99 bool.
    "c", "B", null -> null
    "f", "d" -> numberToPlantId(value.doubleValue, isFraction = true, whole = value.longLongValue)
    else -> value.stringValue
}

private fun numberToPlantId(double: Double, isFraction: Boolean, whole: Long): String = when {
    !isFraction -> whole.toString()
    double.isFinite() && double == floor(double) -> double.toLong().toString()
    else -> double.toString()
}

/** `<scheme>://plant/<id>` with one of [schemes] (any case); anything else is not a plant link. */
internal fun plantIdFromUrl(url: String, schemes: List<String>): String? {
    val separator = url.indexOf("://")
    if (separator <= 0) return null
    val scheme = url.substring(0, separator)
    if (schemes.none { it.equals(scheme, ignoreCase = true) }) return null
    val path = url.substring(separator + 3)
    if (!path.startsWith(PLANT_PATH)) return null
    return path.removePrefix(PLANT_PATH).takeIf { PLANT_ID.matches(it) }
}
