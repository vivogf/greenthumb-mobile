package site.xmpp.greenthumb.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.intl.Locale
import site.xmpp.greenthumb.core.storage.AppLanguage

/**
 * Язык, на котором приложение говорит с пользователем и с сервером (пуши, диагностика, распознавание).
 * Сохранённый выбор побеждает; без выбора — системный язык, если он один из 16 (`in` → id), иначе en.
 * Строки ресурсов непереведённого языка всё равно приходят из values/ (en).
 */
public fun effectiveAppLanguage(saved: AppLanguage?, systemLanguage: String): AppLanguage =
    saved ?: AppLanguage.fromWire(systemLanguage) ?: AppLanguage.En

/** [effectiveAppLanguage] for the locale the Compose string resources currently read. */
@Composable
public fun effectiveAppLanguage(saved: AppLanguage?): AppLanguage =
    effectiveAppLanguage(saved, Locale.current.toLanguageTag())
