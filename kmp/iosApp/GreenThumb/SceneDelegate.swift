import UIKit
import Shared

/// Hosts the shared Compose UI. Declared in Info.plist `UIApplicationSceneManifest`.
final class SceneDelegate: UIResponder, UIWindowSceneDelegate {
    var window: UIWindow?

    func scene(
        _ scene: UIScene,
        willConnectTo session: UISceneSession,
        options connectionOptions: UIScene.ConnectionOptions
    ) {
        guard let windowScene = scene as? UIWindowScene else { return }
        let window = UIWindow(windowScene: windowScene)
        IosWindowStyle.shared.applySaved(window: window)
        window.rootViewController = MainViewControllerKt.MainViewController()
        window.makeKeyAndVisible()
        self.window = window
        // Cold start from a link or a notification tap. The notification center may also deliver the
        // same tap to NotificationDelegate; IosLaunchLinks skips that copy.
        openUrls(connectionOptions.urlContexts)
        if let response = connectionOptions.notificationResponse {
            NotificationDelegate.open(response, coldStart: true)
        }
    }

    func sceneWillResignActive(_ scene: UIScene) {
        IosLaunchLinks.shared.appLeftForeground()
    }

    func scene(_ scene: UIScene, openURLContexts URLContexts: Set<UIOpenURLContext>) {
        openUrls(URLContexts)
    }

    private func openUrls(_ contexts: Set<UIOpenURLContext>) {
        for context in contexts {
            IosLaunchLinks.shared.handleUrl(url: context.url.absoluteString)
        }
    }
}
