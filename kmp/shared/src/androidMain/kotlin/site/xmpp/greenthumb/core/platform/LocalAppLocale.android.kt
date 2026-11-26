package site.xmpp.greenthumb.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale

/**
 * Android-актуал локали приложения (Stage 6 п.4 + M6b VAL-I18N-007).
 *
 * Наблюдаемость (исправление VAL-I18N-004/006, Android-поверхность — красные
 * доказательства user-testing m6 раунд 1): локаль публикуется
 * CompositionLocal'ом [LocalAppLocale]; смена значения инвалидирует читателей
 * `current` (AppLocalizedContent и его key(locale)).
 *
 * Платформенная синхронизация — СИНХРОННО, вне Compose-прохода (M6b): мутация
 * `Configuration.setLocale` + `resources.updateConfiguration` ВНУТРИ
 * `provides` удалена — она не наблюдаема Compose и стирается каждой доставкой
 * конфигурации (uiMode-переключения), а remembered-окружение строк Compose
 * Resources пересобирается от глобального LocaleList: свежая композиция
 * (ремаунт вкладки) могла прочитать системный EN при сохранённом ru
 * (интермиттент 2/5, evidence r2-anomaly-en-tabs-analysis.txt; тот же класс
 * дефекта, против которого architecture.md §9 предупреждает «не полагаться
 * только на одноразовую мутацию Resources в Compose-проходе»). С M6b:
 *  - [AppLocale.select]/[AppLocale.applyToConfiguration] вписывают выбранную
 *    локаль в конфигурацию КАЖДОЙ доставки (MainActivity.onCreate/
 *    onConfigurationChanged, до dispatch в Compose);
 *  - здесь — только синхронный `Locale.setDefault` (путь переключения языка
 *    в рантайме без доставки конфигурации: свежая композиция после смены
 *    значения читает глобальную локаль детерминированно);
 *  - из композиции Configuration меняется только вне наблюдения Compose:
 *    [AppLocale.select] вписывает выбор в конфигурацию Application
 *    (VAL-WIDGET-010), Resources не обновляются.
 */
public actual object LocalAppLocale {
    private val LocalAppLocale = staticCompositionLocalOf { Locale.getDefault().toString() }

    public actual val current: String
        @Composable get() = LocalAppLocale.current

    @Composable
    public actual infix fun provides(value: String?): ProvidedValue<*> {
        val chosen = value?.let(Locale::forLanguageTag)
        // Без выбора приложение следует первой поставляемой локали устройства; если такой
        // нет (например система ar, пока арабский скрыт), локаль приложения — English.
        val new = chosen ?: AppLocale.shippedDeviceLocales()[0]
        AppLocale.select(chosen)
        Locale.setDefault(new)

        return LocalAppLocale.provides(new.toString())
    }
}
