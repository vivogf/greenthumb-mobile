package site.xmpp.greenthumb.core.platform

import android.app.LocaleManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Детерминированный мост «настройка языка приложения → платформа»
 * (M6b, VAL-I18N-007): выбранный язык хранится в процессе отдельным
 * полем-множителем и применяется к доставленной платформой конфигурации
 * СИНХРОННО, вне Compose-прохода.
 *
 * Почему это не Compose-мутация (попытка M6 `Configuration.setLocale` +
 * `resources.updateConfiguration` внутри `provides` — удалена): доставка
 * конфигурации (uiMode-переключения на дашборде) доставляет НОВУЮ
 * Configuration с системной локалью ВНЕ Compose, а remembered-окружение
 * строк Compose Resources (DefaultComposeEnvironment, пин CMP 1.12.0:
 * remember(composeLocale…) от Locale.current → LocaleList.getDefault())
 * пересобирается от глобального LocaleList — любая свежая композиция
 * (ремаунт вкладки) могла прочитать системный EN при сохранённом ru
 * (интермиттент 2/5, evidence r2-anomaly-en-tabs-analysis.txt).
 *
 * Рабочая схема на Android (minSdk 24 → LocaleList доступен):
 *  - MainActivity.onCreate / onConfigurationChanged вызывают
 *    [applyAppLocaleToConfiguration] ДО dispatch в Compose: конфигурация
 *    каждой доставки снова несёт выбранный язык;
 *  - [provides] (LocalAppLocale.android) синхронно ставит глобальный
 *    Locale.setDefault — путь переключения языка в рантайме без доставки
 *    конфигурации;
 *  - любая композиция читает язык от этих детерминированных состояний.
 *
 * Конфигурация ресурсов Application тоже несёт выбранный язык (VAL-WIDGET-010):
 * каждый запуск активности процесса — и трамплины Glance для кнопки «Полил» и
 * строки виджета — сбрасывает глобальный LocaleList по конфигурации Application
 * (ActivityThread.handleLaunchActivity → updateLocaleListFromAppContext). Если
 * там системный язык, строки Compose после возврата в приложение переключаются
 * на него. Поэтому [remember] пишет выбор и туда ([applyToApplication]), а
 * GreenThumbApplication переприменяет его при доставке конфигурации и в начале
 * жизни каждой активности процесса, до первого кадра: после смены темы
 * платформа снова пишет туда системную локаль уже без колбэков, и сброс при
 * запуске трамплина иначе успевает в перекомпозицию экрана в фоне.
 * Конфигурация меняется на месте, без updateConfiguration: AssetManager
 * Application по-прежнему отдаёт строки системного языка, поэтому
 * applicationContext.getString для языка приложения не годится.
 *
 * Зеркало LocaleManager (Android 13+, architecture §7): [remember] пишет выбор в
 * LocaleManager.applicationLocales. Тогда система сама поднимает процесс с языком
 * приложения (холодный старт без вспышки системного языка), виджет и системные
 * настройки «язык приложения» видят тот же выбор. Обратное направление (выбор в
 * системных настройках побеждает на старте) — settledAppLanguage в commonMain.
 *
 * Настройка «системная» (null) возвращает в конфигурацию и LocaleList системный
 * язык приложения ([systemAppLocale], если он задан) или системные локали
 * (Resources.getSystem()), чтобы после ru → «системный» не остался ru.
 *
 * Поле — простое (как SessionManager: доступ только с main-потоком UI).
 * Публичность — граница модулей (:androidApp не видит internal :shared):
 * внешние клиенты — MainActivity и GreenThumbApplication.
 */
public object AppLocale {
    @Volatile
    private var selected: Locale? = null

    @Volatile
    private var mirrored: Locale? = null

    /** Зафиксировать язык настройки для последующих доставок конфигурации и зеркала LocaleManager. */
    internal fun remember(locale: Locale?) {
        selected = locale
        applyToApplication()
        // «Системный» сбрасывает память о зеркале: после сброса в системных настройках тот же язык, выбранный в
        // приложении снова, обязан попасть в LocaleManager.
        if (locale == null) mirrored = null
        if (locale != null && locale != mirrored) {
            mirrored = locale
            mirrorToLocaleManager(locale)
        }
    }

    /**
     * Системный выбор языка приложения (LocaleManager.applicationLocales) или null: Android ниже 13,
     * выбора нет, контекст ещё не зарегистрирован.
     */
    public fun systemAppLocale(): Locale? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val manager = appContextOrNull()?.getSystemService(LocaleManager::class.java) ?: return null
        val locales = manager.applicationLocales
        return if (locales.isEmpty) null else locales[0]
    }

    /** Локали «системного» выбора: язык приложения из системных настроек, иначе язык устройства. */
    internal fun systemLocales(): LocaleList =
        systemAppLocale()?.let { LocaleList(it) } ?: Resources.getSystem().configuration.locales

    // Запись отличающегося значения пересоздаёт активности (смена locale не входит в configChanges); на
    // пересозданной активности зеркало уже совпадает с выбором, поэтому второй записи и цикла нет.
    private fun mirrorToLocaleManager(locale: Locale) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val manager = appContextOrNull()?.getSystemService(LocaleManager::class.java) ?: return
        val wanted = LocaleList(locale)
        if (manager.applicationLocales.toLanguageTags() != wanted.toLanguageTags()) {
            manager.applicationLocales = wanted
        }
    }

    /**
     * Вписать выбор в конфигурацию ресурсов Application, по которой платформа
     * сбрасывает LocaleList при каждом запуске активности процесса.
     */
    public fun applyToApplication() {
        appContextOrNull()?.resources?.configuration?.let(::applyToConfiguration)
    }

    /**
     * Синхронно вписать зафиксированный язык приложения (или системные локали,
     * если выбран «системный») в доставленную конфигурацию и глобальный
     * LocaleList. Возвращает true, если конфигурация изменилась; повторный
     * вызов с уже вписанной локалью — no-op.
     */
    public fun applyToConfiguration(configuration: Configuration): Boolean {
        val locales = selected?.let { LocaleList(it) } ?: systemLocales()
        val before = configuration.locales
        configuration.setLocales(locales)
        LocaleList.setDefault(locales)
        return before != locales
    }
}
