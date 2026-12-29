import SwiftUI
import WidgetKit

private struct GlanceEntry: TimelineEntry {
    let date: Date
    let summary: WristGlance?
}

private struct GlanceProvider: TimelineProvider {
    func placeholder(in context: Context) -> GlanceEntry { GlanceEntry(date: Date(), summary: nil) }

    func getSnapshot(in context: Context, completion: @escaping (GlanceEntry) -> Void) {
        let now = Date()
        completion(GlanceEntry(date: now, summary: WristGlanceStore.latest?.glance?.visible(at: now)))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<GlanceEntry>) -> Void) {
        let now = Date()
        let current = WristGlanceStore.latest?.glance?.visible(at: now)
        var entries = [GlanceEntry(date: now, summary: current)]
        if let current {
            let midnight = Calendar.current.dateInterval(of: .day, for: now)?.end ?? current.expiry
            let expiry = min(current.expiry, midnight)
            if let time = current.next, time < expiry {
                entries.append(GlanceEntry(date: time, summary: current.visible(at: time)))
            }
            entries.append(GlanceEntry(date: expiry, summary: nil))
        }
        completion(Timeline(entries: entries, policy: .never))
    }
}

private struct GlanceView: View {
    @Environment(\.widgetFamily) private var family
    let entry: GlanceEntry

    var body: some View {
        Group {
            if let data = entry.summary?.visible(at: max(entry.date, Date())) {
                switch family {
                case .accessoryCircular:
                    if let count = data.count {
                        VStack(spacing: 0) {
                            Image(systemName: "checklist")
                            Text("\(count)").monospacedDigit()
                        }.accessibilityLabel("待办 \(count) 项")
                    } else if let next = data.next { Text(next, style: .time).minimumScaleFactor(0.6) }
                case .accessoryInline:
                    if let count = data.count, let next = data.next {
                        Text("\(count) 项 · \(next, style: .time)")
                    } else if let count = data.count { Text("待办 \(count) 项") }
                    else if let next = data.next { Text(next, style: .time) }
                default:
                    VStack(alignment: .leading) {
                        if let count = data.count { Text("待办 \(count) 项").font(.headline) }
                        if let next = data.next { Text("下一项 \(next, style: .time)") }
                    }
                }
            } else if family == .accessoryCircular {
                Image(systemName: "house").accessibilityLabel("打开 ihomy")
            } else {
                Label("打开 ihomy", systemImage: "house")
            }
        }
        .privacySensitive()
        .widgetURL(URL(string: "ihomywatch://today"))
        .containerBackground(.clear, for: .widget)
    }
}

@main
struct IhomyWatchGlance: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: WristGlanceStore.kind, provider: GlanceProvider()) { entry in
            GlanceView(entry: entry)
        }
        .configurationDisplayName("ihomy 今天")
        .description("显示你在手机上选择的待办数量或下一项时间。")
        .supportedFamilies([.accessoryInline, .accessoryCircular, .accessoryRectangular])
    }
}
