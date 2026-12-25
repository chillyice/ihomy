import SwiftUI

/// 日程「记一笔」面板,对应 Web `QuickRecordDialog.vue`。
/// 顶部两个页签:记一笔(预设 chip 点击即记录,600ms 按钮锁 + 可撤回提示 + 今日记录 + 预设管理)
/// 与报表(近 7 天 / 近 30 天 / 本月,事件筛选、KPI、每日趋势、按日分组明细、改时间与删除)。
struct QuickRecordView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let model: ScheduleHubModel
    let target: ScheduleQuickTarget

    @State private var tab: String
    @State private var selectedItemKey: String
    @State private var range = "7"

    @State private var items: [ScheduleQuickPreset] = []
    @State private var prefSync: WarmPrefSync?
    @State private var managing = false
    @State private var newName = ""
    @State private var editingKey = ""
    @State private var editingName = ""
    @State private var removePresetTarget: ScheduleQuickPreset?

    @State private var today: String = ScheduleLogic.todayString()
    @State private var todayRecords: [ScheduleRecordItem] = []
    @State private var todayLoading = false
    @State private var todayError: String?
    @State private var pendingKeys: Set<String> = []

    @State private var undoRecord: ScheduleRecordItem?
    @State private var undoTask: Task<Void, Never>?

    @State private var report: RecordReport?
    @State private var reportLoading = false
    @State private var reportError: String?
    @State private var filterItems: [RecordItemStat] = []
    @State private var hoverIndex: Int?
    @State private var reportSeq = 0
    @State private var todaySeq = 0

    @State private var editingId: Int64?
    @State private var editingTime = Date()
    @State private var savingTime = false
    @State private var deleteTarget: ScheduleRecordItem?

    private static let localKey = "ihomy:schedule:quick-items:v1"
    private static let serverKey = "schedule.quick.items.v1"
    private static let maxItems = 20
    private static let maxNameLength = 20
    private static let minLockSeconds: TimeInterval = 0.6

    init(model: ScheduleHubModel, target: ScheduleQuickTarget) {
        self.model = model
        self.target = target
        _tab = State(initialValue: target.initialTab == "report" ? "report" : "record")
        _selectedItemKey = State(initialValue: target.itemKey ?? "")
    }

    // MARK: - 派生数据

    private var todayCounts: [String: Int] {
        var counts: [String: Int] = [:]
        for record in todayRecords where !record.itemKey.isEmpty {
            counts[record.itemKey, default: 0] += 1
        }
        return counts
    }

    private var filterChips: [ScheduleQuickPreset] {
        var list = filterItems.map { ScheduleQuickPreset(key: $0.itemKey, name: $0.itemName) }
        if !selectedItemKey.isEmpty, !list.contains(where: { $0.key == selectedItemKey }) {
            let name = report?.items?.first(where: { $0.itemKey == selectedItemKey })?.itemName
                ?? (target.itemName?.isEmpty == false ? target.itemName! : selectedItemKey)
            list.append(ScheduleQuickPreset(key: selectedItemKey, name: name))
        }
        return list
    }

    private var bars: [ScheduleQuickBar] {
        let days = report?.days ?? []
        let peak = days.map { $0.count }.max() ?? 0
        return days.map { day in
            let parts = day.date.split(separator: "-")
            let label: String
            if parts.count == 3 {
                label = "\(Int(parts[1]) ?? 0)/\(Int(parts[2]) ?? 0)"
            } else {
                label = day.date
            }
            let height: CGFloat
            if peak <= 0 || day.count <= 0 {
                height = 0
            } else {
                height = max(2, CGFloat(day.count) / CGFloat(peak) * 100)
            }
            return ScheduleQuickBar(key: day.date, date: day.date, label: label, count: day.count, height: height)
        }
    }

    private var groups: [ScheduleQuickGroup] {
        var map: [String: [ScheduleRecordItem]] = [:]
        for record in report?.records ?? [] {
            let date = Self.dateOf(record.recordedAt)
            if !date.isEmpty { map[date, default: []].append(record) }
        }
        return map.keys.sorted(by: >).map { date in
            let sorted = (map[date] ?? []).sorted { a, b in
                if a.recordedAt != b.recordedAt { return a.recordedAt > b.recordedAt }
                return a.id > b.id
            }
            return ScheduleQuickGroup(date: date, items: sorted)
        }
    }

    private var lastTimeText: String {
        guard let raw = report?.lastRecordedAt, !raw.isEmpty else { return "" }
        let split = Self.splitRecordedAt(raw)
        let datePart = split.date.count >= 10 ? String(split.date.dropFirst(5)) : split.date
        return "\(datePart) \(split.time)"
    }

    private var deleteDialogBinding: Binding<Bool> {
        Binding(
            get: { deleteTarget != nil },
            set: { if !$0 { deleteTarget = nil } }
        )
    }

    private var removePresetDialogBinding: Binding<Bool> {
        Binding(
            get: { removePresetTarget != nil },
            set: { if !$0 { removePresetTarget = nil } }
        )
    }

    // MARK: - 视图

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ZStack(alignment: .bottom) {
                ScrollView {
                    VStack(alignment: .leading, spacing: 0) {
                        tabBar
                        if tab == "record" {
                            recordTab
                        } else {
                            reportTab
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 6)
                    .padding(.bottom, undoRecord != nil ? 92 : 22)
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .background(palette.background.ignoresSafeArea())

                if let undoRecord {
                    undoBar(undoRecord)
                        .padding(.horizontal, 16)
                        .padding(.bottom, 12)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
            .navigationTitle("记一笔")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                        .foregroundStyle(palette.brand)
                }
            }
        }
        .confirmationDialog("删除确认", isPresented: deleteDialogBinding, presenting: deleteTarget) { record in
            Button("删除", role: .destructive) {
                Task { await deleteRecord(record) }
            }
            Button("取消", role: .cancel) {}
        } message: { record in
            Text("确定删除「\(record.itemName)」这条记录吗？")
        }
        .task {
            await initialLoad()
        }
        .onDisappear {
            undoTask?.cancel()
            prefSync?.flushPref()
        }
    }

    private var tabBar: some View {
        let palette = env.theme.palette
        return HStack(spacing: 6) {
            tabButton("记一笔", value: "record", selected: tab == "record")
            tabButton("报表", value: "report", selected: tab == "report")
            Spacer(minLength: 0)
        }
        .padding(.bottom, 8)
        .overlay(alignment: .bottom) {
            Rectangle().fill(palette.border).frame(height: 1)
        }
        .padding(.bottom, 12)
    }

    private func tabButton(_ title: String, value: String, selected: Bool) -> some View {
        let palette = env.theme.palette
        return Button {
            switchTab(value)
        } label: {
            Text(title)
                .font(.system(size: 13, weight: selected ? .semibold : .regular))
                .foregroundStyle(selected ? palette.brand : palette.textSecondary)
                .padding(.horizontal, 14)
                .padding(.vertical, 4)
                .background(selected ? palette.brand.opacity(0.16) : Color.clear, in: Capsule())
        }
        .buttonStyle(.plain)
    }

    // MARK: - 记一笔页

    @ViewBuilder
    private var recordTab: some View {
        if managing {
            manageContent
        } else {
            recordContent
        }
    }

    private var recordContent: some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 0) {
            if todayError != nil {
                ErrorBanner(message: todayError ?? "", retry: { Task { await loadToday() } })
                    .padding(.bottom, 8)
            }
            AlbumFlowLayout(spacing: 8) {
                ForEach(items) { item in
                    chipButton(item)
                }
            }
            if items.isEmpty {
                emptyHint("还没有预设事件，点「管理事件」添加")
            }

            HStack(alignment: .center) {
                Text("今日记录")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer()
                Button("管理事件") {
                    startManage()
                }
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(palette.brand)
                .buttonStyle(.plain)
            }
            .padding(.top, 14)
            .padding(.bottom, 6)

            if todayLoading && todayRecords.isEmpty {
                HStack(spacing: 8) {
                    ProgressView().controlSize(.small)
                    Text("加载中…")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                }
                .padding(.vertical, 12)
            } else if todayRecords.isEmpty {
                emptyHint("今天还没有记录")
            } else {
                ScrollView {
                    VStack(spacing: 0) {
                        ForEach(todayRecords) { record in
                            todayRow(record)
                        }
                    }
                }
                .frame(maxHeight: 190)
            }
        }
    }

    private func chipButton(_ item: ScheduleQuickPreset) -> some View {
        let palette = env.theme.palette
        let pending = pendingKeys.contains(item.key)
        let count = todayCounts[item.key] ?? 0
        return Button {
            Task { await onTap(item) }
        } label: {
            HStack(spacing: 6) {
                Text(item.name)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                if count > 0 {
                    Text("\(count)")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.brand)
                        .frame(minWidth: 18, minHeight: 18)
                        .background(palette.brand.opacity(0.18), in: Capsule())
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 7)
            .background(palette.card, in: Capsule())
            .overlay(Capsule().strokeBorder(palette.border, lineWidth: 1))
            .opacity(pending ? 0.55 : 1)
        }
        .buttonStyle(.plain)
        .disabled(pending)
    }

    private func todayRow(_ record: ScheduleRecordItem) -> some View {
        let palette = env.theme.palette
        return HStack(spacing: 10) {
            Text(Self.timeOf(record.recordedAt))
                .font(.system(size: 12).monospacedDigit())
                .foregroundStyle(palette.textSecondary)
                .frame(width: 44, alignment: .leading)
            Text(record.itemName)
                .font(.system(size: 13))
                .foregroundStyle(palette.text)
                .frame(maxWidth: .infinity, alignment: .leading)
            Button {
                Task { await deleteToday(record) }
            } label: {
                Image(systemName: "trash")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.danger)
                    .padding(5)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("撤回")
        }
        .padding(.horizontal, 2)
        .padding(.vertical, 6)
        .frame(minHeight: 32)
        .overlay(alignment: .bottom) {
            Rectangle().fill(palette.border).frame(height: 1).opacity(0.7)
        }
    }

    // MARK: - 预设管理

    private var manageContent: some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 8) {
                TextField("输入事件名称，如：喝水", text: $newName)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 7)
                    .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                    .onSubmit { onAdd() }
                    .onChange(of: newName) { _, value in
                        if value.count > Self.maxNameLength { newName = String(value.prefix(Self.maxNameLength)) }
                    }
                Button {
                    onAdd()
                } label: {
                    Text("添加")
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(palette.brandText)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 7)
                        .background(palette.brand, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                }
                .buttonStyle(.plain)
                .disabled(items.count >= Self.maxItems)
                .opacity(items.count >= Self.maxItems ? 0.5 : 1)
            }
            .padding(.bottom, 10)

            ScrollView {
                VStack(spacing: 0) {
                    ForEach(items) { item in
                        manageRow(item)
                    }
                    if items.isEmpty {
                        emptyHint("还没有预设事件，点「管理事件」添加")
                    }
                }
            }
            .frame(maxHeight: 250)

            HStack(spacing: 10) {
                Text("最多 \(Self.maxItems) 个事件；改名或删除只影响以后，不改已有记录")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
                Button {
                    managing = false
                    cancelRename()
                } label: {
                    Text("完成")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.brandText)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 7)
                        .background(palette.brand, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                }
                .buttonStyle(.plain)
            }
            .padding(.top, 12)
        }
        .confirmationDialog("删除确认", isPresented: removePresetDialogBinding, presenting: removePresetTarget) { item in
            Button("删除", role: .destructive) {
                removePreset(item)
            }
            Button("取消", role: .cancel) {}
        } message: { item in
            Text("删除预设「\(item.name)」？已有记录不受影响")
        }
    }

    private func manageRow(_ item: ScheduleQuickPreset) -> some View {
        let palette = env.theme.palette
        let editing = editingKey == item.key
        return HStack(spacing: 8) {
            if editing {
                TextField("", text: $editingName)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 5)
                    .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.brand.opacity(0.5), lineWidth: 1))
                    .onSubmit { confirmRename(item) }
                    .onChange(of: editingName) { _, value in
                        if value.count > Self.maxNameLength { editingName = String(value.prefix(Self.maxNameLength)) }
                    }
                Button {
                    confirmRename(item)
                } label: {
                    Image(systemName: "checkmark")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.brand)
                        .padding(5)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("保存")
                Button {
                    cancelRename()
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .padding(5)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("取消")
            } else {
                Text(item.name)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Button {
                    startRename(item)
                } label: {
                    Image(systemName: "pencil")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .padding(5)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("编辑")
                Button {
                    removePresetTarget = item
                } label: {
                    Image(systemName: "trash")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.danger)
                        .padding(5)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("删除")
            }
        }
        .padding(.vertical, 2)
        .frame(minHeight: 34)
        .overlay(alignment: .bottom) {
            Rectangle().fill(palette.border).frame(height: 1).opacity(0.7)
        }
    }

    // MARK: - 报表页

    private var reportTab: some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 0) {
                rangeButton("近 7 天", value: "7")
                rangeButton("近 30 天", value: "30")
                rangeButton("本月", value: "month")
                Spacer(minLength: 0)
            }
            .padding(.bottom, 8)

            AlbumFlowLayout(spacing: 8) {
                filterChip("全部", key: "", selected: selectedItemKey.isEmpty)
                ForEach(filterChips) { chip in
                    filterChip(chip.name, key: chip.key, selected: selectedItemKey == chip.key)
                }
            }
            .padding(.bottom, 4)

            if let reportError {
                ErrorBanner(message: reportError, retry: { Task { await loadReport() } })
                    .padding(.top, 8)
            }

            if report == nil && reportLoading {
                LoadingBlock()
            } else {
                kpiRow
                chartBlock
                detailsBlock
            }
        }
    }

    private func rangeButton(_ title: String, value: String) -> some View {
        let palette = env.theme.palette
        let selected = range == value
        return Button {
            guard range != value else { return }
            range = value
            Task { await loadReport() }
        } label: {
            Text(title)
                .font(.system(size: 12, weight: selected ? .semibold : .regular))
                .foregroundStyle(selected ? palette.brand : palette.textSecondary)
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(selected ? palette.brand.opacity(0.14) : Color.clear, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(selected ? palette.brand.opacity(0.4) : palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    private func filterChip(_ title: String, key: String, selected: Bool) -> some View {
        let palette = env.theme.palette
        return Button {
            pickItem(key)
        } label: {
            Text(title)
                .font(.system(size: 13, weight: selected ? .semibold : .regular))
                .foregroundStyle(selected ? palette.brand : palette.text)
                .padding(.horizontal, 14)
                .padding(.vertical, 7)
                .background(selected ? palette.brand.opacity(0.16) : palette.card, in: Capsule())
                .overlay(Capsule().strokeBorder(selected ? palette.brand : palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    private var kpiRow: some View {
        let palette = env.theme.palette
        return HStack(spacing: 8) {
            kpiCell(value: "\(report?.total ?? 0)", label: "总次数", isTime: false)
            kpiCell(value: "\(report?.activeDays ?? 0)", label: "活跃天数", isTime: false)
            kpiCell(value: lastTimeText.isEmpty ? "—" : lastTimeText, label: "最近一次", isTime: true)
        }
        .padding(.top, 12)
        .padding(.bottom, 12)
    }

    private func kpiCell(value: String, label: String, isTime: Bool) -> some View {
        let palette = env.theme.palette
        return VStack(spacing: 2) {
            Text(value)
                .font(.system(size: isTime ? 13 : 18, weight: .semibold).monospacedDigit())
                .foregroundStyle(palette.text)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
                .frame(height: 22)
            Text(label)
                .font(.system(size: 11))
                .foregroundStyle(palette.textSecondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 6)
        .padding(.vertical, 8)
        .background(palette.brand.opacity(0.05), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    private var chartBlock: some View {
        let palette = env.theme.palette
        let barsValue = bars
        let hoverBar: ScheduleQuickBar? = {
            guard let hoverIndex, barsValue.indices.contains(hoverIndex) else { return nil }
            return barsValue[hoverIndex]
        }()
        return VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .center, spacing: 10) {
                Text("每日次数")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer(minLength: 0)
                if reportLoading {
                    ProgressView().controlSize(.small)
                }
                if let hoverBar {
                    Text("\(hoverBar.date) · \(hoverBar.count) 次")
                        .font(.system(size: 12).monospacedDigit())
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                }
            }
            .frame(minHeight: 22)

            GeometryReader { geo in
                let spacing: CGFloat = 6
                let totalSpacing = CGFloat(max(barsValue.count - 1, 0)) * spacing
                let available = max(geo.size.width, CGFloat(barsValue.count) * 24 + totalSpacing)
                let colWidth = barsValue.isEmpty ? 24 : max(24, (available - totalSpacing) / CGFloat(barsValue.count))
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(alignment: .bottom, spacing: spacing) {
                        ForEach(barsValue.indices, id: \.self) { index in
                            let bar = barsValue[index]
                            Button {
                                hoverIndex = hoverIndex == index ? nil : index
                            } label: {
                                VStack(spacing: 4) {
                                    ZStack(alignment: .bottom) {
                                        Color.clear.frame(height: 100)
                                        UnevenRoundedRectangle(topLeadingRadius: 3, bottomLeadingRadius: 0, bottomTrailingRadius: 0, topTrailingRadius: 3)
                                            .fill(palette.brand)
                                            .frame(width: min(14, max(colWidth - 4, 4)), height: bar.height)
                                    }
                                    .frame(maxWidth: .infinity)
                                    Text(bar.label)
                                        .font(.system(size: 10.5).monospacedDigit())
                                        .foregroundStyle(palette.textSecondary)
                                        .lineLimit(1)
                                        .fixedSize()
                                }
                                .frame(width: colWidth)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .frame(width: available, alignment: .leading)
                    .frame(minWidth: geo.size.width, alignment: .leading)
                    .overlay(alignment: .bottom) {
                        Rectangle().fill(palette.border).frame(height: 1)
                            .padding(.bottom, 17)
                    }
                }
                .frame(width: geo.size.width, alignment: .leading)
            }
            .frame(height: 122)

            if (report?.total ?? 0) == 0 {
                emptyHint("这段时间还没有记录")
            }
        }
    }

    private var detailsBlock: some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 0) {
            Text("记录明细")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(palette.text)
                .padding(.top, 12)
                .padding(.bottom, 6)

            if groups.isEmpty {
                emptyHint("还没有明细")
            } else {
                ForEach(groups) { group in
                    VStack(alignment: .leading, spacing: 0) {
                        Text(group.date)
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(palette.textSecondary)
                            .padding(.top, 8)
                            .padding(.bottom, 3)
                        ForEach(group.items) { record in
                            if editingId == record.id {
                                editTimeRow(record)
                            } else {
                                detailRow(record)
                            }
                        }
                    }
                }
            }
        }
    }

    private func detailRow(_ record: ScheduleRecordItem) -> some View {
        let palette = env.theme.palette
        return HStack(spacing: 10) {
            Text(Self.timeOf(record.recordedAt))
                .font(.system(size: 12).monospacedDigit())
                .foregroundStyle(palette.textSecondary)
                .frame(width: 44, alignment: .leading)
            Text(record.itemName)
                .font(.system(size: 13))
                .foregroundStyle(palette.text)
                .frame(maxWidth: .infinity, alignment: .leading)
            Button {
                startEditTime(record)
            } label: {
                Image(systemName: "pencil")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .padding(5)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("修改时间")
            Button {
                deleteTarget = record
            } label: {
                Image(systemName: "trash")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.danger)
                    .padding(5)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("删除")
        }
        .padding(.horizontal, 2)
        .padding(.vertical, 6)
        .frame(minHeight: 32)
        .overlay(alignment: .bottom) {
            Rectangle().fill(palette.border).frame(height: 1).opacity(0.7)
        }
    }

    private func editTimeRow(_ record: ScheduleRecordItem) -> some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 8) {
            DatePicker("", selection: $editingTime, in: ...Date(), displayedComponents: [.date, .hourAndMinute])
                .labelsHidden()
                .datePickerStyle(.compact)
                .environment(\.locale, Locale(identifier: "zh_CN"))
            HStack(spacing: 8) {
                Text(record.itemName)
                    .font(.system(size: 13))
                    .foregroundStyle(palette.text)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Button {
                    Task { await saveTime(record) }
                } label: {
                    HStack(spacing: 4) {
                        if savingTime { ProgressView().controlSize(.small) }
                        Text("保存")
                            .font(.system(size: 12, weight: .semibold))
                    }
                    .foregroundStyle(palette.brandText)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 5)
                    .background(palette.brand, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                }
                .buttonStyle(.plain)
                .disabled(savingTime)
                Button {
                    cancelEditTime()
                } label: {
                    Text("取消")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 5)
                        .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                }
                .buttonStyle(.plain)
                .disabled(savingTime)
            }
        }
        .padding(.horizontal, 2)
        .padding(.vertical, 8)
        .overlay(alignment: .bottom) {
            Rectangle().fill(palette.border).frame(height: 1).opacity(0.7)
        }
    }

    // MARK: - 撤回条

    private func undoBar(_ record: ScheduleRecordItem) -> some View {
        let palette = env.theme.palette
        return HStack(spacing: 8) {
            Image(systemName: "checkmark.circle.fill")
                .foregroundStyle(palette.green)
            Text("已记录「\(record.itemName)」\(Self.timeOf(record.recordedAt))")
                .font(.system(size: 13))
                .foregroundStyle(palette.text)
                .lineLimit(2)
            Spacer(minLength: 0)
            Button {
                Task { await undoRecordNow(record) }
            } label: {
                Text("撤回")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.brand)
                    .underline()
            }
            .buttonStyle(.plain)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
        .shadow(color: Color.black.opacity(0.12), radius: 12, x: 0, y: 4)
    }

    private func emptyHint(_ text: String) -> some View {
        Text(text)
            .font(.system(size: 12))
            .foregroundStyle(env.theme.palette.textSecondary)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 12)
    }

    // MARK: - 初始加载

    private func initialLoad() async {
        today = ScheduleLogic.todayString()
        await loadPresets()
        async let todayTask: Void = loadToday()
        if tab == "report" {
            async let reportTask: Void = loadReport()
            _ = await (todayTask, reportTask)
        } else {
            await todayTask
        }
    }

    private func loadPresets() async {
        let sync = prefSync ?? WarmPrefSync()
        prefSync = sync
        sync.environment = env
        if let raw = UserDefaults.standard.string(forKey: Self.localKey) {
            items = Self.parseItems(raw)
        } else {
            items = Self.defaultItems
        }
        if env.session.isLoggedIn {
            if let remote = await sync.syncPref(localKey: Self.localKey, serverKey: Self.serverKey, env: env) {
                items = Self.parseItems(remote)
            }
        }
    }

    private func loadToday() async {
        todaySeq += 1
        let seq = todaySeq
        todayLoading = true
        todayError = nil
        do {
            let list: [ScheduleRecordItem] = try await env.api.get(
                "/schedule/record/list",
                query: [
                    URLQueryItem(name: "from", value: today),
                    URLQueryItem(name: "to", value: today)
                ]
            )
            guard seq == todaySeq else { return }
            todayRecords = list
        } catch {
            guard seq == todaySeq else { return }
            todayError = apiMessage(error)
        }
        if seq == todaySeq { todayLoading = false }
    }

    private func loadReport() async {
        reportSeq += 1
        let seq = reportSeq
        reportLoading = true
        reportError = nil
        hoverIndex = nil
        let bounds = rangeBounds(range)
        do {
            let baseQuery = [
                URLQueryItem(name: "from", value: bounds.from),
                URLQueryItem(name: "to", value: bounds.to)
            ]
            let base: RecordReport = try await env.api.get("/schedule/record/report", query: baseQuery)
            guard seq == reportSeq else { return }
            filterItems = base.items ?? []
            if !selectedItemKey.isEmpty {
                let filtered: RecordReport = try await env.api.get(
                    "/schedule/record/report",
                    query: baseQuery + [URLQueryItem(name: "itemKey", value: selectedItemKey)]
                )
                guard seq == reportSeq else { return }
                report = filtered
            } else {
                report = base
            }
        } catch {
            guard seq == reportSeq else { return }
            reportError = apiMessage(error)
        }
        if seq == reportSeq { reportLoading = false }
    }

    private func rangeBounds(_ kind: String) -> (from: String, to: String) {
        let end = today
        switch kind {
        case "month":
            return ("\(String(end.prefix(7)))-01", end)
        case "30":
            return (ScheduleLogic.addDays(end, -29), end)
        default:
            return (ScheduleLogic.addDays(end, -6), end)
        }
    }

    // MARK: - 切换页签 / 范围 / 筛选

    private func switchTab(_ next: String) {
        guard tab != next else { return }
        tab = next
        if next == "report" {
            Task { await loadReport() }
        } else {
            Task { await loadToday() }
        }
    }

    private func pickItem(_ key: String) {
        guard selectedItemKey != key else { return }
        selectedItemKey = key
        Task { await loadReport() }
    }

    // MARK: - 记一笔 / 撤回 / 今日删除

    private func onTap(_ item: ScheduleQuickPreset) async {
        guard !pendingKeys.contains(item.key) else { return }
        pendingKeys.insert(item.key)
        let started = Date()
        defer { releaseLock(item.key, started: started) }
        do {
            let created: ScheduleRecordItem = try await env.api.post(
                "/schedule/record",
                body: ScheduleRecordRequest(itemKey: item.key, itemName: item.name)
            )
            if !todayRecords.contains(where: { $0.id == created.id }) {
                if Self.dateOf(created.recordedAt) == today {
                    todayRecords.insert(created, at: 0)
                }
            }
            if report != nil { await loadReport() }
            notifyChanged()
            showUndo(created)
        } catch {
            model.toast(apiMessage(error), style: .error)
        }
    }

    private func releaseLock(_ key: String, started: Date) {
        let remain = max(0, Self.minLockSeconds - Date().timeIntervalSince(started))
        Task { @MainActor in
            if remain > 0 {
                try? await Task.sleep(nanoseconds: UInt64(remain * 1_000_000_000))
            }
            pendingKeys.remove(key)
        }
    }

    private func showUndo(_ record: ScheduleRecordItem) {
        undoTask?.cancel()
        withAnimation(.easeOut(duration: 0.18)) { undoRecord = record }
        undoTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 6_000_000_000)
            guard !Task.isCancelled else { return }
            if undoRecord?.id == record.id {
                withAnimation(.easeIn(duration: 0.18)) { undoRecord = nil }
            }
        }
    }

    private func undoRecordNow(_ record: ScheduleRecordItem) async {
        undoTask?.cancel()
        undoRecord = nil
        do {
            try await env.api.deleteVoid("/schedule/record/\(record.id)")
            todayRecords.removeAll { $0.id == record.id }
            if report != nil { await loadReport() }
            notifyChanged()
            model.toast("已撤回", style: .success)
        } catch {
            model.toast(apiMessage(error), style: .error)
        }
    }

    private func deleteToday(_ record: ScheduleRecordItem) async {
        do {
            try await env.api.deleteVoid("/schedule/record/\(record.id)")
            todayRecords.removeAll { $0.id == record.id }
            if report != nil { await loadReport() }
            notifyChanged()
            model.toast("已删除", style: .success)
        } catch {
            model.toast(apiMessage(error), style: .error)
        }
    }

    private func deleteRecord(_ record: ScheduleRecordItem) async {
        deleteTarget = nil
        do {
            try await env.api.deleteVoid("/schedule/record/\(record.id)")
            model.toast("已删除", style: .success)
            notifyChanged()
            await loadToday()
            if report != nil { await loadReport() }
        } catch {
            model.toast(apiMessage(error), style: .error)
        }
    }

    private func notifyChanged() {
        Task { await model.onQuickChanged() }
    }

    // MARK: - 明细改时间

    private func startEditTime(_ record: ScheduleRecordItem) {
        editingId = record.id
        let parsed = Self.parseRecordedAt(record.recordedAt)
        editingTime = min(parsed, Date())
    }

    private func cancelEditTime() {
        editingId = nil
    }

    private func saveTime(_ record: ScheduleRecordItem) async {
        guard !savingTime else { return }
        savingTime = true
        defer { savingTime = false }
        let value = Self.formatRecordedAt(editingTime)
        do {
            try await env.api.putVoid("/schedule/record/\(record.id)", body: ScheduleRecordUpdateRequest(recordedAt: value))
            cancelEditTime()
            model.toast("时间已更新", style: .success)
            notifyChanged()
            await loadToday()
            if report != nil { await loadReport() }
        } catch {
            model.toast(apiMessage(error), style: .error)
        }
    }

    // MARK: - 预设管理行为

    private func startManage() {
        managing = true
        newName = ""
        editingKey = ""
        editingName = ""
    }

    private func normalizeName(_ raw: String) -> String {
        raw.components(separatedBy: .whitespacesAndNewlines)
            .filter { !$0.isEmpty }
            .joined(separator: " ")
    }

    private func onAdd() {
        let name = normalizeName(newName)
        guard !name.isEmpty else { model.toast("请输入事件名称", style: .warning); return }
        guard name.count <= Self.maxNameLength else { model.toast("名称不能超过 20 个字", style: .warning); return }
        guard !items.contains(where: { $0.name == name }) else { model.toast("已有同名事件", style: .warning); return }
        guard items.count < Self.maxItems else { model.toast("最多只能有 20 个事件", style: .warning); return }
        let item = ScheduleQuickPreset(key: UUID().uuidString.lowercased(), name: name)
        items.append(item)
        newName = ""
        persistPresets()
    }

    private func startRename(_ item: ScheduleQuickPreset) {
        editingKey = item.key
        editingName = item.name
    }

    private func cancelRename() {
        editingKey = ""
        editingName = ""
    }

    private func confirmRename(_ item: ScheduleQuickPreset) {
        let name = normalizeName(editingName)
        guard !name.isEmpty else { model.toast("请输入事件名称", style: .warning); return }
        guard name.count <= Self.maxNameLength else { model.toast("名称不能超过 20 个字", style: .warning); return }
        guard let index = items.firstIndex(where: { $0.key == item.key }) else { model.toast("请输入事件名称", style: .warning); return }
        guard !items.contains(where: { $0.key != item.key && $0.name == name }) else { model.toast("已有同名事件", style: .warning); return }
        items[index].name = name
        cancelRename()
        persistPresets()
    }

    private func removePreset(_ item: ScheduleQuickPreset) {
        removePresetTarget = nil
        items.removeAll { $0.key == item.key }
        persistPresets()
        model.toast("已删除", style: .success)
    }

    private func persistPresets() {
        guard let data = try? JSONEncoder().encode(items), let json = String(data: data, encoding: .utf8) else { return }
        if let sync = prefSync {
            sync.writePref(localKey: Self.localKey, serverKey: Self.serverKey, value: json)
        } else {
            UserDefaults.standard.set(json, forKey: Self.localKey)
        }
    }

    // MARK: - 预设存储

    private static var defaultItems: [ScheduleQuickPreset] {
        [
            ScheduleQuickPreset(key: "default-poop", name: "拉屎"),
            ScheduleQuickPreset(key: "default-period", name: "姨妈"),
            ScheduleQuickPreset(key: "default-water", name: "喝水"),
            ScheduleQuickPreset(key: "default-shower", name: "洗澡")
        ]
    }

    private static func parseItems(_ raw: String) -> [ScheduleQuickPreset] {
        guard let data = raw.data(using: .utf8), let decoded = try? JSONDecoder().decode([ScheduleQuickPreset].self, from: data) else {
            return defaultItems
        }
        var keys = Set<String>()
        var names = Set<String>()
        var result: [ScheduleQuickPreset] = []
        for item in decoded {
            let key = item.key.trimmingCharacters(in: .whitespacesAndNewlines)
            let name = item.name.components(separatedBy: .whitespacesAndNewlines).filter { !$0.isEmpty }.joined(separator: " ")
            guard !key.isEmpty, !name.isEmpty, key.count <= 64, name.count <= maxNameLength else { continue }
            guard !keys.contains(key), !names.contains(name) else { continue }
            keys.insert(key)
            names.insert(name)
            result.append(ScheduleQuickPreset(key: key, name: name))
            if result.count >= maxItems { break }
        }
        return result
    }

    // MARK: - 时间解析

    private static func splitRecordedAt(_ value: String) -> (date: String, time: String) {
        let normalized = value.replacingOccurrences(of: "T", with: " ")
        let date = String(normalized.prefix(10))
        let time: String
        if normalized.count >= 16 {
            time = String(normalized.dropFirst(11).prefix(5))
        } else {
            time = ""
        }
        return (date, time)
    }

    private static func dateOf(_ value: String) -> String {
        splitRecordedAt(value).date
    }

    private static func timeOf(_ value: String) -> String {
        splitRecordedAt(value).time
    }

    private static func parseRecordedAt(_ value: String) -> Date {
        let normalized = value.replacingOccurrences(of: "T", with: " ")
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        for format in ["yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd"] {
            formatter.dateFormat = format
            if let date = formatter.date(from: String(normalized.prefix(format.count))) { return date }
        }
        return Date()
    }

    private static func formatRecordedAt(_ date: Date) -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd HH:mm:ss"
        return formatter.string(from: date)
    }
}

// MARK: - 文件私有类型

private struct ScheduleQuickPreset: Codable, Identifiable, Hashable {
    let key: String
    var name: String
    var id: String { key }
}

private struct ScheduleQuickBar: Identifiable {
    let key: String
    let date: String
    let label: String
    let count: Int
    let height: CGFloat
    var id: String { key }
}

private struct ScheduleQuickGroup: Identifiable {
    let date: String
    let items: [ScheduleRecordItem]
    var id: String { date }
}
