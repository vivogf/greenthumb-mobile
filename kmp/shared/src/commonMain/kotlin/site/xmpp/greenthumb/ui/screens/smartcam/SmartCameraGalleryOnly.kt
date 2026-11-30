package site.xmpp.greenthumb.ui.screens.smartcam

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.CoroutineScope
import org.jetbrains.compose.resources.stringResource
import site.xmpp.greenthumb.ui.components.GtCloseMark
import site.xmpp.greenthumb.ui.components.GtGalleryMark
import site.xmpp.greenthumb.ui.components.PrimaryButton
import site.xmpp.greenthumb.ui.components.gtButtonWidth
import site.xmpp.greenthumb.ui.res.Res
import site.xmpp.greenthumb.ui.res.smartcam_choosePhoto
import site.xmpp.greenthumb.ui.res.smartcam_closeGallery
import site.xmpp.greenthumb.ui.theme.CameraChrome
import site.xmpp.greenthumb.ui.theme.Sizes
import site.xmpp.greenthumb.ui.theme.Spacing

/**
 * The smart camera start screen where the app has no camera of its own (iOS): ✕ and the plant chip on top, the hint
 * of the mode, «Растение · Болезнь» and one «Выбрать из галереи». There is no preview, shutter, flash or "camera
 * unavailable" card, and ✕ and the cover-load-failure hint do not mention a camera. The picked photo goes to the
 * same after-shot screen, and only its send button sends it.
 */
@Composable
internal fun GalleryOnlyStart(
    controller: SmartCameraController,
    onClose: () -> Unit,
    /** Runs the gallery pick, which stays open across an Activity recreation. */
    pickScope: CoroutineScope,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraChrome.background)
            .testTag("smartcam_screen"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                ChromeButton(
                    label = stringResource(Res.string.smartcam_closeGallery),
                    onClick = onClose,
                    modifier = Modifier.testTag("smartcam_close"),
                ) { GtCloseMark(tint = CameraChrome.content, modifier = Modifier.size(Sizes.iconSlot)) }
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    controller.activePlant?.let { PlantChip(it, onClear = controller::clearPlant) }
                }
                // Same width as ✕, so the chip stays centred.
                Spacer(Modifier.size(Sizes.touch))
            }
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = Spacing.lg),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                ) {
                    GtGalleryMark(tint = CameraChrome.content, modifier = Modifier.size(Sizes.cameraShutter))
                    ModeHint(controller.mode, photoLoadFailed = controller.photoLoadFailed, galleryOnly = true)
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ModeSelector(selected = controller.mode, onSelect = controller::selectMode)
                Spacer(Modifier.size(Spacing.lg))
                PrimaryButton(
                    text = stringResource(Res.string.smartcam_choosePhoto),
                    onClick = { controller.chooseFromGallery(pickScope) },
                    enabled = !controller.picking,
                    modifier = Modifier.gtButtonWidth().testTag("smartcam_gallery"),
                )
            }
        }
    }
}
