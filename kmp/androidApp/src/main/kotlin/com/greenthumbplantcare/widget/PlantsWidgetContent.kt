package com.greenthumbplantcare.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.ButtonDefaults
import androidx.glance.GlanceModifier
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import site.xmpp.greenthumb.data.WidgetRow
import site.xmpp.greenthumb.data.WidgetUi

/** Localized widget texts, resolved before composition so the content stays a pure function of its input. */
data class WidgetTexts(
    val title: String,
    val allWatered: String,
    val noPlants: String,
    val signedOut: String,
    val dueToday: String,
    val overdue: (Int) -> String,
    val more: (Int) -> String,
    /** Надпись кнопки полива в строке. */
    val water: String,
    /** Озвучиваемое имя кнопки полива; называет растение. */
    val waterDescription: (String) -> String,
)

private val background = ColorProvider(day = Color(0xFFF3F7EF), night = Color(0xFF1E2A1F))
private val primaryText = ColorProvider(day = Color(0xFF1C1B1F), night = Color(0xFFE6E1D6))
private val secondaryText = ColorProvider(day = Color(0xFF55605A), night = Color(0xFFB7C2B8))
private val accent = ColorProvider(day = Color(0xFF2E7D32), night = Color(0xFF81C784))
private val overdue = ColorProvider(day = Color(0xFFC62828), night = Color(0xFFEF9A9A))
private val onAccent = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF10301A))

/**
 * Widget body. [openPlant] builds the tap action of one row (the exact plant), [openApp] is the tap
 * action of the rest of the widget. [waterPlant] — действие кнопки «Полил» показанной строки; кнопка есть только у
 * показанных строк к поливу, у остальных состояний и у строки «ещё N» её нет.
 */
@Composable
fun PlantsWidgetContent(
    ui: WidgetUi,
    texts: WidgetTexts,
    openPlant: (String) -> Action,
    openApp: Action,
    waterPlant: (String) -> Action,
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(background)
            .cornerRadius(16.dp)
            .padding(12.dp)
            .clickable(openApp),
    ) {
        Text(
            text = texts.title,
            style = TextStyle(color = accent, fontSize = 15.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Spacer(GlanceModifier.height(6.dp))
        when (ui) {
            WidgetUi.SignedOut -> Message(texts.signedOut)
            WidgetUi.NoPlants -> Message(texts.noPlants)
            WidgetUi.AllWatered -> Message(texts.allWatered)
            // Строка с кнопкой выше строки с текстом: пять строк в виджет 3×2 не влезают,
            // а обрезанная снизу кнопка всё ещё нажимается. Список прокручивается, каждая
            // показанная строка достижима при любом размере виджета.
            is WidgetUi.Due -> LazyColumn(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                items(ui.rows) { row -> PlantRow(row, texts, openPlant(row.plantId), waterPlant(row.plantId)) }
                if (ui.moreCount > 0) {
                    item {
                        Text(
                            text = texts.more(ui.moreCount),
                            style = TextStyle(color = secondaryText, fontSize = 13.sp),
                            maxLines = 1,
                            modifier = GlanceModifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Message(text: String) {
    Text(text = text, style = TextStyle(color = primaryText, fontSize = 14.sp))
}

@Composable
private fun PlantRow(row: WidgetRow, texts: WidgetTexts, open: Action, water: Action) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 3.dp).clickable(open),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Срок под именем, а не рядом: иначе узкий виджет оставляет имени 5–6 букв.
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = row.name,
                style = TextStyle(color = primaryText, fontSize = 14.sp),
                maxLines = 1,
            )
            val late = row.daysUntil < 0
            Text(
                text = if (late) texts.overdue(-row.daysUntil) else texts.dueToday,
                style = TextStyle(color = if (late) overdue else accent, fontSize = 12.sp),
                maxLines = 1,
            )
        }
        Spacer(GlanceModifier.width(8.dp))
        Button(
            text = texts.water,
            onClick = water,
            modifier = GlanceModifier.semantics { contentDescription = texts.waterDescription(row.name) },
            colors = ButtonDefaults.buttonColors(backgroundColor = accent, contentColor = onAccent),
            style = TextStyle(color = onAccent, fontSize = 13.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
    }
}
