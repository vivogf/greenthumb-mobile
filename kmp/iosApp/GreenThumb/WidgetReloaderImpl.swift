import Foundation
import Shared
import WidgetKit

/// Called by the Kotlin WidgetSnapshotWriter after it wrote a new widget-snapshot.json.
final class WidgetReloaderImpl: NSObject, IosWidgetReloader {
    func reload() {
        WidgetCenter.shared.reloadAllTimelines()
    }
}
