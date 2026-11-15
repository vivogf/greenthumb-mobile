import SwiftUI

enum WidgetSize {
    case small
    case medium
}

/// Colours of the app theme (`lib/constants.ts` / Compose theme), light and dark by system appearance.
struct WidgetPalette {
    let background: Color
    let primary: Color
    let secondary: Color
    let accent: Color
    let overdue: Color

    static func of(_ scheme: ColorScheme) -> WidgetPalette {
        scheme == .dark
            ? WidgetPalette(
                background: Color(red: 0x15 / 255, green: 0x13 / 255, blue: 0x0E / 255),
                primary: Color(red: 0xF2 / 255, green: 0xF0 / 255, blue: 0xEA / 255),
                secondary: Color(red: 0xA8 / 255, green: 0xA4 / 255, blue: 0x99 / 255),
                accent: Color(red: 0x7B / 255, green: 0xC4 / 255, blue: 0x7F / 255),
                overdue: Color(red: 0xFF / 255, green: 0x8A / 255, blue: 0x80 / 255))
            : WidgetPalette(
                background: Color(red: 0xF6 / 255, green: 0xF8 / 255, blue: 0xF2 / 255),
                primary: Color(red: 0x1B / 255, green: 0x1C / 255, blue: 0x18 / 255),
                secondary: Color(red: 0x5F / 255, green: 0x63 / 255, blue: 0x5A / 255),
                accent: Color(red: 0x1A / 255, green: 0x5C / 255, blue: 0x2E / 255),
                overdue: Color(red: 0xC6 / 255, green: 0x28 / 255, blue: 0x28 / 255))
    }
}

/// The widget's background; WidgetKit draws it as the container background.
struct WidgetBackgroundView: View {
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        WidgetPalette.of(colorScheme).background
    }
}

/// Widget content without the container background, so render tests can draw it outside WidgetKit.
struct GreenThumbWidgetView: View {
    let content: WidgetContent
    let size: WidgetSize
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let palette = WidgetPalette.of(colorScheme)
        Group {
            switch content {
            case let .day(day, language):
                if day.state == .rows, !day.rows.isEmpty {
                    if size == .small {
                        SmallRowsView(day: day, palette: palette)
                    } else {
                        MediumRowsView(day: day, palette: palette)
                    }
                } else if day.state == .signedOut {
                    // The snapshot's day title is "Water today"; without an account that would read as a task.
                    MessageView(title: WidgetTexts.appName, message: day.message.isEmpty ? WidgetTexts.openApp(language) : day.message,
                                symbol: "person.crop.circle", palette: palette)
                } else {
                    MessageView(title: day.title, message: day.message.isEmpty ? WidgetTexts.openApp(language) : day.message,
                                symbol: "checkmark.circle.fill", palette: palette)
                }
            case let .openApp(language):
                MessageView(title: WidgetTexts.appName, message: WidgetTexts.openApp(language), symbol: "leaf.fill", palette: palette)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .foregroundColor(palette.primary)
    }
}

/// Title, the number of plants to water and the most urgent plant.
private struct SmallRowsView: View {
    let day: WidgetSnapshot.Day
    let palette: WidgetPalette

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(day.title)
                .font(.subheadline.weight(.semibold))
                .foregroundColor(palette.accent)
                .lineLimit(2)
            Text("\(day.dueCount)")
                .font(.system(size: 40, weight: .bold, design: .rounded))
                .lineLimit(1)
            Spacer(minLength: 0)
            if let first = day.rows.first {
                Text(first.name)
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
                Text(first.dueText)
                    .font(.caption)
                    .foregroundColor(first.overdue ? palette.overdue : palette.secondary)
                    .lineLimit(1)
            }
        }
    }
}

/// Up to 5 rows, one line each; a row opens its plant.
private struct MediumRowsView: View {
    let day: WidgetSnapshot.Day
    let palette: WidgetPalette

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(alignment: .firstTextBaseline) {
                Text(day.title)
                    .font(.subheadline.weight(.semibold))
                    .foregroundColor(palette.accent)
                    .lineLimit(1)
                Spacer(minLength: 8)
                Text(day.message)
                    .font(.caption)
                    .foregroundColor(palette.secondary)
                    .lineLimit(1)
            }
            ForEach(Array(day.rows.prefix(Self.maxRows).enumerated()), id: \.offset) { _, row in
                RowLink(row: row, palette: palette)
            }
            Spacer(minLength: 0)
        }
    }

    /// Kotlin `WIDGET_MAX_ROWS`; the snapshot never holds more, this only guards the layout.
    static let maxRows = 5
}

private struct RowLink: View {
    let row: WidgetSnapshot.Row
    let palette: WidgetPalette

    var body: some View {
        let line = HStack(spacing: 6) {
            Circle()
                .fill(row.overdue ? palette.overdue : palette.accent)
                .frame(width: 6, height: 6)
            Text(row.name)
                .lineLimit(1)
            Spacer(minLength: 8)
            Text(row.dueText)
                .foregroundColor(row.overdue ? palette.overdue : palette.secondary)
                .lineLimit(1)
                .layoutPriority(1)
        }
        .font(.footnote)
        if let url = WidgetLinks.plant(row.plantId) {
            Link(destination: url) { line }
        } else {
            line
        }
    }
}

private struct MessageView: View {
    let title: String
    let message: String
    let symbol: String
    let palette: WidgetPalette

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if !title.isEmpty {
                Text(title)
                    .font(.subheadline.weight(.semibold))
                    .foregroundColor(palette.accent)
                    .lineLimit(2)
            }
            Spacer(minLength: 0)
            Image(systemName: symbol)
                .font(.title2)
                .foregroundColor(palette.accent)
            Text(message)
                .font(.subheadline)
                .lineLimit(3)
        }
    }
}
