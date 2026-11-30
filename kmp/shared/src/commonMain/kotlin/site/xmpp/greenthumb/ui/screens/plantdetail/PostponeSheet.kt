package site.xmpp.greenthumb.ui.screens.plantdetail

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import org.jetbrains.compose.resources.stringResource
import site.xmpp.greenthumb.ui.components.GtClockMark
import site.xmpp.greenthumb.ui.components.GtModal
import site.xmpp.greenthumb.ui.components.GtSheetRow
import site.xmpp.greenthumb.ui.components.GtSheetRowRole
import site.xmpp.greenthumb.ui.components.GtSheetTitle
import site.xmpp.greenthumb.ui.components.SecondaryButton
import site.xmpp.greenthumb.ui.res.Res
import site.xmpp.greenthumb.ui.res.plantDetails_cancel
import site.xmpp.greenthumb.ui.res.plantDetails_postpone
import site.xmpp.greenthumb.ui.res.plantDetails_postponeA11y
import site.xmpp.greenthumb.ui.res.plantDetails_postponeMoist
import site.xmpp.greenthumb.ui.res.plantDetails_postponeTitle
import site.xmpp.greenthumb.ui.res.plantDetails_postponeTomorrow

/** Два ответа окна переноса — то, что уходит в `POST /api/plants/:id/postpone`. */
internal enum class PostponeChoice(val days: Int, val soilMoist: Boolean) {
    /** «Да, отложить на 2 дня»: почва ещё влажная. */
    Moist(days = 2, soilMoist = true),

    /** «Нет, напомнить завтра»: почва не влажная. */
    Tomorrow(days = 1, soilMoist = false),
}

internal object PostponeTags {
    const val ACTION = "plantDetail_postpone"
    const val MOIST = "postpone_moist"
    const val TOMORROW = "postpone_tomorrow"
    const val CANCEL = "postpone_cancel"
}

/** «Отложить» под кнопкой полива; экран показывает её, только пока полив нужен. */
@Composable
internal fun PostponeAction(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(Res.string.plantDetails_postponeA11y)
    SecondaryButton(
        text = stringResource(Res.string.plantDetails_postpone),
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = description }
            .testTag(PostponeTags.ACTION),
    )
}

/**
 * Окно «Почва ещё влажная?». «Отмена», системный «Назад» и тап мимо окна зовут только [onDismiss]; выбор
 * зовёт [onChoice], а вызывающий закрывает окно и отсекает второй тап.
 */
@Composable
internal fun PostponeSheet(onChoice: (PostponeChoice) -> Unit, onDismiss: () -> Unit) {
    GtModal(onDismissRequest = onDismiss) {
        GtSheetTitle(stringResource(Res.string.plantDetails_postponeTitle))
        GtSheetRow(
            label = stringResource(Res.string.plantDetails_postponeMoist),
            icon = { GtClockMark(it) },
            onClick = { onChoice(PostponeChoice.Moist) },
            modifier = Modifier.testTag(PostponeTags.MOIST),
        )
        GtSheetRow(
            label = stringResource(Res.string.plantDetails_postponeTomorrow),
            icon = { GtClockMark(it) },
            onClick = { onChoice(PostponeChoice.Tomorrow) },
            modifier = Modifier.testTag(PostponeTags.TOMORROW),
        )
        GtSheetRow(
            label = stringResource(Res.string.plantDetails_cancel),
            icon = null,
            role = GtSheetRowRole.Cancel,
            onClick = onDismiss,
            modifier = Modifier.testTag(PostponeTags.CANCEL),
        )
    }
}
