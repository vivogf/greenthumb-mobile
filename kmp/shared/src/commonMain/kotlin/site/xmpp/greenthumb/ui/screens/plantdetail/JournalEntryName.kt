package site.xmpp.greenthumb.ui.screens.plantdetail

import androidx.compose.runtime.Composable
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import site.xmpp.greenthumb.core.network.CareEventDto
import site.xmpp.greenthumb.core.network.CareEventType
import site.xmpp.greenthumb.ui.res.Res
import site.xmpp.greenthumb.ui.res.journal_postponeSoilMoist
import site.xmpp.greenthumb.ui.res.journal_postponed

/** Longest note preview in the delete dialog, in UTF-16 chars, before «…». */
internal const val JOURNAL_NOTE_PREVIEW_MAX = 60

/**
 * How the journal names one entry: the row shows [typeLabel] and [date] in its columns, and the delete dialog
 * uses [dialogDate] for the same calendar day. The row keeps day/month and year split into two lines; the dialog
 * uses one platform-formatted date, because year order and punctuation are locale-specific. [notePreview] is set
 * for a note with text. Запись переноса с числом дней называется по [postponeDays] и [soilMoist] вместо
 * [typeLabel] («Отложили на 2 дня · почва влажная»).
 */
internal data class JournalEntryName(
    val typeLabel: StringResource,
    val date: JournalDate,
    val dialogDate: String,
    val notePreview: String?,
    val postponeDays: Int? = null,
    val soilMoist: Boolean = false,
)

internal fun journalEntryName(entry: CareEventDto, locale: String, today: LocalDate): JournalEntryName =
    JournalEntryName(
        typeLabel = journalTypeLabel(entry.type),
        date = journalDate(entry.occurredOn, locale, today),
        dialogDate = journalDialogDate(entry.occurredOn, locale, today),
        notePreview = entry.note
            ?.takeIf { entry.type == CareEventType.NOTE }
            ?.let(::journalNotePreview)
            ?.takeIf { it.isNotEmpty() },
        postponeDays = entry.postponeDays?.takeIf { entry.type == CareEventType.POSTPONE && it > 0 },
        soilMoist = entry.type == CareEventType.POSTPONE && entry.soilMoist == true,
    )

/** Текст типа в строке; окно удаления берёт тот же текст. */
@Composable
internal fun JournalEntryName.typeText(): String {
    val days = postponeDays ?: return stringResource(typeLabel)
    val postponed = pluralStringResource(Res.plurals.journal_postponed, days, days)
    return if (soilMoist) "$postponed · ${stringResource(Res.string.journal_postponeSoilMoist)}" else postponed
}

/** The care line «Подкормили · 1 авг.» in the delete dialog: type label and the dialog's locale-aware date. */
internal fun careEntryLine(typeLabel: String, dialogDate: String): String = "$typeLabel · $dialogDate"

/** The entry's line in the delete dialog: a note's preview, otherwise the care line. */
@Composable
internal fun JournalEntryName.dialogName(): String =
    notePreview ?: careEntryLine(typeText(), dialogDate)

/**
 * A note on one line: every run of whitespace (line breaks included) becomes one space, the ends are trimmed.
 * Up to [max] chars it is shown whole; a longer one keeps its first [max] chars plus «…». A cut that would
 * fall inside a surrogate pair (an emoji such as 🌱) drops the whole pair, so no broken char is left.
 */
internal fun journalNotePreview(text: String, max: Int = JOURNAL_NOTE_PREVIEW_MAX): String {
    // Char.isWhitespace, not the regex \s: on the JVM \s misses U+2028, NBSP and other Unicode spaces.
    val oneLine = buildString {
        for (char in text) {
            if (!char.isWhitespace()) append(char) else if (isNotEmpty() && last() != ' ') append(' ')
        }
    }.trimEnd()
    if (oneLine.length <= max) return oneLine
    val end = if (oneLine[max - 1].isHighSurrogate()) max - 1 else max
    return oneLine.substring(0, end) + "…"
}
