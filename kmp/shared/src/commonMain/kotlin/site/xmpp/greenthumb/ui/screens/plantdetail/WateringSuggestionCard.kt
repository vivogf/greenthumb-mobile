package site.xmpp.greenthumb.ui.screens.plantdetail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import site.xmpp.greenthumb.data.WateringSuggestion
import site.xmpp.greenthumb.ui.components.GtCard
import site.xmpp.greenthumb.ui.components.PrimaryButton
import site.xmpp.greenthumb.ui.components.SecondaryButton
import site.xmpp.greenthumb.ui.res.Res
import site.xmpp.greenthumb.ui.res.plantDetails_suggestionChange
import site.xmpp.greenthumb.ui.res.plantDetails_suggestionEvery
import site.xmpp.greenthumb.ui.res.plantDetails_suggestionInstead
import site.xmpp.greenthumb.ui.res.plantDetails_suggestionNotNow
import site.xmpp.greenthumb.ui.res.plantDetails_suggestionText
import site.xmpp.greenthumb.ui.theme.Spacing

internal object SuggestionTags {
    const val CARD = "plantDetail_suggestion"
    const val TEXT = "plantDetail_suggestionText"
    const val CHANGE = "plantDetail_suggestionChange"
    const val NOT_NOW = "plantDetail_suggestionNotNow"
}

/** Текст карточки: «Похоже, <name> можно поливать раз в N дн. вместо M.» с плюралами для N и M. */
@Composable
internal fun suggestionText(plantName: String, suggestion: WateringSuggestion): String = stringResource(
    Res.string.plantDetails_suggestionText,
    plantName,
    pluralStringResource(Res.plurals.plantDetails_suggestionEvery, suggestion.suggestedDays, suggestion.suggestedDays),
    pluralStringResource(Res.plurals.plantDetails_suggestionInstead, suggestion.currentDays, suggestion.currentDays),
)

/**
 * Карточка подсказки частоты полива (architecture §3.4). Текст переносится по строкам, кнопки стоят
 * отдельным рядом, поэтому длинное имя растения их не обрезает.
 */
@Composable
internal fun WateringSuggestionCard(
    plantName: String,
    suggestion: WateringSuggestion,
    busy: Boolean,
    onChange: () -> Unit,
    onNotNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GtCard(modifier = modifier.testTag(SuggestionTags.CARD)) {
        Text(
            text = suggestionText(plantName, suggestion),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag(SuggestionTags.TEXT),
        )
        Spacer(modifier = Modifier.height(Spacing.md))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            SecondaryButton(
                text = stringResource(Res.string.plantDetails_suggestionNotNow),
                onClick = onNotNow,
                enabled = !busy,
                modifier = Modifier.weight(1f).testTag(SuggestionTags.NOT_NOW),
            )
            PrimaryButton(
                text = stringResource(Res.string.plantDetails_suggestionChange),
                onClick = onChange,
                enabled = !busy,
                modifier = Modifier.weight(1f).testTag(SuggestionTags.CHANGE),
            )
        }
    }
}
