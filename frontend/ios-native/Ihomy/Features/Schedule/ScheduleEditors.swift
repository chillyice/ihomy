import SwiftUI

// MARK: - 统一日程弹窗的兼容入口

/// 旧版「新建/编辑提醒」入口。Web 重构后提醒/事项/计划/纪念日共用同一个日程弹窗,
/// 这里保持原公开签名,实际转入 `ScheduleDialogView`,新建时预置为当天提醒。
struct ReminderEditorView: View {
    @Environment(AppEnvironment.self) private var env
    let existing: ReminderItem?
    let onSaved: () -> Void

    init(existing: ReminderItem? = nil, onSaved: @escaping () -> Void) {
        self.existing = existing
        self.onSaved = onSaved
    }

    private var target: ScheduleEditorTarget {
        if let existing {
            return ScheduleEditorTarget(kind: "REMINDER", itemId: existing.id, date: existing.remindDate, lockedType: true)
        }
        return ScheduleEditorTarget(kind: "REMINDER", itemId: nil, date: nil, lockedType: false)
    }

    var body: some View {
        ScheduleDialogView(
            target: target,
            bundle: ScheduleRecordBundle(reminder: existing),
            members: [],
            preset: existing == nil ? "REMINDER" : nil
        ) {
            onSaved()
        }
    }
}

/// 旧版「新建/编辑计划」入口,转入统一日程弹窗;新建默认无日期即计划。
struct PlanEditorView: View {
    let existing: PlanItem?
    let onSaved: () -> Void

    init(existing: PlanItem? = nil, onSaved: @escaping () -> Void) {
        self.existing = existing
        self.onSaved = onSaved
    }

    private var target: ScheduleEditorTarget {
        if let existing {
            return ScheduleEditorTarget(kind: "PLAN", itemId: existing.id, date: existing.targetDate, lockedType: true)
        }
        return ScheduleEditorTarget(kind: "PLAN", itemId: nil, date: nil, lockedType: false)
    }

    var body: some View {
        ScheduleDialogView(
            target: target,
            bundle: ScheduleRecordBundle(plan: existing),
            members: []
        ) {
            onSaved()
        }
    }
}

/// 旧版「新建/编辑纪念日」入口,转入统一日程弹窗;新建预置每年循环,可再选农历与提前提醒。
struct AnniversaryEditorView: View {
    @Environment(AppEnvironment.self) private var env
    let existing: AnniversaryItem?
    let onSaved: () -> Void

    @State private var members: [MemberItem] = []

    init(existing: AnniversaryItem? = nil, onSaved: @escaping () -> Void) {
        self.existing = existing
        self.onSaved = onSaved
    }

    private var target: ScheduleEditorTarget {
        if let existing {
            return ScheduleEditorTarget(kind: "ANNIVERSARY", itemId: existing.id, date: nil, lockedType: true)
        }
        return ScheduleEditorTarget(kind: "ANNIVERSARY", itemId: nil, date: nil, lockedType: false)
    }

    var body: some View {
        ScheduleDialogView(
            target: target,
            bundle: ScheduleRecordBundle(anniversary: existing),
            members: members,
            preset: existing == nil ? "ANNIVERSARY" : nil
        ) {
            onSaved()
        }
        .task {
            if let list: [MemberItem] = try? await env.api.get("/member/list") {
                members = list
            }
        }
    }
}

// MARK: - 家庭任务发布

/// 对应 Web `Task.vue` 的发布任务弹窗(宽 460):标题、描述、奖励方式(无奖励 / 积分 / 物品)。
struct TaskEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let onSaved: () -> Void

    @State private var title = ""
    @State private var detail = ""
    @State private var rewardType = "NONE"
    @State private var rewardPoints = "10"
    @State private var rewardItem = ""
    @State private var saving = false
    @State private var noticeText: String?

    private let rewardOptions: [(key: String, label: String)] = [
        ("NONE", "无奖励"),
        ("POINTS", "积分"),
        ("ITEM", "物品描述")
    ]

    init(onSaved: @escaping () -> Void) {
        self.onSaved = onSaved
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if let noticeText, !noticeText.isEmpty {
                        HStack(alignment: .center, spacing: 8) {
                            Image(systemName: "exclamationmark.triangle.fill")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.warning)
                            Text(noticeText)
                                .font(.system(size: 13))
                                .foregroundStyle(palette.text)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .padding(.horizontal, 12)
                        .padding(.vertical, 9)
                        .background(palette.warning.opacity(0.12), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }

                    VStack(alignment: .leading, spacing: 5) {
                        fieldLabel("任务标题", palette: palette)
                        TextField("如：今晚洗碗、帮忙拿快递", text: $title)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .padding(.horizontal, 12)
                            .padding(.vertical, 10)
                            .background(palette.backgroundSecondary.opacity(0.5), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                    }

                    VStack(alignment: .leading, spacing: 5) {
                        fieldLabel("任务描述", palette: palette)
                        ZStack(alignment: .topLeading) {
                            if detail.isEmpty {
                                Text("补充说明（可选）")
                                    .font(.system(size: 14))
                                    .foregroundStyle(palette.textTertiary)
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 11)
                                    .allowsHitTesting(false)
                            }
                            TextEditor(text: $detail)
                                .font(.system(size: 14))
                                .foregroundStyle(palette.text)
                                .scrollContentBackground(.hidden)
                                .frame(minHeight: 86, maxHeight: 130)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                        }
                        .background(palette.backgroundSecondary.opacity(0.5), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                    }

                    VStack(alignment: .leading, spacing: 7) {
                        fieldLabel("奖励", palette: palette)
                        AlbumFlowLayout(spacing: 8) {
                            ForEach(rewardOptions, id: \.key) { option in
                                rewardChoice(option.key, label: option.label, palette: palette)
                            }
                        }
                    }

                    if rewardType == "POINTS" {
                        VStack(alignment: .leading, spacing: 5) {
                            fieldLabel("积分数量", palette: palette)
                            HStack(spacing: 8) {
                                stepButton("minus", disabled: (Int(rewardPoints) ?? 0) <= 1, palette: palette) {
                                    adjustPoints(-1)
                                }
                                TextField("1", text: $rewardPoints)
                                    .font(.system(size: 14).monospacedDigit())
                                    .foregroundStyle(palette.text)
                                    .keyboardType(.numberPad)
                                    .multilineTextAlignment(.center)
                                    .padding(.vertical, 9)
                                    .frame(maxWidth: .infinity)
                                    .background(palette.backgroundSecondary.opacity(0.5), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                    .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                                stepButton("plus", disabled: false, palette: palette) {
                                    adjustPoints(1)
                                }
                            }
                        }
                    }

                    if rewardType == "ITEM" {
                        VStack(alignment: .leading, spacing: 5) {
                            fieldLabel("物品描述", palette: palette)
                            TextField("如：一杯奶茶、周末免做家务一天", text: $rewardItem)
                                .font(.system(size: 14))
                                .foregroundStyle(palette.text)
                                .textInputAutocapitalization(.never)
                                .autocorrectionDisabled()
                                .padding(.horizontal, 12)
                                .padding(.vertical, 10)
                                .background(palette.backgroundSecondary.opacity(0.5), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 14)
                .frame(maxWidth: 460)
                .frame(maxWidth: .infinity)
            }
            .background(palette.background.ignoresSafeArea())
            .safeAreaInset(edge: .bottom) {
                footer(palette: palette)
            }
            .navigationTitle("发布任务")
            .navigationBarTitleDisplayMode(.inline)
        }
        .interactiveDismissDisabled(saving)
    }

    private func fieldLabel(_ text: String, palette: ThemePalette) -> some View {
        Text(text)
            .font(.system(size: 13, weight: .medium))
            .foregroundStyle(palette.text)
    }

    private func rewardChoice(_ key: String, label: String, palette: ThemePalette) -> some View {
        let selected = rewardType == key
        return Button {
            rewardType = key
        } label: {
            HStack(spacing: 6) {
                ZStack {
                    Circle()
                        .strokeBorder(selected ? palette.brand : palette.textSecondary.opacity(0.5), lineWidth: 1.5)
                        .frame(width: 15, height: 15)
                    if selected {
                        Circle()
                            .fill(palette.brand)
                            .frame(width: 7, height: 7)
                    }
                }
                Text(label)
                    .font(.system(size: 13))
                    .foregroundStyle(selected ? palette.text : palette.textSecondary)
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 6)
            .background(selected ? palette.brand.opacity(0.10) : Color.clear, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 9, style: .continuous)
                    .strokeBorder(selected ? palette.brand.opacity(0.55) : palette.border, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    private func stepButton(_ icon: String, disabled: Bool, palette: ThemePalette, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon)
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(palette.textSecondary)
                .frame(width: 34, height: 34)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .opacity(disabled ? 0.45 : 1)
    }

    private func adjustPoints(_ delta: Int) {
        let current = Int(rewardPoints.trimmingCharacters(in: .whitespacesAndNewlines)) ?? 0
        let next = max(1, current + delta)
        rewardPoints = String(next)
    }

    private func footer(palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            Spacer(minLength: 0)
            Button("取消") {
                dismiss()
            }
            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            .disabled(saving)
            Button {
                Task { await save() }
            } label: {
                HStack(spacing: 6) {
                    if saving {
                        ProgressView().controlSize(.small)
                    }
                    Text("保存")
                }
            }
            .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            .disabled(saving)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .background(palette.background)
        .overlay(alignment: .top) {
            Rectangle().fill(palette.border).frame(height: 1)
        }
    }

    private func save() async {
        guard !saving else { return }
        let trimmedTitle = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedTitle.isEmpty else {
            noticeText = "请填写任务标题"
            return
        }
        let points = Int(rewardPoints.trimmingCharacters(in: .whitespacesAndNewlines)) ?? 0
        if rewardType == "POINTS" && points < 1 {
            noticeText = "请填写积分数量"
            return
        }
        noticeText = nil
        saving = true
        defer { saving = false }
        let request = TaskRequest(
            title: trimmedTitle,
            description: detail.trimmingCharacters(in: .whitespacesAndNewlines),
            rewardType: rewardType,
            rewardPoints: rewardType == "POINTS" ? points : 0,
            rewardItem: rewardType == "ITEM" ? rewardItem.trimmingCharacters(in: .whitespacesAndNewlines) : nil
        )
        do {
            try await env.api.postVoid("/task", body: request)
            onSaved()
            dismiss()
        } catch {
            noticeText = apiMessage(error)
        }
    }
}

// MARK: - 记一笔(独立路由兼容入口)

/// 旧版独立「记一笔」入口,保持公开签名;实际展示完整的 `QuickRecordView`(预设、今日记录、报表与预设管理)。
struct RecordEditorView: View {
    @Environment(AppEnvironment.self) private var env
    let onSaved: () -> Void

    @State private var model = ScheduleHubModel()

    init(onSaved: @escaping () -> Void) {
        self.onSaved = onSaved
    }

    var body: some View {
        QuickRecordView(model: model, target: .record())
            .onAppear {
                model.attach(env)
            }
            .onDisappear {
                onSaved()
            }
    }
}
