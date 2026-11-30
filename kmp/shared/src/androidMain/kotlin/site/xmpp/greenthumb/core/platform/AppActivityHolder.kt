package site.xmpp.greenthumb.core.platform

import androidx.activity.ComponentActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Текущая Activity для activity-result-сервисов (пикер изображения Stage 8).
 * Пишется из `MainActivity.onCreate`/`onDestroy`; до регистрации — null, и
 * [pickImage] безопасно возвращает `Cancelled` (никаких падений при
 * пересоздании Activity). Application-контекста ([AppContextHolder]) для
 * `registerForActivityResult` недостаточно — registry живёт на Activity.
 */
object AppActivityHolder {
    private val current = MutableStateFlow<ComponentActivity?>(null)

    var activity: ComponentActivity?
        get() = current.value
        set(value) {
            current.value = value
        }

    /** Каждая Activity, ставшая текущей: запрос, который ждёт через пересоздание, следует за ней. */
    val activities: StateFlow<ComponentActivity?> get() = current
}
