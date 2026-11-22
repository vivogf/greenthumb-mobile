package com.greenthumbplantcare

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Build

/** Узкая сторона дисплея, с которой экран считается планшетным и вращается свободно. */
internal const val FREE_ROTATION_MIN_DISPLAY_WIDTH_DP = 600f

/**
 * Узкая сторона ДИСПЛЕЯ в dp. С API 30 — по границам `maximumWindowMetrics` (в разделённом экране окно уже
 * дисплея, а правило — про устройство); ниже API 30 этих границ нет, берётся `smallestScreenWidthDp` конфигурации.
 * То же значение — запасное, когда границы или плотность не пригодны.
 */
internal fun displaySmallestWidthDp(
    sdkInt: Int,
    maxBoundsWidthPx: Int,
    maxBoundsHeightPx: Int,
    density: Float,
    windowSmallestWidthDp: Int,
): Float {
    val boundsUsable = maxBoundsWidthPx > 0 && maxBoundsHeightPx > 0 && density > 0f
    if (sdkInt < Build.VERSION_CODES.R || !boundsUsable) return windowSmallestWidthDp.toFloat()
    return minOf(maxBoundsWidthPx, maxBoundsHeightPx) / density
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
    var widthPx = 0
    var heightPx = 0
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val bounds = windowManager.maximumWindowMetrics.bounds
        widthPx = bounds.width()
        heightPx = bounds.height()
    }
    requestedOrientation = orientationForDisplay(
        displaySmallestWidthDp(
            sdkInt = Build.VERSION.SDK_INT,
            maxBoundsWidthPx = widthPx,
            maxBoundsHeightPx = heightPx,
            density = resources.displayMetrics.density,
            windowSmallestWidthDp = resources.configuration.smallestScreenWidthDp,
        ),
    )
}
