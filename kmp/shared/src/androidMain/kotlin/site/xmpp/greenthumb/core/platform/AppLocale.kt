package site.xmpp.greenthumb.core.platform

import android.app.LocaleManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import android.util.Log
import site.xmpp.greenthumb.core.storage.AppLanguage
import site.xmpp.greenthumb.core.storage.AppPreferencesStore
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
 * на него. Поэтому [select] пишет выбор и туда ([applyToApplication]), а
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
 * Настройка «системная» очищает зеркало и возвращает в конфигурацию поставляемые
 * локали устройства; без поддержанной локали приложение остаётся английским.
 *
 * Поле — простое (как SessionManager: доступ только с main-потоком UI).
 * Публичность — граница модулей (:androidApp не видит internal :shared):
 * внешние клиенты — MainActivity и GreenThumbApplication.
 */
public object AppLocale {
    @Volatile
    private var selected: LocaleList? = null
    private val mirror = AppLanguageMirror({ systemAppLocale()?.toLanguageTag() }, ::writeSystemAppLocale)

    /** Зафиксировать локаль для последующих доставок конфигурации, не меняя системную настройку. */
    internal fun select(locale: Locale?) {
        // null в поле означает, что композиция ещё не установила локаль.
        selected = locale?.let { LocaleList(it) } ?: LocaleList.getEmptyLocaleList()
        applyToApplication()
    }

    /** Сверить системный и сохранённый выбор, прежде чем записывать зеркало. */
    internal suspend fun remember(settings: AppPreferencesStore): AppLanguage? = mirror.settle(settings)

    internal suspend fun choose(settings: AppPreferencesStore, language: AppLanguage?) = mirror.choose(settings, language)

    private fun writeSystemAppLocale(tag: String?): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val manager = appContextOrNull()?.getSystemService(LocaleManager::class.java) ?: return false
        return try {
            // Android не пересоздаёт Activity, если список уже совпадает.
            manager.applicationLocales = LocaleList.forLanguageTags(tag.orEmpty())
            true
        } catch (error: RuntimeException) {
            Log.w("AppLocale", "Не удалось обновить язык в LocaleManager", error)
            false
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

    internal fun deviceLocales(): LocaleList = Resources.getSystem().configuration.locales

    /**
     * Локали устройства без непоставляемых языков, в канонических кодах [AppLanguage].
     * Если поддержанного языка в списке нет, приложение работает как английское:
     * скрытый арабский не становится локалью приложения даже при арабской системе.
     */
    internal fun shippedDeviceLocales(): LocaleList = shippedLocalesOrEnglish(deviceLocales())

    private fun shippedLocalesOrEnglish(locales: LocaleList): LocaleList {
        val shipped = mutableListOf<Locale>()
        for (index in 0 until locales.size()) {
            val language = AppLanguage.shippedFromWire(locales[index].toLanguageTag()) ?: continue
            val locale = Locale.forLanguageTag(language.wire)
            if (locale !in shipped) shipped += locale
        }
        return if (shipped.isEmpty()) LocaleList(Locale.ENGLISH) else LocaleList(*shipped.toTypedArray())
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
        val raw = (selected ?: systemAppLocale()?.let { LocaleList(it) })
            ?.takeUnless { it.isEmpty } ?: deviceLocales()
        val locales = shippedLocalesOrEnglish(raw)
        val before = configuration.locales
        configuration.setLocales(locales)
        LocaleList.setDefault(locales)
        return before != locales
    }
}
