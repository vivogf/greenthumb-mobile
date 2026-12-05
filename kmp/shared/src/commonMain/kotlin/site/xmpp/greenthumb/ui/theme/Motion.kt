package site.xmpp.greenthumb.ui.theme

import androidx.compose.animation.core.Easing

/**
 * Длительности и easing из текущего RN, не из памяти changelog.
 *
 * Easing — полиномы Reanimated (`node_modules/react-native-reanimated/src/Easing.ts`),
 * не CSS-bezier: `cubic(t) = t³`, `quad(t) = t²`, `out(e) = 1 - e(1-t)`,
 * `inOut` симметричен относительно 0.5. Дефолт `withTiming` — `Easing.inOut(Easing.quad)`.
 *
 * Пружины — параметры Reanimated `springify()`, НЕ `Spring.DampingRatio` Compose
 * (там 0..1). Передавать [ListLayoutDamping] в `spring(dampingRatio = …)` нельзя.
 * `springify()` без аргументов: damping 10, mass 1, stiffness 100
 * (`Reanimated3DefaultSpringConfig`).
 *
 * Источники:
 * - список: `FadeInDown.delay(index * 40).duration(300).springify()` и
 *   `LinearTransition.springify()` / `.damping(11).stiffness(90)` в `app/(tabs)/index.tsx`
 * - скелетон: `withTiming` 800 мс туда и обратно, easing по умолчанию,
 *   opacity 0.35↔1 — `components/SkeletonPlaceholder.tsx`
 * - сердца полива: RN 1800 мс `Easing.out(Easing.cubic)`, задержка 0..300 мс —
 *   `components/WaterParticles.tsx`; кнопка ждёт 400 мс до мутации —
 *   `components/WaterButtonWithParticles.tsx`. Длительности всплеска и
 *   удержания «Полито!» KMP задаёт сам (см. [WaterParticlesMs])
 * - распад: `ANIM_DURATION = 1300`, частицы `Easing.out(Easing.cubic)`,
 *   затухание контента `delay + 250` и `duration * 0.75` с `Easing.in(Easing.quad)`,
 *   сдвиг по X до 450+200 мс — `components/ThanosSnap.tsx`
 * - баннер успеха 2400 мс — `BULK_WATER_SUCCESS_BANNER_MS` в `app/(tabs)/index.tsx`;
 *   хореография «Полить все» — вариант C (M5), токены `WaterAll*` ниже.
 *
 * `withTiming(0, 500, Easing.in)` из старого WaterFade в текущем `index.tsx` нет
 * (эффект заменён ThanosSnap). Токен 500 мс не заводится.
 */
object Motion {
    const val ListEnterMs = 300
    const val ListEnterStaggerMs = 40
    const val ListLayoutDamping = 10f
    const val ListLayoutMass = 1f
    const val ListLayoutStiffness = 100f
    const val GridLayoutDamping = 11f
    const val GridLayoutMass = 1f
    const val GridLayoutStiffness = 90f

    const val SkeletonPulseMs = 800

    /** Границы пульса `components/SkeletonPlaceholder.tsx` (0.35 ↔ 1). */
    const val SkeletonMinAlpha = 0.35f
    const val SkeletonMaxAlpha = 1f

    /**
     * Всплеск полива короче RN (1800 мс): сердца крупнее и летят дальше, за
     * 1.1 с серия читается целиком и не повисает над кнопкой.
     */
    const val WaterParticlesMs = 1100
    const val WaterParticleStaggerMaxMs = 200
    const val WaterPressLeadMs = 400

    /** Сколько после мутации кнопка остаётся в состоянии «Полито!». */
    const val WaterParticlesHoldMs = 1100

    const val ThanosParticlesMs = 1300
    const val ThanosContentDelayMs = 250
    const val ThanosContentFadeMs = 975
    const val ThanosSweepBaseMs = 450
    const val ThanosSweepJitterMs = 200

    /** Развёртка слева направо по списку: `delay={props.index * 70}` — `index.tsx:700`. */
    const val ThanosStaggerMs = 70

    /** Screen change: fade only, enter 200 ms, exit 160 ms (VAL-LOOK-001: both at most 200). */
    const val ScreenEnterMs = 200
    const val ScreenExitMs = 160

    /** Smart camera ring: one turn of the sweep gradient, linear (D§ item 9a). */
    const val GlowSpinMs = 2800

    /** Smart camera ring: one full alpha pulse (down and back up). */
    const val GlowPulseMs = 2400
    const val GlowMinAlpha = 0.55f

    /**
     * «Полить все», вариант C «Тихие галочки» (M5, library/water-all-animation.md «Chosen variant»).
     * Галочка строки i стартует через [WaterAllCheckStaggerMs]·i и рисуется [WaterAllCheckDrawMs];
     * конец хореографии 60·(N−1)+400 мс — только тогда меняются данные, чип и пилюли (пилюли — с
     * провалом прозрачности [WaterAllPillDipMs]). Прежние 1150 мс распада (RN BULK_WATER_SNAP_MS)
     * не используются: строки больше не исчезают.
     */
    const val WaterAllCheckStaggerMs = 60
    const val WaterAllCheckDrawMs = 400
    const val WaterAllPillDipMs = 200

    /** Смена содержимого слота кнопок (кнопки ↔ баннер). */
    const val WaterAllSlotCrossfadeMs = 200

    /** Уменьшение движения: один переход без лесенки. */
    const val WaterAllReduceMotionMs = 200

    /** «N полито» держится [BulkWaterSuccessBannerMs], затем гаснет [BulkWaterBannerFadeMs]; слот остаётся. */
    const val BulkWaterSuccessBannerMs = 2400
    const val BulkWaterBannerFadeMs = 300

    /** «First steps» card: a done step shows its check this long before the next step slides in. */
    const val FirstStepsTickHoldMs = 900

    /** The same pause without motion: long enough to read the check. */
    const val FirstStepsTickReducedMs = 600
    const val FirstStepsSlideMs = 300
    const val FirstStepsFillMs = 450

    /** «All set» stays this long, then the card goes away by itself. */
    const val FirstStepsAllSetHoldMs = 8000

    /** `Easing.out(Easing.cubic)` — частицы полива и пыль ThanosSnap. */
    val OutCubic: Easing = Easing { t ->
        val u = 1f - t
        1f - u * u * u
    }

    /** `Easing.in(Easing.quad)` — затухание контента ThanosSnap. */
    val InQuad: Easing = Easing { t -> t * t }

    /** Дефолт `withTiming` (`Easing.inOut(Easing.quad)`) — пульс скелетона. */
    val InOutQuad: Easing = Easing { t ->
        if (t < 0.5f) {
            val doubled = t * 2f
            (doubled * doubled) / 2f
        } else {
            val doubled = (1f - t) * 2f
            1f - (doubled * doubled) / 2f
        }
    }
}
