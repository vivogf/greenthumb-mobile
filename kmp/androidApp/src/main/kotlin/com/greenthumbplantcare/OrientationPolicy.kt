package com.greenthumbplantcare

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Build
import android.util.DisplayMetrics

/** Узкая сторона дисплея, с которой экран считается планшетным и вращается свободно. */
internal const val FREE_ROTATION_MIN_DISPLAY_WIDTH_DP = 600f

/**
 * Узкая сторона ДИСПЛЕЯ в dp: по размеру всего дисплея в пикселях, а не окна (в разделённом экране окно уже
 * дисплея, а правило — про устройство). Когда размер или плотность не пригодны, берётся `smallestScreenWidthDp`
 * конфигурации.
 */
internal fun displaySmallestWidthDp(
    displayWidthPx: Int,
    displayHeightPx: Int,
    density: Float,
    windowSmallestWidthDp: Int,
): Float {
    val sizeUsable = displayWidthPx > 0 && displayHeightPx > 0 && density > 0f
    if (!sizeUsable) return windowSmallestWidthDp.toFloat()
    return minOf(displayWidthPx, displayHeightPx) / density
}

/** Телефоны — только портрет; планшеты и раскрытые складные (узкая сторона ≥ 600dp) — по повороту устройства. */
internal fun orientationForDisplay(displaySmallestWidthDp: Float): Int =
    if (displaySmallestWidthDp >= FREE_ROTATION_MIN_DISPLAY_WIDTH_DP) {
        ActivityInfo.SCREEN_ORIENTATION_FULL_USER
    } else {
        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

/**
 * Ставит ориентацию по дисплею. Вызывается в каждом `onCreate`, обе ветки явно: сложение/раскрытие складного
 * пересоздаёт Activity, и прежний запрос не должен пережить смену дисплея.
 */
internal fun Activity.applyOrientationPolicy() {
    val widthPx: Int
    val heightPx: Int
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val bounds = windowManager.maximumWindowMetrics.bounds
        widthPx = bounds.width()
        heightPx = bounds.height()
    } else {
        // До API 30 размер всего дисплея даёт только устаревший getRealMetrics.
        val real = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(real)
        widthPx = real.widthPixels
        heightPx = real.heightPixels
    }
    requestedOrientation = orientationForDisplay(
        displaySmallestWidthDp(
            displayWidthPx = widthPx,
            displayHeightPx = heightPx,
            density = resources.displayMetrics.density,
            windowSmallestWidthDp = resources.configuration.smallestScreenWidthDp,
        ),
    )
}
