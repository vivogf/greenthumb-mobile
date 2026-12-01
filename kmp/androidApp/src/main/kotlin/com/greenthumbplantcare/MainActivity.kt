package com.greenthumbplantcare

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import com.greenthumbplantcare.widget.AndroidHomeWidgets
import kotlin.math.floor
import site.xmpp.greenthumb.App
import site.xmpp.greenthumb.core.platform.AppActivityHolder
import site.xmpp.greenthumb.data.export.AndroidDataFiles
import site.xmpp.greenthumb.data.export.AndroidImportFiles
import site.xmpp.greenthumb.data.export.DataTransfer
import site.xmpp.greenthumb.core.platform.AppLocale
import site.xmpp.greenthumb.core.platform.Connectivity
import site.xmpp.greenthumb.core.platform.LocalHostRecreating
import site.xmpp.greenthumb.core.platform.LocalRecreationKeep
import site.xmpp.greenthumb.core.platform.RecreationKeep
import site.xmpp.greenthumb.core.platform.WindowColors
import site.xmpp.greenthumb.ui.screens.diagnosis.ApiPlantDiagnoser
import site.xmpp.greenthumb.ui.screens.species.ApiSpeciesIdentifier

/** Отложенный plant_id для нового `onCreate`: свежий запуск читает intent, пересоздание — только сохранённое. */
internal fun pendingPlantIdOnCreate(isRecreate: Boolean, savedId: String?, idFromIntent: () -> String?): String? =
    if (isRecreate) savedId else idFromIntent()

class MainActivity : ComponentActivity() {

    private lateinit var connectivity: Connectivity

    /**
     * Pending `data.plant_id` launch-intent'а (deep-link пуша, Stage 9 п.7):
     * наблюдаемое состояние — App() читает параметром и потребляет через
     * [onLaunchPlantIdConsumed] (переход plant/{id} выполняется ТОЛЬКО после
     * SignedIn — без сессии extra не открывает данные и не обходит вход).
     */
    private var launchPlantId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // До первого кадра: телефон остаётся в портрете манифеста, планшет получает свободный поворот.
        applyOrientationPolicy()
        // Activity для activity-result'ов пикера фото (Stage 8 п.1): registry
        // живёт на Activity, Application-контекста недостаточно. Пишется до
        // setContent — pickImage вызывается уже из первого кадра экранов.
        AppActivityHolder.activity = this
        // Последний выбор Light/Dark в приложении, до первого кадра (тема манифеста тёмная).
        WindowColors.applySaved(this)
        // Граф сессии и opener per-user баз — на процесс (Application, фикс M6
        // VAL-SHELL-003): пересоздание Activity конфигурацией (поворот, масштаб
        // шрифта) переиспользует их вместо повторного открытия DataStore-файлов
        // того же процесса (второй инстанс — IllegalStateException).
        val app = application as GreenThumbApplication
        // Connectivity — ресурс Activity (architecture.md §9): колбэк сети
        // снимается при уничтожении экрана, поэтому создаётся здесь, а не в
        // Application.
        connectivity = Connectivity(applicationContext)
        // Выбранная локаль приложения — в доставленную конфигурацию ДО dispatch
        // в Compose (M6b VAL-I18N-007): onConfigurationChanged переприменяет её
        // на каждой доставке, Compose-проход конфигурацию не мутирует. До чтения
        // DataStore выбор ещё null, и вызов вписывает системные локали; при
        // settle provides() зафиксирует выбор — AppLocale.remember.
        AppLocale.applyToConfiguration(resources.configuration)
        // Deep-link пуша (Stage 9 п.7): plant_id читается при ХОЛОДНОМ старте
        // (тап по FCM-пуши убитого приложения — система кладёт data в extras
        // launch-intent'а). Пересоздание конфигурацией (savedInstanceState !=
        // null) тот же intent НЕ перечитывает — повторная навигация не
        // повторяется; ещё не потреблённый id берётся из сохранённого состояния.
        // Без этого он терялся: планшет до Android 15 в альбомной ориентации
        // пересоздаёт Activity сразу после запуска (портрет манифеста →
        // FULL_USER), раньше чем вход успевает потребить id.
        launchPlantId = pendingPlantIdOnCreate(
            isRecreate = savedInstanceState != null,
            savedId = savedInstanceState?.getString(STATE_PENDING_PLANT_ID),
        ) { extractPlantId(intent) }
        val recreationKeep = ViewModelProvider(this)[RecreationKeep::class.java]
        setContent {
            // Поворот убирает контент с этим флагом: запуск экспорта, импорта или камеры
            // оставляется для следующей Activity. Оставленное ждёт в ViewModel-store
            // Activity; App() завершает его, если ни один экран его не забрал.
            CompositionLocalProvider(
                LocalHostRecreating provides { isChangingConfigurations },
                LocalRecreationKeep provides recreationKeep,
            ) {
                App(
                    app.sessionGraph.manager,
                    connectivity,
                    app.plantGate,
                    app.sessionGraph.settings,
                    app.sessionGraph.push,
                    launchPlantId = launchPlantId,
                    onLaunchPlantIdConsumed = { launchPlantId = null },
                    // Kill-switch (Stage 12 п.1): вердикт на процесс — пересоздание
                    // Activity конфигурацией не перечитывает Remote Config.
                    killSwitch = app.sessionGraph.killSwitch,
                    apiClient = app.sessionGraph.client,
                    speciesIdentifier = ApiSpeciesIdentifier(app.sessionGraph.api),
                    plantDiagnoser = ApiPlantDiagnoser(app.sessionGraph.api),
                    // Один экземпляр на композицию: выбранный документ живёт в нём до открытия экрана импорта.
                    // Запуск экспорта и импорта держит запись стека навигации, поворот его не пересоздаёт.
                    dataTransfer = remember {
                        DataTransfer(
                            files = AndroidDataFiles(applicationContext),
                            api = app.sessionGraph.api,
                            appVersion = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty(),
                            importFiles = AndroidImportFiles(applicationContext),
                        )
                    },
                    homeWidgets = remember { AndroidHomeWidgets(applicationContext) },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Тёплый старт (launchMode singleTask — паритет RN-активности): тап по
        // пушу при живом процессе доставляет intent сюда. Intent без plant_id
        // (обычный запуск иконкой) pending id не сбрасывает — отложенный
        // переход остаётся в силе.
        extractPlantId(intent)?.let { launchPlantId = it }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_PENDING_PLANT_ID, launchPlantId)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // configChanges=uiMode (Stage 6 п.3): система доставляет новую
        // конфигурацию без пересоздания Activity — её локаль снова системная.
        // Синхронно переприменяем выбранный язык к доставленной конфигурации
        // (M6b VAL-I18N-007) и — пост-проходом — ещё раз: последовательность
        // доставок uiMode-флипа многоступенчата (display-override ступени),
        // последняя мутация локали случается после возврата колбэка.
        // Окно после финальной restore-доставки (без колбэка и без
        // рекомпозиции) закрывает AppLocaleSyncRoot в композиции.
        AppLocale.applyToConfiguration(newConfig)
        Handler(Looper.getMainLooper()).post {
            AppLocale.applyToConfiguration(resources.configuration)
        }
    }

    override fun onDestroy() {
        // onDestroy может прийти, если onCreate не дошёл до присваивания
        // (редкий крэш конструктора). close идемпотентен, но lateinit — нет.
        if (::connectivity.isInitialized) {
            connectivity.close()
        }
        // Пересозданная Activity могла уже зарегистрироваться; очищается только текущая.
        if (AppActivityHolder.activity === this) AppActivityHolder.activity = null
        super.onDestroy()
    }

    /**
     * `data.plant_id` из полезной нагрузки (Stage 9 п.7): FCM кладёт data в
     * extras launch-intent'а строками; контракт RN — number|string
     * (`app/_layout.tsx:52`), поэтому числовые extras тоже принимаются
     * (синтетические запуски `am start --ei`). Прочие extras и отсутствие —
     * null (локальное тестовое уведомление extras не несёт — маршрутизации нет).
     */
    private fun extractPlantId(intent: Intent?): String? {
        val extras = intent?.extras ?: return null
        return when (val value = extras.get(EXTRA_PLANT_ID)) {
            is String -> value.trim().takeIf { it.isNotEmpty() }
            is Number -> numberToPlantId(value)
            else -> null
        }
    }

    /** Числовые id — как у RN-шаблона `/plant/${number}` без хвоста `.0`. */
    private fun numberToPlantId(value: Number): String = when (value) {
        is Int, is Long, is Short, is Byte -> value.toLong().toString()
        is Double, is Float -> {
            val d = value.toDouble()
            if (d.isFinite() && d == floor(d)) d.toLong().toString() else d.toString()
        }
        else -> value.toString()
    }

    companion object {
        /** Ключ полезной нагрузки пуша (backend `data.plant_id`, RN-паритет) и строки виджета. */
        const val EXTRA_PLANT_ID = "plant_id"

        private const val STATE_PENDING_PLANT_ID = "gt.pendingPlantId"
    }
}
