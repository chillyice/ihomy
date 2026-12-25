import SwiftUI

struct AnniversaryListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var items: [AnniversaryItem] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var editing: AnniversaryItem?
    @State private var showCreate = false
    @State private var pendingDelete: AnniversaryItem?

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && items.isEmpty {
                    LoadingBlock()
                } else if items.isEmpty && errorText == nil {
                    EmptyStateView(icon: "gift", title: "暂无纪念日", message: "点右上角「+」记下重要的日子,支持公历与农历。")
                } else {
                    ForEach(items) { item in
                        card(item, palette: palette)
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("纪念日")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    showCreate = true
                } label: {
                    Image(systemName: "plus")
                }
                .accessibilityLabel("新建纪念日")
            }
        }
        .task { await load() }
        .refreshable { await load() }
        .sheet(isPresented: $showCreate) {
            AnniversaryEditorView { Task { await load() } }
        }
        .sheet(item: $editing) { item in
            AnniversaryEditorView(existing: item) { Task { await load() } }
        }
        .confirmationDialog("确认删除这个纪念日？", isPresented: Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } }), titleVisibility: .visible, presenting: pendingDelete) { item in
            Button("删除", role: .destructive) { Task { await delete(item) } }
            Button("取消", role: .cancel) {}
        }
    }

    private func card(_ item: AnniversaryItem, palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            HStack(spacing: 12) {
                ZStack {
                    Circle().fill(palette.brand.opacity(0.12))
                    Image(systemName: "gift.fill")
                        .font(.system(size: 16))
                        .foregroundStyle(palette.brand)
                }
                .frame(width: 40, height: 40)

                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Text(item.name)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(palette.text)
                        if item.readOnly == true {
                            TagChip(text: "只读")
                        }
                    }
                    Text(dateText(item))
                        .font(.caption)
                        .foregroundStyle(palette.textSecondary)
                    HStack(spacing: 6) {
                        if let days = daysUntil(item), item.recurring != "ONCE" {
                            Text(days == 0 ? "就是今天" : "还有 \(days) 天")
                                .font(.caption.weight(.medium))
                                .foregroundStyle(palette.brand)
                        }
                        TagChip(text: item.calendarLabel)
                        TagChip(text: item.recurringLabel)
                        if let remind = item.remindDaysBefore, remind > 0 {
                            TagChip(text: "提前 \(remind) 天")
                        }
                    }
                    if let names = item.memberNames, !names.isEmpty {
                        Text("关联成员:\(names.joined(separator: "、"))")
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                    }
                }
                Spacer(minLength: 4)
            }
        }
        .contentShape(Rectangle())
        .onTapGesture {
            if item.readOnly != true { editing = item }
        }
        .contextMenu {
            if item.readOnly != true {
                Button {
                    editing = item
                } label: {
                    Label("编辑", systemImage: "pencil")
                }
                Button(role: .destructive) {
                    pendingDelete = item
                } label: {
                    Label("删除", systemImage: "trash")
                }
            }
        }
    }

    private func dateText(_ item: AnniversaryItem) -> String {
        if item.calendar == "lunar" {
            let leap = item.isLeap == 1 ? "闰" : ""
            return "农历 \(leap)\(item.month)月\(item.day)日"
        }
        return "公历 \(item.month)月\(item.day)日"
    }

    private func daysUntil(_ item: AnniversaryItem) -> Int? {
        guard item.calendar != "lunar" else { return nil }
        let calendar = Calendar.current
        let now = Date()
        let year = calendar.component(.year, from: now)
        var components = DateComponents(year: year, month: item.month, day: item.day)
        guard var target = calendar.date(from: components) else { return nil }
        let today = calendar.startOfDay(for: now)
        if target < today {
            components.year = year + 1
            guard let next = calendar.date(from: components) else { return nil }
            target = next
        }
        return IhomyDate.daysBetween(from: now, to: target)
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            items = try await env.api.get("/anniversary/list")
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func delete(_ item: AnniversaryItem) async {
        do {
            try await env.api.deleteVoid("/anniversary/\(item.id)")
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
