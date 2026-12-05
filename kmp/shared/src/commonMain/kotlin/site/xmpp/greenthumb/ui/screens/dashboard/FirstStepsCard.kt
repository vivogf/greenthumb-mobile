package site.xmpp.greenthumb.ui.screens.dashboard

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.stringResource
import site.xmpp.greenthumb.core.platform.Haptics
import site.xmpp.greenthumb.core.platform.HomeWidgets
import site.xmpp.greenthumb.core.platform.PushTokens
import site.xmpp.greenthumb.core.storage.AppPreferencesStore
import site.xmpp.greenthumb.data.FirstStep
import site.xmpp.greenthumb.data.FirstStepsFacts
import site.xmpp.greenthumb.data.FirstStepsFlags
import site.xmpp.greenthumb.data.FirstStepsView
import site.xmpp.greenthumb.data.PlantRepository
import site.xmpp.greenthumb.data.afterShowing
import site.xmpp.greenthumb.data.firstStepsView
import site.xmpp.greenthumb.ui.components.GtBellMark
import site.xmpp.greenthumb.ui.components.GtCard
import site.xmpp.greenthumb.ui.components.GtCloseMark
import site.xmpp.greenthumb.ui.components.GtIconButton
import site.xmpp.greenthumb.ui.components.GtLeafMark
import site.xmpp.greenthumb.ui.components.GtTickMark
import site.xmpp.greenthumb.ui.components.GtWaterDropMark
import site.xmpp.greenthumb.ui.components.GtWaterParticles
import site.xmpp.greenthumb.ui.components.GtWidgetMark
import site.xmpp.greenthumb.ui.components.PrimaryButton
import site.xmpp.greenthumb.ui.res.Res
import site.xmpp.greenthumb.ui.res.firstSteps_allSetBody
import site.xmpp.greenthumb.ui.res.firstSteps_allSetTitle
import site.xmpp.greenthumb.ui.res.firstSteps_close
import site.xmpp.greenthumb.ui.res.firstSteps_hideAll
import site.xmpp.greenthumb.ui.res.firstSteps_hideStep
import site.xmpp.greenthumb.ui.res.firstSteps_plantAction
import site.xmpp.greenthumb.ui.res.firstSteps_plantBody
import site.xmpp.greenthumb.ui.res.firstSteps_plantTitle
import site.xmpp.greenthumb.ui.res.firstSteps_remindAction
import site.xmpp.greenthumb.ui.res.firstSteps_remindBody
import site.xmpp.greenthumb.ui.res.firstSteps_remindTitle
import site.xmpp.greenthumb.ui.res.firstSteps_stepOf
import site.xmpp.greenthumb.ui.res.firstSteps_title
import site.xmpp.greenthumb.ui.res.firstSteps_waterAction
import site.xmpp.greenthumb.ui.res.firstSteps_waterBody
import site.xmpp.greenthumb.ui.res.firstSteps_waterTitle
import site.xmpp.greenthumb.ui.res.firstSteps_widgetAction
import site.xmpp.greenthumb.ui.res.firstSteps_widgetBody
import site.xmpp.greenthumb.ui.res.firstSteps_widgetTitle
import site.xmpp.greenthumb.ui.theme.LocalReduceMotion
import site.xmpp.greenthumb.ui.theme.Motion
import site.xmpp.greenthumb.ui.theme.Radii
import site.xmpp.greenthumb.ui.theme.Sizes
import site.xmpp.greenthumb.ui.theme.Spacing
import site.xmpp.greenthumb.ui.theme.greenThumbExtendedColors

/** Test tags of the «First steps» card. */
internal object FirstStepsTags {
    const val CARD = "firstSteps_card"
    const val ACTION = "firstSteps_action"
    const val HIDE_STEP = "firstSteps_hideStep"
    const val HIDE_ALL = "firstSteps_hideAll"
    const val CLOSE = "firstSteps_close"
}

/**
 * Live state of the «First steps» card of one user: real facts (plants, watering trace, reminder status,
 * placed widget) plus the stored [FirstStepsFlags]. The dashboard owns it, so the empty state can hide its own
 * «Add plant» while the card already offers it.
 */
@Stable
internal class FirstStepsState(
    private val userId: String,
    private val settings: AppPreferencesStore,
) {
    var flags: FirstStepsFlags? by mutableStateOf(null)
        internal set
    var facts: FirstStepsFacts by mutableStateOf(FirstStepsFacts(null, null, null, null))
        internal set

    /** Reminder status the server gave this session; null until it answers. */
    var remindersLive: Boolean? by mutableStateOf(null)

    /** The server answered (or failed) the watering question at least once since this state opened. */
    var wateringAsked: Boolean by mutableStateOf(false)

    /** See [firstStepsWaiting]. */
    var waiting: Boolean by mutableStateOf(false)
        internal set

    /** Re-read of [HomeWidgets.isPlaced]: bump after a pin request or a return to the app. */
    var widgetChecks: Int by mutableStateOf(0)

    /**
     * The app is in front. The card can turn to «All set» while the user is away (the widget pin check keeps
     * running), so the «All set» hold counts only while this is true.
     */
    var resumed: Boolean by mutableStateOf(true)

    val view: FirstStepsView
        get() = flags?.let { firstStepsView(facts, it) } ?: FirstStepsView.Hidden

    /** The open step is «Add your first plant»: the empty garden then has one «Add» button, the card's. */
    val offersAddPlant: Boolean
        get() = (view as? FirstStepsView.Open)?.step == FirstStep.Plant

    suspend fun update(change: (FirstStepsFlags) -> FirstStepsFlags) {
        val current = flags ?: return
        val next = change(current)
        if (next == current) return
        flags = next
        settings.setFirstSteps(userId, next.encode())
    }
}

@Composable
internal fun rememberFirstStepsState(
    /** Bumps after each care write the server confirmed here; a watering there unlocks `first_water`. */
    careWrites: Int,
    userId: String,
    settings: AppPreferencesStore,
    repo: PlantRepository,
    /** Null until the first load says whether the garden has plants. */
    hasPlants: Boolean?,
    online: Boolean,
    resumed: Boolean,
    push: PushTokens,
    homeWidgets: HomeWidgets?,
    /**
     * False for a host that only reads the state (Profile): it never stores flags, so the dashboard card stays
     * the only writer of the record.
     */
    persist: Boolean = true,
): FirstStepsState {
    val state = remember(userId) { FirstStepsState(userId, settings) }
    state.resumed = resumed
    val stored by remember(userId) {
        settings.observeFirstSteps(userId).map { FirstStepsFlags.decode(it) }
    }.collectAsState(initial = null)
    val trace by remember(repo) { repo.observeWateringTrace().catch { emit(null) } }.collectAsState(initial = null)
    val flags = stored
    state.flags = flags
    val widgetPlaced = remember(homeWidgets, state.widgetChecks, resumed) { homeWidgets?.isPlaced() }
    state.facts = FirstStepsFacts(
        hasPlants = hasPlants,
        watered = if (flags?.watered == true) true else trace,
        remindersOn = state.remindersLive ?: flags?.reminders,
        widgetPlaced = widgetPlaced,
    )

    // Hidden or finished for good: no server questions on its behalf.
    val active = flags != null && !flags.hidden && !flags.allSetClosed
    // The server knows reminders and waterings: ask on every return to the dashboard while it matters.
    LaunchedEffect(userId, resumed, online, active) {
        if (!resumed || !online || !active) return@LaunchedEffect
        try {
            state.remindersLive = push.subscriptionStatus()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // Unknown stays unknown: the last stored answer (or nothing) stands in.
        }
    }
    val askWatered = active && hasPlants == true && state.facts.watered != true && flags?.isSkipped(FirstStep.Water) != true
    state.waiting = firstStepsWaiting(
        active = active,
        hasPlants = hasPlants,
        askWatered = askWatered,
        wateredKnown = state.facts.watered != null,
        online = online,
        wateringAsked = state.wateringAsked,
    )
    LaunchedEffect(repo, resumed, online, askWatered, careWrites) {
        if (!resumed || !online || !askWatered) return@LaunchedEffect
        try {
            repo.progress.refresh()
            // The cached answer reaches the card through the database a frame later; release the hold after it.
            withTimeoutOrNull(2_000) { snapshotFlow { state.facts.watered }.first { it != null } }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // Offline or a server error: the cached answer (if any) stays.
        }
        state.wateringAsked = true
    }
    val view = state.view
    LaunchedEffect(view, state.facts, flags, persist) {
        if (!persist) return@LaunchedEffect
        state.update { it.afterShowing(view, state.facts) }
    }
    return state
}

/**
 * The card keeps what it shows (or stays away) while an answer that comes in a moment is missing: the plant list
 * is still loading, or the first watering question is on its way. Passing over such a step would flash a later
 * one (reminders) for a frame. Offline, or once the server answered or failed, an unknown watering is passed over.
 */
internal fun firstStepsWaiting(
    active: Boolean,
    hasPlants: Boolean?,
    askWatered: Boolean,
    wateredKnown: Boolean,
    online: Boolean,
    wateringAsked: Boolean,
): Boolean = active && (hasPlants == null || (askWatered && online && !wateredKnown && !wateringAsked))

/** The step shown on screen; it lags behind [FirstStepsState.view] while a tick plays. */
private sealed interface Shown {
    data object None : Shown

    data class Step(val open: FirstStepsView.Open, val ticked: Boolean) : Shown

    data class AllSet(val steps: Int) : Shown
}

/**
 * «First steps» card, variant B: one open step at a time, «Step N of M», an M-part bar. A step done by real
 * data ticks (check, haptic), then the card slides to the next one; «Hide this step» slides on at once.
 * «All set» celebrates once and goes away by itself. No motion when the system removes animations.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FirstStepsCard(
    state: FirstStepsState,
    onAction: (FirstStep) -> Unit,
    modifier: Modifier = Modifier,
    /** The open step's action is running (permission dialog, pin request). */
    busy: Boolean = false,
    /** A short line under the step, e.g. why reminders could not turn on. */
    message: String? = null,
) {
    val reduceMotion = LocalReduceMotion.current
    val scope = rememberCoroutineScope()
    val target = state.view
    var shown by remember { mutableStateOf<Shown>(Shown.None) }
    val waiting = state.waiting
    LaunchedEffect(target, waiting) {
        if (waiting) return@LaunchedEffect
        val before = shown
        val finished = before is Shown.Step && !before.ticked && when (target) {
            is FirstStepsView.Open -> before.open.step in target.done
            is FirstStepsView.AllSet -> true
            FirstStepsView.Hidden -> false
        }
        if (finished) {
            before as Shown.Step
            shown = before.copy(ticked = true)
            Haptics.success()
            delay(if (reduceMotion) Motion.FirstStepsTickReducedMs.toLong() else Motion.FirstStepsTickHoldMs.toLong())
        }
        shown = when (target) {
            is FirstStepsView.Open -> Shown.Step(target, ticked = false)
            is FirstStepsView.AllSet -> Shown.AllSet(target.steps.size)
            FirstStepsView.Hidden -> Shown.None
        }
    }

    AnimatedVisibility(
        visible = shown != Shown.None,
        enter = if (reduceMotion) EnterTransition.None else fadeIn() + expandVertically(),
        exit = if (reduceMotion) ExitTransition.None else fadeOut() + shrinkVertically(),
        modifier = modifier,
    ) {
        // Keeps the last content while the card shrinks away.
        var last by remember { mutableStateOf<Shown>(Shown.None) }
        if (shown != Shown.None) last = shown
        GtCard(modifier = Modifier.fillMaxWidth().testTag(FirstStepsTags.CARD)) {
            when (val content = last) {
                is Shown.AllSet -> AllSet(resumed = state.resumed, onClose = { scope.launch { state.update { it.closeAllSet() } } })
                is Shown.Step -> {
                    Header(
                        number = content.open.number,
                        total = content.open.steps.size,
                        onHideAll = {
                            Haptics.light()
                            scope.launch { state.update { it.hide() } }
                        },
                    )
                    Spacer(Modifier.height(Spacing.xs))
                    StepBar(content.open, content.ticked)
                    Spacer(Modifier.height(Spacing.md))
                    AnimatedContent(
                        targetState = content,
                        contentKey = { it.open.step },
                        transitionSpec = { stepTransition(reduceMotion) },
                        label = "firstStep",
                    ) { item ->
                        StepBody(
                            step = item.open.step,
                            ticked = item.ticked,
                            busy = busy,
                            message = message.takeIf { item.open.step == content.open.step },
                            onAction = { onAction(item.open.step) },
                            onHideStep = {
                                Haptics.light()
                                scope.launch { state.update { it.skip(item.open.step) } }
                            },
                        )
                    }
                }
                Shown.None -> {}
            }
        }
    }
}

private fun stepTransition(reduceMotion: Boolean): ContentTransform =
    if (reduceMotion) {
        EnterTransition.None togetherWith ExitTransition.None
    } else {
        ContentTransform(
            targetContentEnter = slideInHorizontally(tween(Motion.FirstStepsSlideMs)) { it / 3 } +
                fadeIn(tween(Motion.FirstStepsSlideMs)),
            initialContentExit = slideOutHorizontally(tween(Motion.FirstStepsSlideMs)) { -it / 3 } +
                fadeOut(tween(Motion.FirstStepsSlideMs)),
            sizeTransform = SizeTransform(clip = false),
        )
    }

@Composable
private fun Header(number: Int, total: Int, onHideAll: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(Res.string.firstSteps_title),
            style = MaterialTheme.typography.labelLarge,
            color = greenThumbExtendedColors().accentText,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        Text(
            text = stringResource(Res.string.firstSteps_stepOf, number, total),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        GtIconButton(
            onClick = onHideAll,
            contentDescription = stringResource(Res.string.firstSteps_hideAll),
            selectable = false,
            plain = true,
            modifier = Modifier.testTag(FirstStepsTags.HIDE_ALL),
        ) {
            GtCloseMark(tint = scheme.onSurfaceVariant, modifier = Modifier.size(Spacing.lg))
        }
    }
}

/** One segment per step: done ones fill from the start, the open one is lit faintly. */
@Composable
private fun StepBar(open: FirstStepsView.Open, ticked: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val reduceMotion = LocalReduceMotion.current
    val doneCount = open.done.size + if (ticked) 1 else 0
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
        modifier = Modifier.fillMaxWidth().semantics {
            progressBarRangeInfo = ProgressBarRangeInfo(doneCount.toFloat(), 0f..open.steps.size.toFloat(), open.steps.size)
        },
    ) {
        open.steps.forEach { step ->
            val done = step in open.done || (ticked && step == open.step)
            val fill by animateFloatAsState(
                targetValue = if (done) 1f else 0f,
                animationSpec = if (reduceMotion) tween(0) else tween(Motion.FirstStepsFillMs, easing = Motion.OutCubic),
                label = "stepFill",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(Spacing.xxs)
                    .background(
                        if (step == open.step) scheme.primary.copy(alpha = OpenSegmentAlpha) else scheme.surfaceVariant,
                        Radii.pill,
                    ),
            ) {
                if (fill > 0f) {
                    Box(Modifier.fillMaxWidth(fill).fillMaxHeight().background(scheme.primary, Radii.pill))
                }
            }
        }
    }
}

private const val OpenSegmentAlpha = 0.35f

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepBody(
    step: FirstStep,
    ticked: Boolean,
    busy: Boolean,
    message: String?,
    onAction: () -> Unit,
    onHideStep: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val texts = stepTexts(step)
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            StepMark(step = step, ticked = ticked)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = texts.title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
                Text(text = texts.body, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                if (message != null) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                        modifier = Modifier.padding(top = Spacing.xxs).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        }
        Spacer(Modifier.height(Spacing.md))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
        ) {
            PrimaryButton(
                text = texts.action,
                onClick = onAction,
                enabled = !busy && !ticked,
                modifier = Modifier.testTag(FirstStepsTags.ACTION),
            )
            Text(
                text = stringResource(Res.string.firstSteps_hideStep),
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .heightIn(min = Sizes.touch)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        enabled = !ticked,
                        onClick = onHideStep,
                    )
                    .padding(horizontal = Spacing.xs)
                    .wrapContentHeight(Alignment.CenterVertically)
                    .testTag(FirstStepsTags.HIDE_STEP),
            )
        }
    }
}

/** The step's own mark in a soft circle; on a tick the circle fills and a check pops in. */
@Composable
private fun StepMark(step: FirstStep, ticked: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val reduceMotion = LocalReduceMotion.current
    val pop = remember(step) { Animatable(if (ticked) 1f else 0f) }
    LaunchedEffect(ticked) {
        if (!ticked) return@LaunchedEffect
        if (reduceMotion) pop.snapTo(1f) else pop.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium))
    }
    Box(
        modifier = Modifier
            .size(StepMarkCircle)
            .background(if (ticked) scheme.primary else scheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (ticked) {
            GtTickMark(
                tint = scheme.onPrimary,
                modifier = Modifier.size(Spacing.xl).graphicsLayer { scaleX = pop.value; scaleY = pop.value },
            )
        } else {
            stepMark(step)(greenThumbExtendedColors().accentText, Modifier.size(Spacing.xl))
        }
    }
}

private val StepMarkCircle = Spacing.xxl + Spacing.lg

private fun stepMark(step: FirstStep): @Composable (Color, Modifier) -> Unit = when (step) {
    FirstStep.Plant -> { tint, modifier -> GtLeafMark(tint, modifier) }
    FirstStep.Water -> { tint, modifier -> GtWaterDropMark(tint, modifier) }
    FirstStep.Reminders -> { tint, modifier -> GtBellMark(tint, modifier) }
    FirstStep.Widget -> { tint, modifier -> GtWidgetMark(tint, modifier) }
}

private class StepTexts(val title: String, val body: String, val action: String)

@Composable
private fun stepTexts(step: FirstStep): StepTexts = when (step) {
    FirstStep.Plant -> StepTexts(
        stringResource(Res.string.firstSteps_plantTitle),
        stringResource(Res.string.firstSteps_plantBody),
        stringResource(Res.string.firstSteps_plantAction),
    )
    FirstStep.Water -> StepTexts(
        stringResource(Res.string.firstSteps_waterTitle),
        stringResource(Res.string.firstSteps_waterBody),
        stringResource(Res.string.firstSteps_waterAction),
    )
    FirstStep.Reminders -> StepTexts(
        stringResource(Res.string.firstSteps_remindTitle),
        stringResource(Res.string.firstSteps_remindBody),
        stringResource(Res.string.firstSteps_remindAction),
    )
    FirstStep.Widget -> StepTexts(
        stringResource(Res.string.firstSteps_widgetTitle),
        stringResource(Res.string.firstSteps_widgetBody),
        stringResource(Res.string.firstSteps_widgetAction),
    )
}

/**
 * «All set»: the app's watering burst from the check, then the card goes away by itself. The hold counts only
 * while the app is in front and starts again in full on each return, so a user who placed the widget and
 * stayed on the home screen still sees it.
 */
@Composable
private fun AllSet(resumed: Boolean, onClose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    LaunchedEffect(resumed) {
        if (!resumed) return@LaunchedEffect
        delay(Motion.FirstStepsAllSetHoldMs.toLong())
        onClose()
    }
    // «Close» gets its own row under the text, so the body keeps the full width at large font and on narrow phones.
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier.size(StepMarkCircle).background(scheme.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { GtTickMark(tint = scheme.onPrimary, modifier = Modifier.size(Spacing.xl)) }
                GtWaterParticles(modifier = Modifier.matchParentSize())
            }
            Column(modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(
                    text = stringResource(Res.string.firstSteps_allSetTitle),
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onSurface,
                )
                Text(
                    text = stringResource(Res.string.firstSteps_allSetBody),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = stringResource(Res.string.firstSteps_close),
            style = MaterialTheme.typography.labelLarge,
            color = greenThumbExtendedColors().accentText,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.End)
                .heightIn(min = Sizes.touch)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onClose,
                )
                .padding(horizontal = Spacing.xs)
                .wrapContentHeight(Alignment.CenterVertically)
                .testTag(FirstStepsTags.CLOSE),
        )
    }
}
