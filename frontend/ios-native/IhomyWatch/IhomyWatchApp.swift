import SwiftUI

@main @MainActor
struct IhomyWatchApp: App {
    @StateObject private var client = WristClient()
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            WristHome(client: client)
                .onChange(of: phase, initial: true) { _, state in
                    if state != .inactive { client.activate(state == .active) }
                }
                .onOpenURL { url in
                    if url.absoluteString == "ihomywatch://today" { client.select(.today) }
                }
        }
        .backgroundTask(.watchConnectivity) {
            await client.acceptPendingUpdates()
        }
    }
}

private struct WristConfirmation: Identifiable {
    let id = UUID()
    let ticket: UUID
    let question: String
    let detail: String
    let action: WristAction
    var row: UUID?
    var text: String?
}

private struct WristHome: View {
    @ObservedObject var client: WristClient
    @Environment(\.scenePhase) private var phase
    @Environment(\.isLuminanceReduced) private var dimmed
    @State private var draft = ""
    @State private var pending: WristConfirmation?

    private var visible: Bool { phase == .active && !dimmed }

    var body: some View {
        NavigationStack {
            List {
                HStack(spacing: 4) {
                    tab(.today, "今天", "calendar")
                    tab(.shopping, "采购", "cart")
                    tab(.kitchen, "厨房", "frying.pan")
                }
                .disabled(client.loading)
                .listRowBackground(Color.clear)
                if !client.notice.isEmpty {
                    Text(client.notice).font(.footnote).foregroundStyle(.secondary)
                }
                if client.loading {
                    ProgressView("正在同步")
                } else {
                    if let data = client.snapshot, data.current(at: Date()) {
                        Section {
                            switch data.page {
                            case .today: agenda(data)
                            case .shopping: shopping(data)
                            case .kitchen: kitchen(data)
                            }
                            if data.more { Text("更多内容请在手机查看").font(.footnote) }
                        } header: {
                            Text(data.family)
                        }
                    }
                    Button { client.refresh() } label: { Label("刷新", systemImage: "arrow.clockwise") }
                }
            }
            .navigationTitle(client.page == .today ? "今天" : client.page == .shopping ? "家庭采购" : "厨房")
        }
        .privacySensitive()
        .opacity(visible ? 1 : 0)
        .allowsHitTesting(visible)
        .overlay {
            if !visible { Label("ihomy", systemImage: "house").foregroundStyle(.secondary) }
        }
        .onChange(of: client.snapshot?.ticket) { _, _ in
            pending = nil
            draft = ""
        }
        .onChange(of: visible) { _, isVisible in
            if !isVisible { pending = nil }
        }
        .alert(item: $pending) { task in
            Alert(title: Text(task.question), message: Text(task.detail),
                  primaryButton: .default(Text("确认")) {
                      guard visible else { return }
                      client.perform(task.action, ticket: task.ticket, row: task.row, text: task.text)
                  }, secondaryButton: .cancel(Text("取消")))
        }
    }

    private func tab(_ page: WristPage, _ title: String, _ symbol: String) -> some View {
        Button { client.select(page) } label: {
            Image(systemName: symbol)
                .frame(maxWidth: .infinity, minHeight: 40)
                .background(client.page == page ? Color.accentColor : Color.secondary.opacity(0.16), in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(title)
        .accessibilityAddTraits(client.page == page ? .isSelected : [])
    }

    @ViewBuilder private func agenda(_ data: WristSnapshot) -> some View {
        if data.rows.isEmpty { Text("今天的安排已清空") }
        ForEach(data.rows) { item in
            Button {
                pending = WristConfirmation(ticket: data.ticket, question: "完成这项安排？",
                                            detail: item.title, action: .complete, row: item.id)
            } label: {
                VStack(alignment: .leading) {
                    HStack {
                        if let time = item.time { Text(time, style: .time) } else { Text("全天") }
                        Spacer()
                        if item.actionable { Image(systemName: "checkmark.circle") }
                    }
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    Text(item.title)
                }
            }
            .disabled(!item.actionable)
            .accessibilityHint(item.actionable ? "点按确认完成" : "请在手机查看")
        }
    }

    @ViewBuilder private func shopping(_ data: WristSnapshot) -> some View {
        TextField("输入或听写采购项", text: $draft)
        if let text = FamilyActionInput.label(draft) {
            Button {
                pending = WristConfirmation(ticket: data.ticket, question: "加入\(data.family)的购物清单？",
                                            detail: text, action: .add, text: text)
            } label: { Label("添加", systemImage: "plus") }
        } else if !draft.isEmpty {
            Text("请输入 1 至 100 字").font(.footnote)
        }
        if data.rows.isEmpty { Text("暂无待购项") }
        ForEach(data.rows) { item in
            Button {
                pending = WristConfirmation(ticket: data.ticket, question: "标为已买？",
                                            detail: item.title, action: .purchase, row: item.id)
            } label: { Label(item.title, systemImage: "circle") }
            .accessibilityHint("点按确认已买")
        }
    }

    @ViewBuilder private func kitchen(_ data: WristSnapshot) -> some View {
        if let dish = data.kitchen {
            Text(dish.name).font(.headline)
            if let step = dish.step, let total = dish.total {
                Text("第 \(step) 步 / 共 \(total) 步").font(.footnote)
                Text(dish.instruction ?? "")
                HStack {
                    Button("上一步") { client.perform(.previous, ticket: data.ticket) }
                        .disabled(step <= 1)
                    Button("下一步") { client.perform(.next, ticket: data.ticket) }
                        .disabled(step >= total)
                }
            }
            if dish.end != nil || dish.paused != nil {
                if let index = dish.timerStep { Text("第 \(index) 步计时").font(.footnote) }
                if let end = dish.end {
                    Text(timerInterval: min(Date(), end)...end, countsDown: true).monospacedDigit()
                } else if let seconds = dish.paused {
                    Text("暂停中 · 剩 \(seconds) 秒")
                }
                Button("加 1 分钟") { client.perform(.extend, ticket: data.ticket) }
                Button("结束计时", role: .destructive) {
                    pending = WristConfirmation(ticket: data.ticket, question: "结束计时？",
                                                detail: dish.name, action: .cancel)
                }
            }
        } else {
            Text("请在手机打开菜谱跟做，或开始厨房计时。")
        }
    }
}
