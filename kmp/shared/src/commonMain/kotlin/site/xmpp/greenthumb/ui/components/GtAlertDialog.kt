package site.xmpp.greenthumb.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import site.xmpp.greenthumb.ui.theme.Spacing

/**
 * Замена `components/AlertDialog.tsx`.
 *
 * Кнопка: сначала закрыть, потом callback (навигация из onClick не остаётся
 * под модалкой). Подложка и back: если есть кнопка Cancel — её callback,
 * затем закрытие. Пустой список кнопок — одна OK, как в RN.
 */
enum class GtAlertButtonStyle { Default, Cancel, Destructive }

data class GtAlertButton(
    val text: String,
    val style: GtAlertButtonStyle = GtAlertButtonStyle.Default,
    val onClick: () -> Unit = {},
)

data class GtAlertRequest(
    val title: String,
    val message: String?,
    val buttons: List<GtAlertButton>,
)

class GtAlertController {
    var request by mutableStateOf<GtAlertRequest?>(null)
        private set

    fun show(
        title: String,
        message: String? = null,
        buttons: List<GtAlertButton> = listOf(GtAlertButton(text = "OK")),
    ) {
        request = GtAlertRequest(title, message, buttons.ifEmpty { listOf(GtAlertButton(text = "OK")) })
    }

    fun dismiss() {
        request = null
    }
}

@Composable
fun rememberGtAlertController(): GtAlertController = remember { GtAlertController() }

@Composable
fun GtAlertDialogHost(controller: GtAlertController) {
    val request = controller.request ?: return
    GtAlertDialog(
        title = request.title,
        message = request.message,
        buttons = request.buttons,
        onDismissRequest = controller::dismiss,
    )
}

@Composable
fun GtAlertDialog(
    title: String,
    onDismissRequest: () -> Unit,
    message: String? = null,
    buttons: List<GtAlertButton> = listOf(GtAlertButton(text = "OK")),
    /** What the dialog is about (the entry being deleted, for example): its own line between title and message. */
    subject: String? = null,
) {
    val resolved = buttons.ifEmpty { listOf(GtAlertButton(text = "OK")) }
    val scheme = MaterialTheme.colorScheme
    GtModal(
        onDismissRequest = {
            resolved.firstOrNull { it.style == GtAlertButtonStyle.Cancel }?.onClick?.invoke()
            onDismissRequest()
        },
    ) {
        Text(
            text = title,
            modifier = Modifier.padding(
                start = Spacing.xl,
                end = Spacing.xl,
                top = Spacing.xl,
                bottom = Spacing.xs,
            ),
            style = MaterialTheme.typography.titleMedium,
            color = scheme.onSurface,
        )
        if (!subject.isNullOrEmpty()) {
            Text(
                text = subject,
                modifier = Modifier
                    .padding(horizontal = Spacing.xl)
                    .padding(bottom = Spacing.sm)
                    .testTag("alert_subject"),
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurface,
            )
        }
        if (!message.isNullOrEmpty()) {
            Text(
                text = message,
                modifier = Modifier
                    .padding(horizontal = Spacing.xl)
                    .padding(bottom = Spacing.xl),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        } else {
            Spacer(modifier = Modifier.height(Spacing.sm))
        }
        HorizontalDivider(color = scheme.outline)
        GtAlertFooter(buttons = resolved, onDismissRequest = onDismissRequest)
    }
}

/**
 * Footer with equal-width buttons separated by full-height dividers.
 *
 * The footer height is the tallest button's intrinsic height at the exact
 * slot width (floor 44 dp), then everything is measured once at that exact
 * size. A wrapped label (Turkish, font scale 1.15+) grows the footer instead
 * of clipping at the old fixed 44 dp. Row weights plus intrinsic measurement
 * are not used on purpose: their weight unit rounds up by up to 1 px, so the
 * intrinsic pass and the real pass can disagree about the line breaks.
 */
@Composable
private fun GtAlertFooter(
    buttons: List<GtAlertButton>,
    onDismissRequest: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val dividerWidth = Spacing.xxs / 4
    val minHeight = Spacing.xxl + Spacing.xl

    @Composable
    fun FooterButton(button: GtAlertButton) {
        val color = when (button.style) {
            GtAlertButtonStyle.Destructive -> scheme.error
            GtAlertButtonStyle.Cancel -> scheme.onSurfaceVariant
            GtAlertButtonStyle.Default -> scheme.tertiary
        }
        TextButton(
            onClick = {
                onDismissRequest()
                button.onClick()
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = button.text,
                color = color,
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
            )
        }
    }

    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            buttons.forEachIndexed { index, button ->
                if (index > 0) {
                    Box(modifier = Modifier.background(scheme.outline))
                }
                FooterButton(button)
            }
        },
    ) { measurables, constraints ->
        val dividerPx = dividerWidth.roundToPx().coerceAtLeast(1)
        val count = buttons.size
        val available = (constraints.maxWidth - dividerPx * (count - 1)).coerceAtLeast(0)
        val slotWidth = if (count > 0) available / count else 0
        // The pixels lost to integer division go to the last button, so the footer reaches the right edge.
        val lastSlotWidth = slotWidth + (available - slotWidth * count)
        val lastIndex = measurables.lastIndex
        // The footer height comes from intrinsic measurement at the exact
        // slot width — no Row weights anywhere, so the weight unit rounding
        // that clipped a third line at font scale 1.17 cannot happen.
        val contentHeight = measurables.mapIndexedNotNull { index, measurable ->
            val isButton = index % 2 == 0
            if (isButton) measurable.minIntrinsicHeight(slotWidth) else null
        }.maxOrNull() ?: 0
        val footerHeight = maxOf(contentHeight, minHeight.roundToPx())
            .coerceIn(constraints.minHeight, constraints.maxHeight)
        val childConstraints = measurables.mapIndexed { index, _ ->
            val isButton = index % 2 == 0
            val width = when {
                !isButton -> dividerPx
                index == lastIndex -> lastSlotWidth
                else -> slotWidth
            }
            Constraints(
                minWidth = width,
                maxWidth = width,
                minHeight = footerHeight,
                maxHeight = footerHeight,
            )
        }
        val placeables = measurables.mapIndexed { index, measurable ->
            measurable.measure(childConstraints[index])
        }
        layout(constraints.maxWidth, footerHeight) {
            var x = 0
            placeables.forEachIndexed { index, placeable ->
                val isButton = index % 2 == 0
                placeable.place(x, 0)
                x += if (isButton) slotWidth else dividerPx
            }
        }
    }
}
