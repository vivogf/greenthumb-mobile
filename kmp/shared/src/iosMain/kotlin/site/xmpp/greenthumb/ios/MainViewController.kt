package site.xmpp.greenthumb.ios

import androidx.compose.ui.window.ComposeUIViewController
import platform.Foundation.NSBundle
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIViewController
import site.xmpp.greenthumb.App
import site.xmpp.greenthumb.ui.screens.diagnosis.ApiPlantDiagnoser
import site.xmpp.greenthumb.ui.screens.species.ApiSpeciesIdentifier

/**
 * Root view controller of the app scene. Swift: `MainViewControllerKt.MainViewController()`,
 * called by `SceneDelegate`. All objects come from [IosAppGraph], so a reconnected scene reuses
 * them.
 */
public fun MainViewController(): UIViewController {
    val graph = IosAppGraph
    val session = graph.sessionGraph
    val bundle = NSBundle.mainBundle
    bundle.bundleIdentifier?.let { bundleId ->
        val defaults = NSUserDefaults.standardUserDefaults
        adoptSettingsPaneLanguage(
            defaults,
            bundleId,
            deviceAppleLanguages(defaults),
            bundle.localizations,
            session.settings,
        )
    }
    graph.widgetSnapshots.start()
    val speciesIdentifier = ApiSpeciesIdentifier(session.api)
    val plantDiagnoser = ApiPlantDiagnoser(session.api)
    return ComposeUIViewController {
        val launchPlantId = IosLaunchLinks.pendingPlantId
        App(
            session.manager,
            graph.connectivity,
            graph.plantGate,
            session.settings,
            graph.push,
            launchPlantId = launchPlantId,
            onLaunchPlantIdConsumed = { IosLaunchLinks.consume(launchPlantId) },
            killSwitch = graph.killSwitch,
            apiClient = session.client,
            speciesIdentifier = speciesIdentifier,
            plantDiagnoser = plantDiagnoser,
        )
    }.also { IosViewControllerHolder.root = it }
}
