import SwiftUI
import WidgetKit

struct GreenThumbEntry: TimelineEntry {
    let date: Date
    let content: WidgetContent
}

/// Reads widget-snapshot.json from the App Group of this configuration (Info.plist `GTAppGroup`).
struct GreenThumbProvider: TimelineProvider {
    func placeholder(in context: Context) -> GreenThumbEntry {
        GreenThumbEntry(date: Date(), content: .openApp(language: Self.deviceLanguage))
    }

    func getSnapshot(in context: Context, completion: @escaping (GreenThumbEntry) -> Void) {
        let now = Date()
        let content = WidgetSchedule.content(snapshot: Self.loadSnapshot(), at: now, calendar: .current,
                                             deviceLanguage: Self.deviceLanguage)
        completion(GreenThumbEntry(date: now, content: content))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<GreenThumbEntry>) -> Void) {
        let plan = WidgetSchedule.plan(snapshot: Self.loadSnapshot(), now: Date(), calendar: .current,
                                       deviceLanguage: Self.deviceLanguage)
        let entries = plan.entries.map { GreenThumbEntry(date: $0.date, content: $0.content) }
        completion(Timeline(entries: entries, policy: plan.reloadAfter.map { .after($0) } ?? .never))
    }

    private static var deviceLanguage: String {
        Locale.preferredLanguages.first ?? "en"
    }

    private static func loadSnapshot() -> WidgetSnapshot? {
        guard let group = Bundle.main.object(forInfoDictionaryKey: "GTAppGroup") as? String, !group.isEmpty else { return nil }
        return WidgetSnapshot.load(fromDirectory: FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group))
    }
}

struct GreenThumbEntryView: View {
    let entry: GreenThumbEntry
    @Environment(\.widgetFamily) private var family

    var body: some View {
        // Small: the whole widget opens the app. Medium: rows carry their own plant links, the rest opens the app.
        GreenThumbWidgetView(content: entry.content, size: family == .systemMedium ? .medium : .small)
            .widgetURL(WidgetLinks.app)
            .widgetContainerBackground()
    }
}

private extension View {
    /// iOS 17+ shows a placeholder instead of a widget without a container background.
    @ViewBuilder
    func widgetContainerBackground() -> some View {
        if #available(iOSApplicationExtension 17.0, *) {
            containerBackground(for: .widget) { WidgetBackgroundView() }
        } else {
            padding().background(WidgetBackgroundView())
        }
    }
}

@main
struct GreenThumbWidget: Widget {
    var body: some WidgetConfiguration {
        let language = WidgetTexts.language(Locale.preferredLanguages.first ?? "en")
        return StaticConfiguration(kind: "GreenThumbWidget", provider: GreenThumbProvider()) { entry in
            GreenThumbEntryView(entry: entry)
        }
        .configurationDisplayName(WidgetTexts.galleryName(language))
        .description(WidgetTexts.galleryDescription(language))
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}
