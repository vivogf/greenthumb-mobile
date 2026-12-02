package site.xmpp.greenthumb.data

import kotlinx.serialization.Serializable
import site.xmpp.greenthumb.core.network.ApiClient

/** The «First steps» of a new user, in card order. [Widget] exists only where the platform can place our widget. */
public enum class FirstStep(public val wire: String) {
    Plant("plant"),
    Water("water"),
    Reminders("reminders"),
    Widget("widget"),
}

/**
 * Local part of the card state, one record per user (`AppSettingsKeys.firstSteps`). Only what has no
 * trace in real data lives here: the user's own choices (hidden, skipped steps) and sticky copies of
 * facts that the app can lose sight of (a watering whose server echo is not cached yet, the last known
 * reminder status for offline starts).
 */
@Serializable
public data class FirstStepsFlags(
    /** The header «×» hid the whole card. */
    val hidden: Boolean = false,
    /** [FirstStep.wire] of steps skipped with «Hide this step». */
    val skipped: Set<String> = emptySet(),
    /** A watering was seen once; a later empty cache does not undo it. */
    val watered: Boolean = false,
    /** Last known reminder status; null before the first answer. */
    val reminders: Boolean? = null,
    /** The card once showed an open step. Only such a user later sees «All set». */
    val shownOpen: Boolean = false,
    /** «All set» was shown and closed. */
    val allSetClosed: Boolean = false,
) {
    public fun encode(): String = ApiClient.json.encodeToString(serializer(), this)

    public fun isSkipped(step: FirstStep): Boolean = step.wire in skipped

    public fun skip(step: FirstStep): FirstStepsFlags = copy(skipped = skipped + step.wire)

    public fun hide(): FirstStepsFlags = copy(hidden = true)

    public fun closeAllSet(): FirstStepsFlags = copy(allSetClosed = true)

    /** Profile «Show first steps»: the card comes back with every open step; when nothing is open, as «All set». */
    public fun showAgain(): FirstStepsFlags =
        copy(hidden = false, skipped = emptySet(), shownOpen = true, allSetClosed = false)

    public companion object {
        /** Unreadable or missing → defaults: a broken record must not hide or lock the card. */
        public fun decode(raw: String?): FirstStepsFlags =
            raw?.let { runCatching { ApiClient.json.decodeFromString(serializer(), it) }.getOrNull() } ?: FirstStepsFlags()
    }
}

/**
 * Real data behind the ticks. Null means «not known yet» (first load, offline without a cached answer): such a
 * step is neither ticked nor shown. [widgetPlaced] is null where the platform has no widget step.
 */
public data class FirstStepsFacts(
    val hasPlants: Boolean?,
    val watered: Boolean?,
    val remindersOn: Boolean?,
    val widgetPlaced: Boolean?,
)

public sealed interface FirstStepsView {
    /** Nothing to show: hidden, everything done before the card ever showed, or every open step skipped. */
    public data object Hidden : FirstStepsView

    /** One open step; [number] is its 1-based place among [steps]. */
    public data class Open(
        val step: FirstStep,
        val number: Int,
        val steps: List<FirstStep>,
        val done: Set<FirstStep>,
    ) : FirstStepsView

    public data class AllSet(val steps: List<FirstStep>) : FirstStepsView
}

public fun FirstStepsFacts.steps(): List<FirstStep> =
    if (widgetPlaced == null) FirstStep.entries - FirstStep.Widget else FirstStep.entries

private fun FirstStepsFacts.fact(step: FirstStep): Boolean? = when (step) {
    FirstStep.Plant -> hasPlants
    FirstStep.Water -> watered
    FirstStep.Reminders -> remindersOn
    FirstStep.Widget -> widgetPlaced
}

public fun FirstStepsFacts.isDone(step: FirstStep): Boolean = fact(step) == true

/** Known to be not done: only such a step can be the open one. */
public fun FirstStepsFacts.isKnownOpen(step: FirstStep): Boolean = fact(step) == false

/**
 * Whether Profile shows «Show first steps». The row stays while any step is open, also when the card is hidden
 * with «×» (the row is the only way back), and goes away once every step is known to be done. A fact that is
 * not known yet (first load, offline without a cached answer) keeps the row: hiding it on a guess could leave
 * an open step with no way back to it, while a row that turns out not to be needed costs one harmless tap.
 */
public fun firstStepsRowShown(facts: FirstStepsFacts): Boolean = facts.steps().any { !facts.isDone(it) }

/**
 * What the card shows. A step is done by real data only; «Hide this step» only moves past it. A step whose
 * fact is not known yet is passed over, so an offline start never asks for something already done. «All set»
 * appears only to a user who saw an open step, so an existing user who already did everything never sees
 * the card.
 */
public fun firstStepsView(facts: FirstStepsFacts, flags: FirstStepsFlags): FirstStepsView {
    val steps = facts.steps()
    val done = steps.filter { facts.isDone(it) }.toSet()
    if (done.size == steps.size) {
        return if (flags.shownOpen && !flags.allSetClosed && !flags.hidden) FirstStepsView.AllSet(steps) else FirstStepsView.Hidden
    }
    if (flags.hidden) return FirstStepsView.Hidden
    val current = steps.firstOrNull { facts.isKnownOpen(it) && !flags.isSkipped(it) } ?: return FirstStepsView.Hidden
    return FirstStepsView.Open(current, steps.indexOf(current) + 1, steps, done)
}

/**
 * Flags after the card rendered [view] with [facts]: remembers that an open step was shown and keeps the
 * sticky facts. Returns the same instance when nothing changed, so callers can skip the write.
 */
public fun FirstStepsFlags.afterShowing(view: FirstStepsView, facts: FirstStepsFacts): FirstStepsFlags {
    var next = this
    if (view is FirstStepsView.Open && !shownOpen) next = next.copy(shownOpen = true)
    if (facts.watered == true && !watered) next = next.copy(watered = true)
    if (facts.remindersOn != null && reminders != facts.remindersOn) next = next.copy(reminders = facts.remindersOn)
    return next
}
