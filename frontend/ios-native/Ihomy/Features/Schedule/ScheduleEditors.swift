import SwiftUI

// MARK: - 提醒编辑

struct ReminderEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let existing: ReminderItem?
    let onSaved: () -> Void

    @State private var title: String
    @State private var content: String
    @State private var date: Date
    @State private var time: Date
    @State private var repeatType: String
    @State private var emailEnabled: Bool
    @State private var appEnabled: Bool
    @State private var saving = false
    @State private var errorText: String?

    init(existing: ReminderItem? = nil, onSaved: @escaping () -> Void) {
        self.existing = existing
        self.onSaved = onSaved
        _title = State(initialValue: existing?.title ?? "")
        _content = State(initialValue: existing?.content ?? "")
        _date = State(initialValue: existing.flatMap { IhomyDate.date($0.remindDate) } ?? Date())
        _time = State(initialValue: Date.fromClock(existing?.remindTime ?? "09:00"))
        _repeatType = State(initialValue: existing?.repeatType ?? "ONCE")
        let channels = existing?.notifyChannels ?? []
        _emailEnabled = State(initialValue: existing != nil && channels.contains("EMAIL"))
        _appEnabled = State(initialValue: existing == nil ? true : channels.contains("APP"))
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("内容") {
                    TextField("提醒标题", text: $title)
                    TextField("备注(可选)", text: $content, axis: .vertical)
                }
                .listRowBackground(palette.card)

                Section("时间") {
                    DatePicker("日期", selection: $date, displayedComponents: .date)
                    DatePicker("时间", selection: $time, displayedComponents: .hourAndMinute)
                    Picker("重复", selection: $repeatType) {
                        ForEach(RepeatType.createOrder, id: \.self) { type in
                            Text(RepeatType.label(type)).tag(type)
                        }
                    }
                }
                .listRowBackground(palette.card)

                Section("提醒方式") {
                    Toggle("应用内提醒", isOn: $appEnabled)
                        .tint(palette.brand)
                    Toggle("邮件提醒", isOn: $emailEnabled)
                        .tint(palette.brand)
                }
                .listRowBackground(palette.card)
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(existing == nil ? "新建提醒" : "编辑提醒")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving || title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .alert("保存失败", isPresented: Binding(get: { errorText != nil }, set: { if !$0 { errorText = nil } })) {
                Button("好", role: .cancel) {}
            } message: {
                Text(errorText ?? "")
            }
        }
    }

    private func save() async {
        saving = true
        defer { saving = false }
        var channels: [String] = []
        if emailEnabled { channels.append("EMAIL") }
        if appEnabled { channels.append("APP") }
        let request = ReminderRequest(
            title: title.trimmingCharacters(in: .whitespacesAndNewlines),
            content: content,
            remindDate: date.isoDay,
            remindTime: time.clockText,
            repeatType: repeatType,
            calendar: "solar",
            lunarMonth: nil,
            lunarDay: nil,
            isLeap: nil,
            notifyChannels: channels
        )
        do {
            if let existing {
                try await env.api.putVoid("/reminder/\(existing.id)", body: request)
            } else {
                try await env.api.postVoid("/reminder", body: request)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

// MARK: - 计划编辑

struct PlanEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let existing: PlanItem?
    let onSaved: () -> Void

    @State private var title: String
    @State private var detail: String
    @State private var hasTargetDate: Bool
    @State private var targetDate: Date
    @State private var hasReminder: Bool
    @State private var remindTime: Date
    @State private var saving = false
    @State private var errorText: String?

    init(existing: PlanItem? = nil, onSaved: @escaping () -> Void) {
        self.existing = existing
        self.onSaved = onSaved
        _title = State(initialValue: existing?.title ?? "")
        _detail = State(initialValue: existing?.description ?? "")
        let target = existing?.targetDate.flatMap { IhomyDate.date($0) }
        _hasTargetDate = State(initialValue: target != nil)
        _targetDate = State(initialValue: target ?? Date())
        _hasReminder = State(initialValue: existing?.remindTime != nil)
        _remindTime = State(initialValue: Date.fromClock(existing?.remindTime ?? "09:00"))
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("计划") {
                    TextField("计划标题", text: $title)
                    TextField("描述(可选)", text: $detail, axis: .vertical)
                }
                .listRowBackground(palette.card)

                Section("目标日期") {
                    Toggle("设置目标日期", isOn: $hasTargetDate)
                        .tint(palette.brand)
                    if hasTargetDate {
                        DatePicker("目标日期", selection: $targetDate, displayedComponents: .date)
                        Toggle("当天提醒", isOn: $hasReminder)
                            .tint(palette.brand)
                        if hasReminder {
                            DatePicker("提醒时间", selection: $remindTime, displayedComponents: .hourAndMinute)
                        }
                    }
                }
                .listRowBackground(palette.card)
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(existing == nil ? "新建计划" : "编辑计划")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving || title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .alert("保存失败", isPresented: Binding(get: { errorText != nil }, set: { if !$0 { errorText = nil } })) {
                Button("好", role: .cancel) {}
            } message: {
                Text(errorText ?? "")
            }
        }
    }

    private func save() async {
        saving = true
        defer { saving = false }
        let request = PlanRequest(
            title: title.trimmingCharacters(in: .whitespacesAndNewlines),
            description: detail,
            targetDate: hasTargetDate ? targetDate.isoDay : nil,
            calendar: "solar",
            status: nil,
            remindTime: (hasTargetDate && hasReminder) ? remindTime.clockText : nil
        )
        do {
            if let existing {
                try await env.api.putVoid("/plan/\(existing.id)", body: request)
            } else {
                try await env.api.postVoid("/plan", body: request)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

// MARK: - 纪念日编辑

struct AnniversaryEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let existing: AnniversaryItem?
    let onSaved: () -> Void

    @State private var name: String
    @State private var isLunar: Bool
    @State private var month: Int
    @State private var day: Int
    @State private var isLeap: Bool
    @State private var repeatType: String
    @State private var remindEnabled: Bool
    @State private var remindDays: Int
    @State private var remindTime: Date
    @State private var saving = false
    @State private var errorText: String?

    init(existing: AnniversaryItem? = nil, onSaved: @escaping () -> Void) {
        self.existing = existing
        self.onSaved = onSaved
        _name = State(initialValue: existing?.name ?? "")
        _isLunar = State(initialValue: existing?.calendar == "lunar")
        _month = State(initialValue: existing?.month ?? Calendar.current.component(.month, from: Date()))
        _day = State(initialValue: existing?.day ?? 1)
        _isLeap = State(initialValue: existing?.isLeap == 1)
        _repeatType = State(initialValue: existing?.recurring ?? "YEARLY")
        _remindEnabled = State(initialValue: (existing?.remindDaysBefore ?? 0) > 0)
        _remindDays = State(initialValue: max(1, existing?.remindDaysBefore ?? 1))
        _remindTime = State(initialValue: Date.fromClock(existing?.remindTime ?? "08:00"))
    }

    private var dayRange: ClosedRange<Int> {
        isLunar ? 1...30 : 1...31
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("纪念日") {
                    TextField("名称", text: $name)
                    Picker("历法", selection: $isLunar) {
                        Text("公历").tag(false)
                        Text("农历").tag(true)
                    }
                    .pickerStyle(.segmented)
                    Picker("月份", selection: $month) {
                        ForEach(1...12, id: \.self) { value in
                            Text("\(value)月").tag(value)
                        }
                    }
                    Picker("日期", selection: $day) {
                        ForEach(dayRange, id: \.self) { value in
                            Text("\(value)日").tag(value)
                        }
                    }
                    if isLunar && repeatType != "MONTHLY" {
                        Toggle("闰月", isOn: $isLeap)
                            .tint(palette.brand)
                    }
                }
                .listRowBackground(palette.card)

                Section("重复与提醒") {
                    Picker("重复", selection: $repeatType) {
                        Text("每年").tag("YEARLY")
                        Text("每月").tag("MONTHLY")
                        Text("仅一次").tag("ONCE")
                    }
                    Toggle("提前提醒", isOn: $remindEnabled)
                        .tint(palette.brand)
                    if remindEnabled {
                        Stepper("提前 \(remindDays) 天", value: $remindDays, in: 1...30)
                        DatePicker("提醒时间", selection: $remindTime, displayedComponents: .hourAndMinute)
                    }
                }
                .listRowBackground(palette.card)
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle(existing == nil ? "新建纪念日" : "编辑纪念日")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving || name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .alert("保存失败", isPresented: Binding(get: { errorText != nil }, set: { if !$0 { errorText = nil } })) {
                Button("好", role: .cancel) {}
            } message: {
                Text(errorText ?? "")
            }
        }
    }

    private func save() async {
        saving = true
        defer { saving = false }
        let request = AnniversaryRequest(
            name: name.trimmingCharacters(in: .whitespacesAndNewlines),
            calendar: isLunar ? "lunar" : "solar",
            month: month,
            day: min(day, dayRange.upperBound),
            isLeap: (isLunar && repeatType != "MONTHLY" && isLeap) ? 1 : 0,
            memberIds: nil,
            repeatType: repeatType,
            remindDaysBefore: remindEnabled ? remindDays : 0,
            remindTime: remindEnabled ? remindTime.clockText : nil
        )
        do {
            if let existing {
                try await env.api.putVoid("/anniversary/\(existing.id)", body: request)
            } else {
                try await env.api.postVoid("/anniversary", body: request)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

// MARK: - 家庭任务编辑

struct TaskEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let onSaved: () -> Void

    @State private var title = ""
    @State private var detail = ""
    @State private var rewardType = "NONE"
    @State private var rewardPoints = ""
    @State private var rewardItem = ""
    @State private var saving = false
    @State private var errorText: String?

    init(onSaved: @escaping () -> Void) {
        self.onSaved = onSaved
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("任务") {
                    TextField("任务标题", text: $title)
                    TextField("说明(可选)", text: $detail, axis: .vertical)
                }
                .listRowBackground(palette.card)

                Section("奖励") {
                    Picker("奖励类型", selection: $rewardType) {
                        Text("无奖励").tag("NONE")
                        Text("积分").tag("POINTS")
                        Text("物品").tag("ITEM")
                    }
                    if rewardType == "POINTS" {
                        TextField("积分数量", text: $rewardPoints)
                            .keyboardType(.numberPad)
                    } else if rewardType == "ITEM" {
                        TextField("奖励物品", text: $rewardItem)
                    }
                }
                .listRowBackground(palette.card)
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("新建家庭任务")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving || title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .alert("保存失败", isPresented: Binding(get: { errorText != nil }, set: { if !$0 { errorText = nil } })) {
                Button("好", role: .cancel) {}
            } message: {
                Text(errorText ?? "")
            }
        }
    }

    private func save() async {
        saving = true
        defer { saving = false }
        let request = TaskRequest(
            title: title.trimmingCharacters(in: .whitespacesAndNewlines),
            description: detail,
            rewardType: rewardType,
            rewardPoints: rewardType == "POINTS" ? (Int(rewardPoints) ?? 0) : 0,
            rewardItem: rewardType == "ITEM" ? rewardItem : nil
        )
        do {
            try await env.api.postVoid("/task", body: request)
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

// MARK: - 记一笔

struct RecordEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let onSaved: () -> Void

    @State private var itemName = ""
    @State private var itemKey = ""
    @State private var saving = false
    @State private var errorText: String?

    private let presets = ["喂奶", "换尿布", "喝水", "吃药", "运动", "阅读", "冥想"]

    init(onSaved: @escaping () -> Void) {
        self.onSaved = onSaved
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("快速选择") {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 72), spacing: 8)], spacing: 8) {
                        ForEach(presets, id: \.self) { preset in
                            Button(preset) {
                                itemName = preset
                                itemKey = preset
                            }
                            .font(.footnote.weight(.medium))
                            .foregroundStyle(palette.brand)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 7)
                            .frame(maxWidth: .infinity)
                            .background(palette.brand.opacity(0.12), in: Capsule())
                            .buttonStyle(.plain)
                        }
                    }
                }
                .listRowBackground(palette.card)

                Section("记录内容") {
                    TextField("名称(如: 喂奶)", text: $itemName)
                    TextField("标识(可选,默认同名称)", text: $itemKey)
                }
                .listRowBackground(palette.card)
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("记一笔")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving || itemName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .alert("保存失败", isPresented: Binding(get: { errorText != nil }, set: { if !$0 { errorText = nil } })) {
                Button("好", role: .cancel) {}
            } message: {
                Text(errorText ?? "")
            }
        }
    }

    private func save() async {
        saving = true
        defer { saving = false }
        let name = itemName.trimmingCharacters(in: .whitespacesAndNewlines)
        let key = itemKey.trimmingCharacters(in: .whitespacesAndNewlines)
        let body = ScheduleRecordRequest(itemKey: key.isEmpty ? name : key, itemName: name)
        do {
            let _: EmptyData = try await env.api.post("/schedule/record", body: body)
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
