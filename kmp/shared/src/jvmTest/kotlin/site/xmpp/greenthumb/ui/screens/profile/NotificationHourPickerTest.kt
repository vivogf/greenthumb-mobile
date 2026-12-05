package site.xmpp.greenthumb.ui.screens.profile

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import site.xmpp.greenthumb.core.platform.AppEnvironment
import site.xmpp.greenthumb.ui.theme.GreenThumbTheme
import kotlin.test.Test

/** The reminder hour picker (Profile and the «First steps» card) opens with the selected hour in view. */
@OptIn(ExperimentalTestApi::class)
class NotificationHourPickerTest {

    @Test
    fun opens_scrolled_to_the_selected_hour() = runSkikoComposeUiTest {
        setContent {
            AppEnvironment(customAppLocale = "en") {
                GreenThumbTheme(darkTheme = false) {
                    NotificationHourPicker(currentHour = 20, onPick = {}, onDismiss = {})
                }
            }
        }
        waitForIdle()
        onNodeWithText(hourLabel(20)).assertIsDisplayed()
        onNodeWithText(hourLabel(0)).assertIsNotDisplayed()
    }
}
