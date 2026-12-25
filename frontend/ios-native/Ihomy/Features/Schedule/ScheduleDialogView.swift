import SwiftUI

/// 统一新增 / 编辑弹窗。对应 Web `ScheduleDialog.vue`:
/// 表单只问「标题 / 内容 / 日期 / 循环 / 提醒」,分类由 `ScheduleLogic.classify` 实时推导,
/// 保存路由到计划、提醒或纪念日接口;纪念日与提醒再单独保存分享范围。
struct ScheduleDialogView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let target: ScheduleEditorTarget
    let bundle: ScheduleRecordBundle
    let members: [MemberItem]
    let onSaved: () async -> Void

    @State private var form: ScheduleDialogForm
    @State private var saving = false
    @State private var pendingShare: ScheduleSavedRef?
    @State private var noticeText: String?
    @State private var noticeTask: Task<Void, Never>?

    @State private var audienceLoaded = false
    @State private var canShare = true
    @State private var audienceFamilies: [ScheduleShareFamily] = []
    @State private var selectedFamilyIds: Set<Int64> = []

    init(target: ScheduleEditorTarget, bundle: ScheduleRecordBundle, members: [MemberItem], preset: String? = nil, onSaved: @escaping () async -> Void) {
        self.target = target
        self.bundle = bundle
        self.members = members
        self.onSaved = onSaved
        _form = State(initialValue: Self.makeInitialForm(target: target, bundle: bundle, preset: preset))
    }

    // MARK: - 推导状态

    private var isEdit: Bool { target.itemId != nil }
    private var editingKind: String? { isEdit ? target.kind : nil }
    private var missingRecord: Bool {
        guard target.itemId != nil else { return false }
        switch target.kind {
        case "ANNIVERSARY": return bundle.anniversary == nil
        case "PLAN": return bundle.plan == nil
        default: return bundle.reminder == nil
        }
    }

    private var yearly: Bool { form.repeatType == "YEARLY" }
    private var monthly: Bool { form.repeatType == "MONTHLY" }
    private var monthlyDayOnly: Bool { monthly }
    private var lunar: Bool { form.calendar == "lunar" }
    private var showMonthDay: Bool { yearly || monthlyDayOnly }
    private var showDatePicker: Bool { !lunar && !showMonthDay }
    private var isFullLunar: Bool { !(yearly || monthlyDayOnly) }
    private var showLunarYear: Bool { lunar && isFullLunar }
    private var showLunarLeap: Bool { lunar && !monthlyDayOnly }

    private var hasDateValue: Bool {
        yearly || monthly || (form.withDate && ScheduleLogic.isDateString(form.date))
    }

    private var kind: String {
        ScheduleLogic.classify(hasDate: hasDateValue, repeatType: form.repeatType, remind: form.remind)
    }

    private var typeText: String { ScheduleTypeName.label(kind) }
    private var shareable: Bool { ["ANNIVERSARY", "REMINDER", "TASK"].contains(kind) }
    private var showNotifyChannels: Bool {
        form.remind != "NONE" && (kind == "REMINDER" || kind == "TASK")
    }

    private var repeatOptions: [String] {
        guard let editingKind else { return RepeatType.options }
        switch editingKind {
        case "ANNIVERSARY": return ["YEARLY", "MONTHLY"]
        case "TASK": return ["DAILY", "WEEKLY", "MONTHLY", "YEARLY"]
        default: return ["NONE"]
        }
    }

    private var remindOptions: [String] {
        guard let editingKind else {
            return yearly || monthly ? [ScheduleRemind.none, ScheduleRemind.onTime, ScheduleRemind.advance] : [ScheduleRemind.none, ScheduleRemind.onTime]
        }
        switch editingKind {
        case "ANNIVERSARY": return [ScheduleRemind.none, ScheduleRemind.advance]
        case "REMINDER", "TASK": return [ScheduleRemind.onTime]
        default: return [ScheduleRemind.none]
        }
    }

    private var maxDay: Int {
        if lunar { return 30 }
        if monthlyDayOnly { return 31 }
        return ScheduleLogic.daysInMonth(year: 2024, month: max(1, form.month))
    }

    private var dayOptions: [Int] {
        Array(1...max(1, max(maxDay, form.day)))
    }

    private var planReminderHint: String {
        guard isEdit, !form.planRemindTime.isEmpty else { return "" }
        return "该计划已设置提醒 \(form.planRemindTime)，会继续保留"
    }

    private var dateBinding: Binding<Date> {
        Binding(
            get: { ScheduleLogic.parseLocal(form.date) ?? Date() },
            set: { form.date = ScheduleLogic.stringLocal($0) }
        )
    }

    private var withDateBinding: Binding<Bool> {
        Binding(
            get: { form.withDate },
            set: { value in
                form.withDate = value
                if value {
                    if !ScheduleLogic.isDateString(form.date) { form.date = ScheduleLogic.todayString() }
                } else {
                    form.date = ""
                }
            }
        )
    }

    private var timeBinding: Binding<Date> {
        Binding(
            get: { Date.fromClock(form.time) },
            set: { form.time = $0.clockText }
        )
    }

    // MARK: - 视图

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    typeLine
                    if let noticeText {
                        noticeBanner(noticeText)
                    }
                    if let pendingShare {
                        pendingShareBlock(pendingShare)
                    } else if missingRecord {
                        missingBlock
                    } else {
                        formContent
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 14)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .background(palette.background.ignoresSafeArea())
            .safeAreaInset(edge: .bottom) {
                footer
            }
            .navigationTitle(isEdit ? "编辑日程" : "新增日程")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .principal) {
                    Text(isEdit ? "编辑日程" : "新增日程")
                        .font(.headline)
                        .foregroundStyle(palette.text)
                }
            }
        }
        .interactiveDismissDisabled(saving)
        .task {
            await loadAudience()
        }
        .onDisappear {
            noticeTask?.cancel()
        }
    }

    private var typeLine: some View {
        let palette = env.theme.palette
        return HStack(spacing: 8) {
            Text("将保存为「\(typeText)」")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            TagChip(text: typeText, tint: ScheduleLogic.badgeColor(kind, sourceKey: "", palette: palette))
            Spacer(minLength: 0)
        }
    }

    private func noticeBanner(_ text: String) -> some View {
        let palette = env.theme.palette
        return HStack(alignment: .center, spacing: 8) {
            Image(systemName: "exclamationmark.triangle.fill")
                .font(.system(size: 13))
                .foregroundStyle(palette.warning)
            Text(text)
                .font(.system(size: 13))
                .foregroundStyle(palette.text)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 9)
        .background(palette.warning.opacity(0.12), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }

    private func pendingShareBlock(_ pending: ScheduleSavedRef) -> some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 8) {
                Image(systemName: "exclamationmark.triangle.fill")
                    .foregroundStyle(palette.warning)
                Text("内容已保存，但分享没有设置成功")
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(palette.text)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(12)
            .background(palette.warning.opacity(0.12), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            Text(pending.kind == "ANNIVERSARY" ? "纪念日本身已保存，可以稍后重试分享。" : "提醒本身已保存，可以稍后重试分享。")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
        }
    }

    private var missingBlock: some View {
        EmptyStateView(icon: "calendar.badge.exclamationmark", title: "这条日程已不存在", message: "可能已被删除或收回分享，请关闭后刷新。")
    }

    @ViewBuilder
    private var formContent: some View {
        titleField
        contentField
        calendarSection
        if showDatePicker { dateSection }
        if !lunar && showMonthDay { solarMonthDaySection }
        if lunar { lunarSection }
        repeatSection
        if kind == "ANNIVERSARY" { membersSection }
        remindSection
        if form.remind != "NONE" { remindTimeSection }
        if showNotifyChannels { notifyChannelsSection }
        if !planReminderHint.isEmpty {
            fieldHint(planReminderHint, color: env.theme.palette.textSecondary)
        }
        if shareable && audienceLoaded { audienceSection }
        if isEdit {
            fieldHint("类型与提醒方式保存后不可更改，需要变更请删除后重新添加")
        }
    }

    // MARK: - 基础字段

    private var titleField: some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 5) {
            fieldLabel("标题")
            TextField("如：交物业费、妈妈生日", text: $form.title)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .font(.system(size: 14))
                .foregroundStyle(palette.text)
                .padding(.horizontal, 11)
                .padding(.vertical, 9)
                .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                .onChange(of: form.title) { _, newValue in
                    if newValue.count > 100 { form.title = String(newValue.prefix(100)) }
                }
        }
        .disabled(saving)
    }

    private var contentField: some View {
        VStack(alignment: .leading, spacing: 5) {
            fieldLabel("内容")
            ScheduleContentEditorView(
                content: $form.content,
                placeholder: "补充说明（可选）",
                maxLength: 500
            )
            .disabled(saving)
        }
    }

    // MARK: - 历法与日期

    private var calendarSection: some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 6) {
            fieldLabel("历法")
            HStack(spacing: 8) {
                calendarRadio("阳历", value: "solar", selected: !lunar)
                calendarRadio("农历", value: "lunar", selected: lunar)
            }
            fieldHint("纪念日与循环提醒都适用；选农历后按农历年月日换算公历")
        }
        .disabled(saving)
    }

    private func calendarRadio(_ title: String, value: String, selected: Bool) -> some View {
        let palette = env.theme.palette
        return Button {
            guard form.calendar != value else { return }
            Task { await handleCalendarChange(to: value) }
        } label: {
            HStack(spacing: 6) {
                Image(systemName: selected ? "largecircle.fill.circle" : "circle")
                    .font(.system(size: 15))
                    .foregroundStyle(selected ? palette.brand : palette.textTertiary)
                Text(title)
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 7)
            .background(selected ? palette.brand.opacity(0.10) : palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(selected ? palette.brand.opacity(0.45) : palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    private var dateSection: some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 6) {
            HStack {
                fieldLabel("日期")
                Spacer()
                Toggle("", isOn: withDateBinding)
                    .labelsHidden()
                    .tint(palette.brand)
                    .scaleEffect(0.85)
                    .disabled(saving)
            }
            if form.withDate {
                DatePicker("", selection: dateBinding, displayedComponents: .date)
                    .labelsHidden()
                    .datePickerStyle(.compact)
                    .environment(\.locale, Locale(identifier: "zh_CN"))
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .disabled(saving)
            }
            fieldHint("不选日期会先放进「待安排」")
        }
    }

    private var solarMonthDaySection: some View {
        VStack(alignment: .leading, spacing: 10) {
            if yearly {
                HStack(alignment: .top, spacing: 12) {
                    pickerField("月份", selection: Binding(
                        get: { form.month },
                        set: { form.month = $0; clampDay() }
                    ), options: Array(1...12), label: { "\($0) 月" })
                    pickerField("日期", selection: $form.day, options: dayOptions, label: { "\($0) 日" })
                }
            } else {
                pickerField("日期", selection: $form.day, options: dayOptions, label: { "\($0) 日" })
            }
        }
        .disabled(saving)
    }

    private var lunarSection: some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 10) {
            if showLunarYear {
                HStack(alignment: .top, spacing: 12) {
                    pickerField("农历年", selection: Binding(
                        get: { form.lunarYear },
                        set: { newValue in
                            form.lunarYear = newValue
                            Task { await onLunarFieldChange() }
                        }
                    ), options: lunarYearOptions, label: { "\($0) 年" })
                    pickerField("月份", selection: Binding(
                        get: { form.month },
                        set: { newValue in
                            form.month = newValue
                            clampDay()
                            Task { await onLunarFieldChange() }
                        }
                    ), options: Array(1...12), label: { "\($0) 月" })
                }
                pickerField("日期", selection: Binding(
                    get: { form.day },
                    set: { newValue in
                        form.day = newValue
                        Task { await onLunarFieldChange() }
                    }
                ), options: dayOptions, label: { "\($0) 日" })
            } else if !monthlyDayOnly {
                HStack(alignment: .top, spacing: 12) {
                    pickerField("月份", selection: Binding(
                        get: { form.month },
                        set: { form.month = $0; clampDay() }
                    ), options: Array(1...12), label: { "\($0) 月" })
                    pickerField("日期", selection: Binding(
                        get: { form.day },
                        set: { form.day = $0; Task { await onLunarFieldChange() } }
                    ), options: dayOptions, label: { "\($0) 日" })
                }
            } else {
                pickerField("日期", selection: Binding(
                    get: { form.day },
                    set: { form.day = $0; Task { await onLunarFieldChange() } }
                ), options: dayOptions, label: { "\($0) 日" })
            }
            if showLunarLeap {
                Toggle(isOn: Binding(
                    get: { form.isLeap == 1 },
                    set: { newValue in
                        form.isLeap = newValue ? 1 : 0
                        Task { await onLunarFieldChange() }
                    }
                )) {
                    Text("闰月")
                        .font(.system(size: 14))
                        .foregroundStyle(palette.text)
                }
                .tint(palette.brand)
                .disabled(saving)
            }
            if showLunarYear && ScheduleLogic.isDateString(form.date) {
                fieldHint("对应公历：\(form.date)", color: palette.leafInk)
            }
        }
        .disabled(saving)
    }

    private var lunarYearOptions: [Int] {
        var years = Array(1900...2100)
        if !years.contains(form.lunarYear) { years.insert(form.lunarYear, at: 0) }
        return years
    }

    // MARK: - 循环与提醒

    private var repeatSection: some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 5) {
            fieldLabel("循环")
            Picker("", selection: Binding(
                get: { form.repeatType },
                set: { newValue in handleRepeatChange(newValue) }
            )) {
                ForEach(repeatOptions, id: \.self) { option in
                    Text(repeatText(option)).tag(option)
                }
            }
            .pickerStyle(.menu)
            .tint(palette.text)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
            if form.repeatType != "NONE" {
                fieldHint(lunar ? "农历每年 / 农历每月按农历日期推算；农历每月按农历日号重复，遇闰月不触发；纪念日与循环提醒都适用" : "每天 / 每周 / 每月按所选日期推算")
            }
        }
        .disabled(saving)
    }

    private var membersSection: some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 6) {
            fieldLabel("关联成员")
            if members.isEmpty {
                Text("暂无可选成员")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textTertiary)
            } else {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(members) { member in
                            let selected = form.memberIds.contains(member.id)
                            Button {
                                toggleMember(member.id)
                            } label: {
                                HStack(spacing: 5) {
                                    Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                                        .font(.system(size: 14))
                                    Text(member.displayName)
                                        .font(.system(size: 13, weight: selected ? .semibold : .regular))
                                }
                                .foregroundStyle(selected ? palette.leafInk : palette.textSecondary)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 6)
                                .background(selected ? palette.leafWash : palette.backgroundSecondary.opacity(0.5), in: Capsule())
                                .overlay(Capsule().strokeBorder(selected ? palette.leaf.opacity(0.4) : palette.border, lineWidth: 1))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
            fieldHint("可选择多位成员（不选则为家庭纪念日）")
        }
        .disabled(saving)
    }

    private var remindSection: some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 5) {
            fieldLabel("提醒")
            Picker("", selection: Binding(
                get: { form.remind },
                set: { newValue in handleRemindChange(newValue) }
            )) {
                ForEach(remindOptions, id: \.self) { option in
                    Text(remindText(option)).tag(option)
                }
            }
            .pickerStyle(.menu)
            .tint(palette.text)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
        }
        .disabled(saving)
    }

    private var remindTimeSection: some View {
        let palette = env.theme.palette
        return HStack(alignment: .bottom, spacing: 12) {
            if form.remind == ScheduleRemind.advance {
                pickerField("提前天数", selection: $form.advanceDays, options: Array(1...max(30, form.advanceDays)), label: { "提前 \($0) 天" })
            }
            VStack(alignment: .leading, spacing: 5) {
                fieldLabel("提醒时刻")
                DatePicker("", selection: timeBinding, displayedComponents: .hourAndMinute)
                    .labelsHidden()
                    .datePickerStyle(.compact)
                    .environment(\.locale, Locale(identifier: "zh_CN"))
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 5)
                    .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
            }
        }
        .disabled(saving)
    }

    private var notifyChannelsSection: some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 6) {
            fieldLabel("提醒方式")
            HStack(spacing: 14) {
                channelToggle("EMAIL", title: "邮箱")
                channelToggle("APP", title: "App 提醒")
            }
            fieldHint("都不勾选时默认在 App 内提醒；勾选邮箱会发送到你的账号邮箱。")
        }
        .disabled(saving)
    }

    private func channelToggle(_ value: String, title: String) -> some View {
        let palette = env.theme.palette
        let selected = form.notifyChannels.contains(value)
        return Button {
            if selected { form.notifyChannels.remove(value) } else { form.notifyChannels.insert(value) }
        } label: {
            HStack(spacing: 6) {
                Image(systemName: selected ? "checkmark.square.fill" : "square")
                    .font(.system(size: 15))
                    .foregroundStyle(selected ? palette.brand : palette.textTertiary)
                Text(title)
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
            }
        }
        .buttonStyle(.plain)
    }

    // MARK: - 分享范围

    private var audienceSection: some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 8) {
            fieldLabel("分享给哪些家庭")
            if canShare {
                if audienceFamilies.isEmpty {
                    fieldHint("还没有可分享的亲友圈家庭，可到「设置 → 家庭设置」里创建或加入亲友圈。")
                } else {
                    VStack(spacing: 6) {
                        ForEach(audienceFamilies) { family in
                            let selected = selectedFamilyIds.contains(family.familyId)
                            Button {
                                toggleFamily(family.familyId)
                            } label: {
                                HStack(spacing: 8) {
                                    Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                                        .font(.system(size: 15))
                                        .foregroundStyle(selected ? palette.leafInk : palette.textTertiary)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(family.label)
                                            .font(.system(size: 14, weight: selected ? .semibold : .regular))
                                            .foregroundStyle(palette.text)
                                        if let circleName = family.circleName, !circleName.isEmpty {
                                            Text(circleName)
                                                .font(.system(size: 12))
                                                .foregroundStyle(palette.textTertiary)
                                        }
                                    }
                                    Spacer(minLength: 0)
                                }
                                .padding(.horizontal, 10)
                                .padding(.vertical, 7)
                                .background(selected ? palette.leafWash : palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(selected ? palette.leaf.opacity(0.45) : palette.border, lineWidth: 1))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    fieldHint("不勾选家庭时，只有本家庭成员能看到。")
                    fieldHint("勾选的家庭也能看到这条内容；加入亲友圈本身不会共享任何内容。")
                    fieldHint("同一内容最多分享到 3 个亲友圈。")
                }
            } else {
                fieldHint("当前设置下，你不能再把这条内容分享到圈外。")
            }
        }
        .disabled(saving)
    }

    // MARK: - 底栏

    private var footer: some View {
        let palette = env.theme.palette
        return HStack(spacing: 10) {
            Button {
                dismiss()
            } label: {
                Text(pendingShare != nil ? "关闭" : "取消")
                    .font(.system(size: 15, weight: .medium))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
            }
            .buttonStyle(WarmGhostButtonStyle(palette: palette))
            .disabled(saving)

            Button {
                if let pending = pendingShare {
                    Task { await retryAudience(pending) }
                } else {
                    Task { await save() }
                }
            } label: {
                HStack(spacing: 6) {
                    if saving { ProgressView().controlSize(.small).tint(.white) }
                    Text(pendingShare != nil ? "重试" : "保存")
                        .font(.system(size: 15, weight: .semibold))
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 10)
            }
            .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
            .disabled(saving || (missingRecord && pendingShare == nil))
        }
        .padding(.horizontal, 16)
        .padding(.top, 10)
        .padding(.bottom, max(10, env.layout.isMobileLayout ? 8 : 12))
        .background(palette.card.opacity(0.98))
        .overlay(alignment: .top) {
            Rectangle().fill(palette.border).frame(height: 1)
        }
    }

    // MARK: - 通用字段样式

    private func fieldLabel(_ text: String) -> some View {
        Text(text)
            .font(.system(size: 13, weight: .medium))
            .foregroundStyle(env.theme.palette.textSecondary)
    }

    private func fieldHint(_ text: String, color: Color? = nil) -> some View {
        Text(text)
            .font(.system(size: 12))
            .foregroundStyle(color ?? env.theme.palette.textSecondary)
            .lineSpacing(2)
            .fixedSize(horizontal: false, vertical: true)
    }

    private func pickerField<T: Hashable>(_ label: String, selection: Binding<T>, options: [T], label optionLabel: @escaping (T) -> String) -> some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 5) {
            fieldLabel(label)
            Picker("", selection: selection) {
                ForEach(options, id: \.self) { option in
                    Text(optionLabel(option)).tag(option)
                }
            }
            .pickerStyle(.menu)
            .tint(palette.text)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
        }
    }

    // MARK: - 联动

    private func handleRepeatChange(_ newValue: String) {
        form.repeatType = newValue
        if newValue != "NONE" && newValue != "YEARLY" && !form.withDate {
            form.withDate = true
            if !ScheduleLogic.isDateString(form.date) { form.date = ScheduleLogic.todayString() }
        }
        if newValue != "YEARLY" && newValue != "MONTHLY" && form.remind == ScheduleRemind.advance && editingKind == nil {
            form.remind = ScheduleRemind.none
        }
        if newValue == "YEARLY" && form.calendar == "solar" && ScheduleLogic.isDateString(form.date) {
            seedMonthDay()
        }
        if newValue == "MONTHLY" && form.calendar == "solar" && ScheduleLogic.isDateString(form.date) {
            form.day = ScheduleLogic.dayOfMonth(form.date)
        }
        clampDay()
        if form.calendar == "lunar" && isFullLunar {
            Task { await onLunarFieldChange() }
        }
    }

    private func handleRemindChange(_ newValue: String) {
        form.remind = newValue
        if newValue == ScheduleRemind.advance && !yearly && !monthly && editingKind == nil {
            form.remind = ScheduleRemind.none
        }
    }

    private func seedMonthDay() {
        guard ScheduleLogic.isDateString(form.date) else { return }
        form.month = max(1, ScheduleLogic.monthOf(form.date))
        form.day = max(1, ScheduleLogic.dayOfMonth(form.date))
    }

    private func clampDay() {
        let maxValue = maxDay
        if form.day > maxValue { form.day = maxValue }
        if form.day < 1 { form.day = 1 }
    }

    private func hydrateLunarFromDate() async {
        guard let date = try? await convertPublic(["date": ScheduleLogic.isDateString(form.date) ? form.date : ScheduleLogic.todayString()]) else { return }
        applyLunar(date)
    }

    private func refreshLunarContext(syncMonth: Bool) async {
        guard let res = try? await convertPublic(["date": ScheduleLogic.todayString()]) else { return }
        if let year = res.lunarYear, year > 0 { form.lunarYear = year }
        if syncMonth, let month = res.lunarMonth, month > 0 { form.month = month }
    }

    private func applyLunar(_ res: ScheduleConvertResult) {
        if let year = res.lunarYear, year > 0 { form.lunarYear = year }
        if let month = res.lunarMonth, month > 0 { form.month = month }
        if let day = res.lunarDay, day > 0 { form.day = day }
        form.isLeap = (res.isLeap ?? 0) != 0 ? 1 : 0
    }

    private func convertPublic(_ query: [String: String]) async throws -> ScheduleConvertResult {
        let items = query.map { URLQueryItem(name: $0.key, value: $0.value) }
        return try await env.api.get("/public/calendar/convert", query: items)
    }

    private func convertLunarToSolar() async -> String? {
        do {
            let res = try await convertPublic([
                "year": String(form.lunarYear),
                "month": String(form.month),
                "day": String(form.day),
                "leap": form.isLeap != 0 ? "1" : "0"
            ])
            return res.date
        } catch {
            let message = apiMessage(error)
            if !message.isEmpty { showNotice(message) }
            return nil
        }
    }

    private func onLunarFieldChange() async {
        guard showLunarYear else { return }
        if let date = await convertLunarToSolar(), ScheduleLogic.isDateString(date) {
            form.date = date
        } else {
            form.date = ""
        }
    }

    private func handleCalendarChange(to newValue: String) async {
        if newValue == "solar" {
            if isFullLunar {
                guard let date = await convertLunarToSolar(), ScheduleLogic.isDateString(date) else {
                    showNotice("该日期不存在，请重新选择")
                    return
                }
                form.date = date
            }
            form.calendar = "solar"
            clampDay()
            return
        }
        if isFullLunar {
            if !ScheduleLogic.isDateString(form.date) { form.date = ScheduleLogic.todayString() }
            await hydrateLunarFromDate()
        } else {
            await refreshLunarContext(syncMonth: monthlyDayOnly)
            if monthlyDayOnly { form.isLeap = 0 }
        }
        form.calendar = "lunar"
        clampDay()
    }

    private func toggleMember(_ id: Int64) {
        if form.memberIds.contains(id) { form.memberIds.remove(id) } else { form.memberIds.insert(id) }
    }

    private func toggleFamily(_ id: Int64) {
        if selectedFamilyIds.contains(id) { selectedFamilyIds.remove(id) } else { selectedFamilyIds.insert(id) }
    }

    private func showNotice(_ text: String) {
        noticeTask?.cancel()
        noticeText = text
        noticeTask = Task { [self] in
            try? await Task.sleep(nanoseconds: 2_600_000_000)
            guard !Task.isCancelled else { return }
            if noticeText == text { noticeText = nil }
        }
    }

    // MARK: - 分享范围加载 / 保存

    private func loadAudience() async {
        audienceLoaded = false
        canShare = true
        audienceFamilies = []
        selectedFamilyIds = []
        guard env.session.isLoggedIn else {
            audienceLoaded = true
            return
        }
        do {
            let defaults: ScheduleShareDefaults = try await env.api.get("/family/share-default")
            audienceFamilies = defaults.families
            if let id = target.itemId {
                let type = target.kind == "ANNIVERSARY" ? "anniversary" : "reminder"
                let state: ScheduleAudienceState = try await env.api.get("/\(type)/\(id)/audience")
                selectedFamilyIds = Set(state.selectedFamilyIds ?? [])
                canShare = state.canShare == true
            }
        } catch {
            canShare = false
        }
        audienceLoaded = true
    }

    private func saveAudience(kind: String, id: Int64) async throws {
        guard audienceLoaded, canShare else { return }
        guard ["ANNIVERSARY", "REMINDER", "TASK"].contains(kind) else { return }
        if !isEdit && selectedFamilyIds.isEmpty { return }
        let type = kind == "ANNIVERSARY" ? "anniversary" : "reminder"
        let result: ScheduleAudienceSaveResult = try await env.api.put(
            "/\(type)/\(id)/audience",
            body: ScheduleAudiencePayload(targetFamilyIds: Array(selectedFamilyIds).sorted())
        )
        if result.targetCount == 0 && !selectedFamilyIds.isEmpty {
            showNotice("还没有勾选具体家庭，保存后仍然只有自家人能看到")
        }
    }

    // MARK: - 保存

    private func save() async {
        guard !saving, pendingShare == nil, !missingRecord else { return }
        let k = kind
        let lunarFull = lunar && showLunarYear
        let titleTrimmed = form.title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !titleTrimmed.isEmpty else { showNotice("请填写标题"); return }
        if lunar && (monthlyDayOnly ? form.day < 1 : (form.month < 1 || form.day < 1)) {
            showNotice("请选择农历月份与日期"); return
        }
        if form.remind != "NONE" && form.time.isEmpty { showNotice("请选择提醒时刻"); return }
        if form.content.count > 500 { showNotice("内容不能超过 500 个字"); return }

        var resolvedDate = ScheduleLogic.isDateString(form.date) ? form.date : ""
        if lunarFull {
            guard let date = await convertLunarToSolar() else { return }
            guard ScheduleLogic.isDateString(date) else { showNotice("该日期不存在，请重新选择"); return }
            resolvedDate = date
            form.date = date
        }
        if !yearly && !monthlyDayOnly && form.repeatType != "NONE" && resolvedDate.isEmpty {
            showNotice("请选择日期"); return
        }
        if (k == "REMINDER" || k == "TASK") && !yearly && !monthlyDayOnly && resolvedDate.isEmpty {
            showNotice("请选择日期"); return
        }
        if isEdit && !form.initialDate.isEmpty && resolvedDate.isEmpty && (k == "PLAN" || k == "ITEM") {
            showNotice("编辑时不能清空日期，请选择新的日期"); return
        }
        let solarAnchor = k == "TASK" && yearly && !lunar ? anchorSolar() : ""
        let solarMonthlyAnchor = k == "TASK" && monthly && !lunar ? anchorSolarMonthly() : ""
        if k == "TASK" && ((yearly && !lunar && solarAnchor.isEmpty) || (monthly && !lunar && solarMonthlyAnchor.isEmpty)) {
            showNotice("该日期不存在，请重新选择"); return
        }

        saving = true
        defer { saving = false }
        do {
            let saved: ScheduleSavedRef
            if k == "PLAN" || k == "ITEM" {
                let withDate = k == "ITEM"
                let payload = PlanRequest(
                    title: titleTrimmed,
                    description: form.content,
                    targetDate: withDate && !resolvedDate.isEmpty ? resolvedDate : nil,
                    calendar: withDate && lunar ? "lunar" : "solar",
                    status: nil,
                    remindTime: nil,
                    lunarMonth: withDate && lunar ? form.month : nil,
                    lunarDay: withDate && lunar ? form.day : nil,
                    isLeap: withDate && lunar ? (monthlyDayOnly ? 0 : form.isLeap) : 0
                )
                if let id = target.itemId {
                    try await env.api.putVoid("/plan/\(id)", body: payload)
                    saved = ScheduleSavedRef(kind: k, id: id)
                } else {
                    let created: ScheduleSavedRecord = try await env.api.post("/plan", body: payload)
                    saved = ScheduleSavedRef(kind: k, id: created.id)
                }
            } else if k == "REMINDER" || k == "TASK" {
                let remindDate: String
                if yearly && !lunar {
                    remindDate = solarAnchor
                } else if monthly && !lunar {
                    remindDate = solarMonthlyAnchor
                } else if (yearly && lunar) || (lunar && monthly) {
                    remindDate = !form.initialDate.isEmpty ? form.initialDate : ScheduleLogic.todayString()
                } else {
                    remindDate = resolvedDate
                }
                let channels = normalizedChannels(form.notifyChannels)
                let payload = ReminderRequest(
                    title: titleTrimmed,
                    content: form.content,
                    remindDate: remindDate,
                    remindTime: "\(form.time):00",
                    repeatType: k == "REMINDER" ? "ONCE" : form.repeatType,
                    calendar: lunar ? "lunar" : "solar",
                    lunarMonth: lunar && !monthly ? form.month : nil,
                    lunarDay: lunar ? form.day : nil,
                    isLeap: lunar && !monthly ? form.isLeap : 0,
                    notifyChannels: channels
                )
                if let id = target.itemId {
                    try await env.api.putVoid("/reminder/\(id)", body: payload)
                    saved = ScheduleSavedRef(kind: k, id: id)
                } else {
                    let created: ScheduleSavedRecord = try await env.api.post("/reminder", body: payload)
                    saved = ScheduleSavedRef(kind: k, id: created.id)
                }
                Self.saveLastChannels(form.notifyChannels)
            } else {
                let payload = AnniversaryRequest(
                    name: titleTrimmed,
                    calendar: form.calendar,
                    month: max(1, form.month),
                    day: max(1, form.day),
                    isLeap: lunar && !monthly ? form.isLeap : 0,
                    memberIds: Array(form.memberIds).sorted(),
                    recurring: monthly ? 0 : 1,
                    repeatType: form.repeatType,
                    remindDaysBefore: form.remind == ScheduleRemind.advance ? form.advanceDays : 0,
                    remindTime: form.remind == ScheduleRemind.advance ? form.time : nil
                )
                if let id = target.itemId {
                    try await env.api.putVoid("/anniversary/\(id)", body: payload)
                    saved = ScheduleSavedRef(kind: k, id: id)
                } else {
                    let created: ScheduleSavedRecord = try await env.api.post("/anniversary", body: payload)
                    saved = ScheduleSavedRef(kind: k, id: created.id)
                }
            }
            await handleSavedRecord(saved, wasPending: false)
        } catch {
            showNotice(apiMessage(error))
        }
    }

    private func retryAudience(_ pending: ScheduleSavedRef) async {
        guard !saving else { return }
        saving = true
        defer { saving = false }
        await handleSavedRecord(pending, wasPending: true)
    }

    private func handleSavedRecord(_ saved: ScheduleSavedRef, wasPending: Bool) async {
        do {
            try await saveAudience(kind: saved.kind, id: saved.id)
        } catch {
            if !wasPending { await onSaved() }
            if pendingShare == nil { pendingShare = saved }
            return
        }
        pendingShare = nil
        await onSaved()
        if env.layout.isMobileLayout {
            env.showMobileToast("保存成功", style: .success)
        }
        dismiss()
    }

    private func anchorSolar() -> String {
        let today = ScheduleLogic.todayString()
        let baseYear = Int(today.prefix(4)) ?? 2026
        for offset in 0...8 {
            let candidate = ScheduleLogic.ymd(baseYear + offset, form.month, form.day)
            if ScheduleLogic.isDateString(candidate) && candidate >= today { return candidate }
        }
        return ""
    }

    private func anchorSolarMonthly() -> String {
        let today = ScheduleLogic.todayString()
        let baseYear = Int(today.prefix(4)) ?? 2026
        let baseMonth = Int(today.dropFirst(5).prefix(2)) ?? 1
        for offset in 0..<13 {
            let monthIndex = baseMonth - 1 + offset
            let month = monthIndex % 12 + 1
            let year = baseYear + monthIndex / 12
            let maxValue = ScheduleLogic.daysInMonth(year: year, month: month)
            if form.day > maxValue { continue }
            let candidate = ScheduleLogic.ymd(year, month, form.day)
            if candidate >= today { return candidate }
        }
        return ""
    }

    private func normalizedChannels(_ set: Set<String>) -> [String] {
        ["EMAIL", "APP"].filter { set.contains($0) }
    }

    private func repeatText(_ raw: String) -> String {
        if lunar && raw == "MONTHLY" { return "农历每月" }
        if lunar && raw == "YEARLY" { return "农历每年" }
        switch raw {
        case "DAILY": return "每天"
        case "WEEKLY": return "每周"
        case "MONTHLY": return "每月"
        case "YEARLY": return "每年"
        default: return "不重复"
        }
    }

    private func remindText(_ raw: String) -> String {
        switch raw {
        case "ON_TIME": return "当天提醒"
        case "ADVANCE": return "提前提醒"
        default: return "不提醒"
        }
    }

    // MARK: - 初始表单

    private static let channelsKey = "ihomy.schedule.notifyChannels.v1"

    private static func loadLastChannels() -> Set<String> {
        let saved = UserDefaults.standard.stringArray(forKey: channelsKey) ?? []
        return Set(saved.filter { $0 == "EMAIL" || $0 == "APP" })
    }

    private static func saveLastChannels(_ channels: Set<String>) {
        let ordered = ["EMAIL", "APP"].filter { channels.contains($0) }
        UserDefaults.standard.set(ordered, forKey: channelsKey)
    }

    private static func makeInitialForm(target: ScheduleEditorTarget, bundle: ScheduleRecordBundle, preset: String?) -> ScheduleDialogForm {
        let today = ScheduleLogic.todayString()
        let defaultDate: String = {
            if let date = target.date, ScheduleLogic.isDateString(date) { return date }
            return today
        }()
        let todayParts = today.split(separator: "-").compactMap { Int($0) }
        let todayYear = todayParts.count > 0 ? todayParts[0] : 2026
        let todayMonth = todayParts.count > 1 ? todayParts[1] : 1
        let todayDay = todayParts.count > 2 ? todayParts[2] : 1

        var form = ScheduleDialogForm(
            title: "",
            content: "",
            date: defaultDate,
            withDate: target.kind != "PLAN",
            repeatType: "NONE",
            remind: ScheduleRemind.none,
            time: "08:00",
            advanceDays: 3,
            calendar: "solar",
            lunarYear: todayYear,
            month: todayMonth,
            day: todayDay,
            isLeap: 0,
            memberIds: [],
            notifyChannels: loadLastChannels(),
            planRemindTime: "",
            initialDate: ""
        )
        guard target.itemId != nil else {
            if let preset {
                if preset == "REMINDER" {
                    form.remind = ScheduleRemind.onTime
                } else if preset == "ANNIVERSARY" {
                    form.repeatType = "YEARLY"
                }
            }
            return form
        }

        if target.kind == "ANNIVERSARY", let record = bundle.anniversary {
            form.title = record.name
            let repeatValue = record.recurring ?? record.repeatType
            form.repeatType = repeatValue == "MONTHLY" ? "MONTHLY" : "YEARLY"
            form.calendar = record.calendar == "lunar" ? "lunar" : "solar"
            form.month = max(1, record.month)
            form.day = max(1, record.day)
            form.isLeap = record.isLeap ?? 0
            let days = record.remindDaysBefore ?? 0
            form.remind = days > 0 ? ScheduleRemind.advance : ScheduleRemind.none
            form.advanceDays = days > 0 ? days : 3
            if let rawTime = record.remindTime, !rawTime.isEmpty { form.time = String(rawTime.prefix(5)) }
            form.memberIds = Set(record.memberIds ?? [])
            form.withDate = true
            form.date = today
            form.notifyChannels = []
            return form
        }

        if target.kind == "REMINDER" || target.kind == "TASK", let record = bundle.reminder {
            let recurring = !(record.repeatType ?? "").isEmpty && record.repeatType != "ONCE"
            let isYearly = record.repeatType == "YEARLY"
            let isMonthly = record.repeatType == "MONTHLY"
            let isLunar = record.calendar == "lunar"
            form.title = record.title
            form.content = record.content ?? ""
            form.date = record.remindDate
            form.initialDate = record.remindDate
            form.withDate = !record.remindDate.isEmpty
            form.repeatType = recurring ? (record.repeatType ?? "NONE") : "NONE"
            form.remind = ScheduleRemind.onTime
            form.notifyChannels = Set((record.notifyChannels ?? []).filter { $0 == "EMAIL" || $0 == "APP" })
            if let rawTime = record.remindTime, !rawTime.isEmpty { form.time = String(rawTime.prefix(5)) }
            form.calendar = isLunar ? "lunar" : "solar"
            if isLunar {
                form.month = record.lunarMonth ?? todayMonth
                form.day = record.lunarDay ?? todayDay
            } else if (isYearly || isMonthly) && !record.remindDate.isEmpty {
                form.month = max(1, ScheduleLogic.monthOf(record.remindDate))
                form.day = max(1, ScheduleLogic.dayOfMonth(record.remindDate))
            }
            form.isLeap = record.isLeap ?? 0
            return form
        }

        if target.kind == "PLAN", let record = bundle.plan {
            form.title = record.title
            form.content = record.description ?? ""
            form.date = record.targetDate ?? ""
            form.initialDate = record.targetDate ?? ""
            form.withDate = !(record.targetDate ?? "").isEmpty
            form.calendar = record.calendar == "lunar" ? "lunar" : "solar"
            form.month = record.lunarMonth ?? todayMonth
            form.day = record.lunarDay ?? todayDay
            form.isLeap = record.isLeap ?? 0
            form.repeatType = "NONE"
            form.remind = ScheduleRemind.none
            if let rawTime = record.remindTime, !rawTime.isEmpty { form.planRemindTime = String(rawTime.prefix(5)) }
            form.notifyChannels = []
            return form
        }

        return form
    }
}

// MARK: - 文件私有类型

private struct ScheduleDialogForm {
    var title: String
    var content: String
    var date: String
    var withDate: Bool
    var repeatType: String
    var remind: String
    var time: String
    var advanceDays: Int
    var calendar: String
    var lunarYear: Int
    var month: Int
    var day: Int
    var isLeap: Int
    var memberIds: Set<Int64>
    var notifyChannels: Set<String>
    var planRemindTime: String
    var initialDate: String
}

private struct ScheduleSavedRef: Hashable {
    let kind: String
    let id: Int64
}

private struct ScheduleSavedRecord: Decodable {
    let id: Int64
}

private struct ScheduleAudienceSaveResult: Decodable {
    let targetCount: Int?
}
