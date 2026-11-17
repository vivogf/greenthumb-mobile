package com.greenthumbplantcare

import android.app.Activity
import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.os.Bundle
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.greenthumbplantcare.widget.WidgetUpdates
import site.xmpp.greenthumb.SessionGraph
import site.xmpp.greenthumb.core.platform.AppLocale
import site.xmpp.greenthumb.core.platform.gtNotificationSmallIconResId
import site.xmpp.greenthumb.core.storage.AppSettings
import site.xmpp.greenthumb.core.storage.LegacyHandoff
import site.xmpp.greenthumb.core.storage.PlantDatabases
import site.xmpp.greenthumb.core.storage.SecureStore
import site.xmpp.greenthumb.core.storage.registerAppContext
import site.xmpp.greenthumb.data.AccountPlantGate
import site.xmpp.greenthumb.data.AccountWidgetSource
import site.xmpp.greenthumb.data.PlantWidgetSource
import site.xmpp.greenthumb.data.WidgetWatering
import site.xmpp.greenthumb.data.accountGate
import site.xmpp.greenthumb.data.export.deleteStaleExports
import site.xmpp.greenthumb.data.export.deleteStaleImports
import site.xmpp.greenthumb.season.TzLatitudesStore

/**
 * Владелец объектов времени жизни процесса (architecture.md §9, фикс M6
 * VAL-SHELL-003): [SessionGraph] с его DataStore-хранилищами и opener
 * per-user баз создаются здесь ОДИН раз на процесс. Пересоздание
 * [MainActivity] конфигурацией (поворот, масштаб шрифта) переиспользует их:
 * второй инстанс DataStore на тот же файл в живом процессе воспроизводимо
 * аварийно завершает приложение (`There are multiple DataStores active for
 * the same file`) — `configChanges="uiMode"` в манифесте маскирует только
 * смену темы, не остальные пересоздания.
 *
 * [Connectivity] сюда НЕ входит — это ресурс Activity (колбэк сети снимается
 * при её уничтожении, см. MainActivity).
 *
 * Взаимная ссылка [sessionGraph]↔[plantGate] разрешается лениво и отложенно:
 * `deleteUserDatabase` зовётся только при выходе/смене аккаунта, когда оба
 * ленивых поля уже инициализированы (см. MainActivity — прежний шов).
 */
class GreenThumbApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        // Контекст для isUpdateInstall() (Stage 3 п.6) — до первого доступа
        // к графу (факт «установка — обновление» читается в SessionGraph.create).
        registerAppContext(this)
        // Запуск любой активности процесса (трамплины Glance для кнопки и строки
        // виджета) сбрасывает глобальный LocaleList по конфигурации Application;
        // после смены темы там снова системная локаль. Выбор приложения
        // возвращается до первого кадра, пока экран не перекомпоновался в фоне
        // со строками системного языка (VAL-WIDGET-010).
        registerActivityLifecycleCallbacks(AppLocaleOnActivityStart)
        // small-icon уведомлений (M9): shared не видит R shell-модуля — id
        // регистрируется для самопоказа форграунда (GtFirebaseMessagingService
        // передаёт его явно) и локального тестового уведомления
        // (PushTokens.sendLocalTestNotification читает регистрацию).
        gtNotificationSmallIconResId = R.drawable.gt_notification_small
        // Crashlytics (M12 release-rollout-prep, VAL-REL-006): debug-сборки
        // (эмулятор, Maestro-валидация, FLAG_DEBUGGABLE — тот же критерий, что
        // у dev-оверрайда kill-switch) не отчитывают краши — пробные краши
        // валидаторов не попадают в crash-базлайн релиза. Release-сборка не
        // тронута (сбор по умолчанию).
        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            FirebaseCrashlytics.getInstance().isCrashlyticsCollectionEnabled = false
        }
        // Placed widgets follow in-app changes in this process (architecture §5.8).
        WidgetUpdates.startIfPlaced(this)
        // Архив экспорта и копия файла импорта прошлого процесса (в том числе недописанные) не переживают перезапуск.
        Thread {
            deleteStaleExports(this)
            deleteStaleImports(this)
        }.start()
    }

    /**
     * Доставка системной конфигурации (смена темы, языка системы) переписывает
     * конфигурацию Application системной локалью; каждый следующий запуск
     * активности (трамплины виджета) сбросил бы по ней язык приложения.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AppLocale.applyToApplication()
    }

    private object AppLocaleOnActivityStart : ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = AppLocale.applyToApplication()
        override fun onActivityStarted(activity: Activity) = AppLocale.applyToApplication()
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    /** Один граф сессии на процесс: хранилища DataStore уникальны на процесс. */
    val sessionGraph: SessionGraph by lazy {
        SessionGraph.create(
            secure = SecureStore(this),
            settings = AppSettings(this),
            handoff = LegacyHandoff(this),
            deleteUserDatabase = { userId -> plantGate.closeAndDelete(userId) },
        )
    }

    /** Открытые per-user базы — тоже на процесс (один opener на файлы БД). */
    val plantGate: AccountPlantGate by lazy {
        PlantDatabases(this).accountGate(sessionGraph.api, sessionGraph.accountSession)
    }

    /** Read-only account data of the home-screen widget (same DataStore and gate as the app). */
    val widgetSource: PlantWidgetSource by lazy { AccountWidgetSource(sessionGraph.settings, plantGate) }

    /**
     * Кнопка «Полил» виджета: тот же гейт баз и тот же [site.xmpp.greenthumb.data.PlantRepository], что у
     * приложения; сессию холодного процесса поднимает идемпотентный startupIfNeeded (вход ключом при 401).
     */
    val widgetWatering: WidgetWatering by lazy {
        WidgetWatering(
            startSession = { sessionGraph.manager.startupIfNeeded() },
            repositoryOf = { userId -> plantGate.openIfPresent(userId) },
            latitudes = { TzLatitudesStore.loadOrEmpty() },
        )
    }
}
