package site.xmpp.greenthumb.ui.screens.smartcam

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import site.xmpp.greenthumb.catalog.CatalogRepository
import site.xmpp.greenthumb.core.platform.CameraShutter
import site.xmpp.greenthumb.core.platform.KeepAcrossRecreation

/**
 * Из чего собран один экран камеры; сравнивается по значению. Пересозданная Activity
 * передаёт новые объекты для тех же запросов, поэтому сами объекты не могут сказать,
 * подходит ли оставленная камера этому экрану.
 */
internal data class SmartCameraSeams(
    val plantId: String?,
    val identify: Boolean,
    val diagnose: Boolean,
    val plantDiagnose: Boolean,
    val journal: Boolean,
    val presetPhoto: Boolean,
)

/**
 * Состояние камеры одного экрана: контроллер со снимком, заметкой и результатом, а также
 * scope, в котором идут его запросы. Оно хранится в ViewModel-store записи навигации,
 * поэтому пересоздание Activity (поворот планшета) собирает новый экран поверх того же
 * состояния: снимок остаётся на экране, запрос в пути не отправляется повторно, а его
 * ответ доходит до нового экрана. [end] закрывает контроллер, удаляет файл снимка и
 * останавливает запрос; следующий экран поверх этого держателя начинает с новой камеры.
 * В новом процессе держателя нет, поэтому старт — видоискатель.
 */
internal class SmartCameraHolder : ViewModel() {
    val shutter = CameraShutter()

    /** Читается контроллером, когда отвечает запрос; верхний экран держит значение актуальным. */
    var catalog: CatalogRepository? = null
    var onModeChange: (SmartCameraMode) -> Unit = {}

    var controller: SmartCameraController? = null
        private set
    private var seams: SmartCameraSeams? = null
    private var scope: CoroutineScope? = null

    /** Последняя форма кадра, о которой сообщила камера, и было ли окно тогда шире высоты. */
    private var frame: Pair<Boolean, Float>? by mutableStateOf(null)

    /** Камера готова в окне широкого или обычного типа ([wide]) и даёт вертикально ориентированный кадр с отношением [aspect] (ширина к высоте). */
    fun frameReported(wide: Boolean, aspect: Float) {
        if (aspect > 0f && aspect.isFinite()) frame = wide to aspect
    }

    /**
     * Форма кадра для широкого или обычного окна ([wide]), пока камера её ещё не сообщила:
     * после поворота, после «Переснять». Сенсор не поворачивается вместе с окном, поэтому
     * окно другой формы показывает последний кадр, повёрнутый на четверть. Null до первого
     * сообщения; тогда экран берёт форму своего окна. Значение переживает [end]: следующая
     * камера этого экрана — то же устройство.
     */
    fun frameAspect(wide: Boolean): Float? = frame?.let { (reportedWide, aspect) -> if (reportedWide == wide) aspect else 1f / aspect }

    /**
     * Контроллер для [seams]: оставленный или новый из [create], если оставленный уже закрыт.
     * [dispatcher] — UI-диспетчер композиции; контроллер не потокобезопасен, поэтому его
     * запросы продолжаются на потоке, который его рисует.
     */
    fun controller(
        seams: SmartCameraSeams,
        dispatcher: CoroutineContext,
        create: (CoroutineScope) -> SmartCameraController,
    ): SmartCameraController {
        controller?.takeIf { this.seams == seams }?.let { return it }
        end()
        val made = CoroutineScope(SupervisorJob() + dispatcher)
        scope = made
        this.seams = seams
        return create(made).also { controller = it }
    }

    /** Scope запросов текущего контроллера. */
    fun requestScope(): CoroutineScope = checkNotNull(scope) { "no camera controller" }

    fun end() {
        controller?.close()
        controller = null
        seams = null
        scope?.cancel()
        scope = null
    }

    override fun onCleared() {
        end()
    }
}

private val cameraHolderFactory = viewModelFactory { initializer { SmartCameraHolder() } }

/**
 * Держатель камеры записи [owner]; без owner он живёт столько же, сколько композиция.
 * Когда состояние камеры сохраняется и когда кончается: [KeepAcrossRecreation].
 */
@Composable
internal fun rememberSmartCameraHolder(owner: ViewModelStoreOwner?, stillOnTop: () -> Boolean): SmartCameraHolder {
    val holder = remember(owner) {
        if (owner == null) SmartCameraHolder() else ViewModelProvider.create(owner.viewModelStore, cameraHolderFactory)[SmartCameraHolder::class]
    }
    KeepAcrossRecreation(holder, ownedByEntry = owner != null, stillOnTop = stillOnTop, end = holder::end)
    return holder
}
