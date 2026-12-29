#if DEBUG && targetEnvironment(simulator)
import SwiftUI
import UIKit

/// 仅用于 XCUITest 的独立入口。使用空会话，不恢复钥匙串，不请求站点。
private final class EmptyEditorSession: SessionStoring {
    func read() -> Data? { nil }
    func save(_ data: Data) {}
    func delete() {}
}

struct EditorProbe: View {
    @State private var env = AppEnvironment(
        http: HTTPClient(baseURL: URL(string: "https://editor.invalid/api")!),
        storage: EmptyEditorSession()
    )
    @State private var wish = false
    @State private var book = false
    @State private var scheduleReceipt = "idle"
    @State private var reportDay = "2026-03-20"
    @State private var customizeTaps = 0
    private let testingTools = ProcessInfo.processInfo.arguments.contains("--tools-editor")
    private let testingSchedule = ProcessInfo.processInfo.arguments.contains("--schedule-editor")
    private let testingColor = ProcessInfo.processInfo.arguments.contains("--color-editor")

    var body: some View {
        GeometryReader { area in
            Group {
                if ProcessInfo.processInfo.arguments.contains("--health-dates") {
                    NavigationStack {
                        ScrollView {
                            LazyVStack {
                                HealthReportBar(day: reportDay, latest: "2026-03-20",
                                                onPick: { reportDay = $0 ?? "2026-03-20" },
                                                onCustomize: { customizeTaps += 1 })
                                Text("customize: \(customizeTaps)")
                                    .accessibilityIdentifier("health.customize.count")
                            }
                            .padding()
                        }
                        .background {
                            MobileRootSwipeView(isEnabled: true, activeRoot: "", tabOrder: [],
                                                tabBarVisible: false, onSwitch: { _ in }, onEdgeBack: {})
                        }
                    }
                } else if ProcessInfo.processInfo.arguments.contains("--choice-panels") {
                    ChoicePanelProbe()
                } else if ProcessInfo.processInfo.arguments.contains("--reminder-editor") {
                    ReminderEditorView(onSaved: {})
                } else if testingTools {
                    NavigationStack {
                        ToolsHomeView().ihomyRouteDestinations()
                    }
                } else if testingSchedule {
                    let json = #"{"kind":"TASK","id":73002,"title":"阅读","date":"2026-12-27","time":"19:00","repeat":"DAILY"}"#
                    if let task = try? JSONDecoder().decode(ScheduleItem.self, from: Data(json.utf8)) {
                        VStack(spacing: 16) {
                            ScheduleWideColumnsLayout(spacing: 16, leftRatio: 0.62) {
                                Color.clear.frame(height: 120)
                                ScheduleRowView(item: task, hint: "每天",
                                                onOpen: { scheduleReceipt = "open" },
                                                onEdit: { scheduleReceipt = "edit" },
                                                onDelete: { scheduleReceipt = "delete" },
                                                onToggle: { scheduleReceipt = "toggle" })
                                    .padding(16)
                            }
                            .frame(maxWidth: 728)
                            Text(scheduleReceipt)
                                .accessibilityIdentifier("schedule.probe." + scheduleReceipt)
                        }
                    }
                } else if testingColor {
                    NavigationStack { ColorToolView() }
                } else {
                    VStack(spacing: 28) {
                        Button("购物清单") { wish = true }
                            .accessibilityIdentifier("editor.open.wish")
                        Button("记一笔") { book = true }
                            .accessibilityIdentifier("editor.open.book")
                    }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .onAppear { env.layout.update(size: area.size, idiom: UIDevice.current.userInterfaceIdiom) }
            .sheet(isPresented: $wish) {
                WishEditorView(initialShopping: true, onSaved: {})
            }
            .sheet(isPresented: $book) {
                BookRecordEditorSheet(record: nil, accounts: [], onSaved: {})
            }
        }
        .environment(env)
        .preferredColorScheme(env.theme.preferredColorScheme)
    }
}

private struct ChoicePanelProbe: View {
    @State private var selected = "SELF_ONLY"
    @State private var detail = false
    @State private var filters: Set<String> = []

    var body: some View {
        VStack(spacing: 16) {
            IhomyChoiceField("分享策略", selection: $selected,
                             options: CircleCatalog.policies.map { ($0.code, $0.label) })
            Text(selected).accessibilityIdentifier("choice.selection")
            IhomyMultiChoice("筛选", selection: $filters, options: [("甲", "A"), ("乙", "B")]) {
                Text("选择筛选项")
            }
            Text(filters.sorted().joined()).accessibilityIdentifier("choice.filters")
            IhomyMenu("更多操作") {
                IhomyMenuButton("打开详情") { detail = true }
            }
        }
        .sheet(isPresented: $detail) {
            Button("关闭详情") { detail = false }
        }
    }
}
#endif
