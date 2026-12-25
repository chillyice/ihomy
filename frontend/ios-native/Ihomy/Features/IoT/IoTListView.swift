import SwiftUI
import Charts

struct IoTDevice: Decodable, Identifiable {
    let id: Int64
    let entityId: String?
    let name: String?
    let domain: String?
    let deviceClass: String?
    let unit: String?
    let room: String?
    let state: String?
    let enabled: Bool?
    let visibility: String?
    let controllable: Bool?
    let lastSeenAt: String?

    var isOn: Bool {
        let value = (state ?? "").lowercased()
        return ["on", "open", "unlocked", "playing", "heat", "cool", "auto", "true"].contains(value)
    }

    var stateText: String {
        let value = state ?? "未知"
        if value == "on" { return "开启" }
        if value == "off" { return "关闭" }
        if value == "unavailable" { return "离线" }
        if value == "unknown" { return "未知" }
        return value
    }
}

struct IoTConfigView: Decodable {
    let configured: Bool?
    let baseUrl: String?
    let hasToken: Bool?
    let enabled: Bool?
    let lastSyncAt: String?
    let lastError: String?
    let deviceCount: Int?
}

struct IoTConfigRequest: Encodable {
    var baseUrl: String?
    var token: String?
    var enabled: Bool?
}

struct IoTControlRequest: Encodable {
    let entityId: String
    let service: String
}

struct IoTDeviceUpdateRequest: Encodable {
    let name: String?
    let room: String?
    let enabled: Bool?
    let visibility: String?
}

struct IoTHistoryPoint: Decodable, Identifiable {
    let t: Double
    let v: String?
    var id: Double { t }
    var numeric: Double? { Double(v ?? "") }
}

/// 智能家居:设备控制、历史曲线与(有 storage:manage 权限时的)连接配置。
struct IoTListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var devices: [IoTDevice] = []
    @State private var config: IoTConfigView?
    @State private var loading = false
    @State private var errorText: String?
    @State private var infoMessage: String?
    @State private var busyEntity: String?
    @State private var historyDevice: IoTDevice?
    @State private var historyPoints: [IoTHistoryPoint] = []
    @State private var historyLoading = false
    @State private var editing: IoTDevice?
    @State private var showConfig = false

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && devices.isEmpty {
                    LoadingBlock()
                } else if devices.isEmpty && errorText == nil {
                    CardBox(padding: 12) {
                        EmptyStateView(icon: "house.and.flag", title: "还没有设备", message: "在「连接配置」里填写 Home Assistant 地址与令牌,同步后即可在这里控制设备。")
                    }
                } else {
                    ForEach(devices) { device in
                        deviceCard(device, palette: palette)
                    }
                }
                if config != nil {
                    CardBox(padding: 14) {
                        VStack(alignment: .leading, spacing: 8) {
                            SectionTitle(title: "Home Assistant 连接")
                            Text(configSummary())
                                .font(.caption)
                                .foregroundStyle(palette.textSecondary)
                            Button("连接配置") { showConfig = true }
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(palette.brand)
                        }
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("智能家居")
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .refreshable { await load() }
        .sheet(item: $historyDevice) { device in
            IoTHistorySheet(device: device)
        }
        .sheet(item: $editing) { device in
            IoTDeviceEditorView(device: device) { Task { await load() } }
        }
        .sheet(isPresented: $showConfig) {
            IoTConfigSheet { Task { await load() } }
        }
        .alert("提示", isPresented: Binding(get: { infoMessage != nil }, set: { if !$0 { infoMessage = nil } })) {
            Button("好", role: .cancel) {}
        } message: {
            Text(infoMessage ?? "")
        }
    }

    private func deviceCard(_ device: IoTDevice, palette: ThemePalette) -> some View {
        CardBox(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .top, spacing: 8) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(device.name ?? device.entityId ?? "设备")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(palette.text)
                        Text([device.room, device.entityId].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · "))
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                    }
                    Spacer(minLength: 4)
                    TagChip(text: (device.stateText) + (device.unit.map { " \($0)" } ?? ""), tint: device.isOn ? palette.green : palette.textSecondary)
                }
                HStack(spacing: 10) {
                    if device.controllable == true, let entityId = device.entityId {
                        controlButtons(device, entityId: entityId, palette: palette)
                    }
                    Spacer(minLength: 0)
                    Button {
                        editing = device
                    } label: {
                        Image(systemName: "square.and.pencil")
                            .foregroundStyle(palette.brand)
                    }
                    .accessibilityLabel("编辑设备")
                }
            }
        }
        .contextMenu {
            Button {
                historyDevice = device
            } label: {
                Label("历史曲线", systemImage: "chart.xyaxis.line")
            }
            Button {
                editing = device
            } label: {
                Label("编辑设备", systemImage: "square.and.pencil")
            }
        }
    }

    @ViewBuilder
    private func controlButtons(_ device: IoTDevice, entityId: String, palette: ThemePalette) -> some View {
        let domain = device.domain ?? String(entityId.split(separator: ".").first ?? "")
        switch domain {
        case "cover":
            actionButton(device.isOn ? "关闭" : "打开", entityId: entityId, service: device.isOn ? "close_cover" : "open_cover", palette: palette)
        case "lock":
            actionButton(device.state == "unlocked" ? "上锁" : "解锁", entityId: entityId, service: device.state == "unlocked" ? "lock" : "unlock", palette: palette)
        case "media_player":
            actionButton(device.state == "playing" ? "暂停" : "播放", entityId: entityId, service: device.state == "playing" ? "media_pause" : "media_play", palette: palette)
        default:
            actionButton(device.isOn ? "关闭" : "开启", entityId: entityId, service: device.isOn ? "turn_off" : "turn_on", palette: palette)
        }
    }

    private func actionButton(_ title: String, entityId: String, service: String, palette: ThemePalette) -> some View {
        Button {
            Task { await control(entityId: entityId, service: service) }
        } label: {
            HStack(spacing: 6) {
                if busyEntity == entityId {
                    ProgressView()
                        .controlSize(.mini)
                } else {
                    Image(systemName: "power")
                        .font(.caption)
                }
                Text(title)
                    .font(.footnote.weight(.semibold))
            }
            .foregroundStyle(palette.brandText)
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .background(palette.brand, in: Capsule())
        }
        .buttonStyle(.plain)
        .disabled(busyEntity == entityId)
    }

    private func configSummary() -> String {
        guard let config else { return "未配置" }
        if config.configured != true { return "尚未配置 Home Assistant" }
        return "\(config.baseUrl ?? "—") · \(config.deviceCount ?? 0) 台设备 · \(config.enabled == true ? "已启用" : "已停用")"
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            devices = try await env.api.get("/iot/devices")
        } catch {
            errorText = apiMessage(error)
        }
        config = try? await env.api.get("/iot/config")
    }

    private func control(entityId: String, service: String) async {
        busyEntity = entityId
        defer { busyEntity = nil }
        do {
            let updated: IoTDevice = try await env.api.post("/iot/control", body: IoTControlRequest(entityId: entityId, service: service))
            if let index = devices.firstIndex(where: { $0.entityId == entityId }) {
                devices[index] = updated
            }
        } catch {
            errorText = apiMessage(error)
        }
    }
}

struct IoTHistorySheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let device: IoTDevice

    @State private var points: [IoTHistoryPoint] = []
    @State private var loading = false
    @State private var errorText: String?

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    if let errorText {
                        ErrorBanner(message: errorText) { Task { await load() } }
                    }
                    if loading && points.isEmpty {
                        LoadingBlock()
                    } else {
                        let numeric = points.filter { $0.numeric != nil }
                        if numeric.isEmpty {
                            EmptyStateView(icon: "chart.xyaxis.line", title: "暂无历史数据", message: "近 24 小时没有数值记录。")
                        } else {
                            CardBox(padding: 14) {
                                Chart(numeric) { point in
                                    LineMark(
                                        x: .value("时间", Date(timeIntervalSince1970: point.t / 1000)),
                                        y: .value("数值", point.numeric ?? 0)
                                    )
                                    .foregroundStyle(palette.brand)
                                }
                                .frame(height: 220)
                            }
                            CardBox(padding: 14) {
                                VStack(alignment: .leading, spacing: 6) {
                                    SectionTitle(title: "数据点", trailing: "\(numeric.count) 条")
                                    ForEach(numeric.suffix(20).reversed()) { point in
                                        HStack {
                                            Text(IhomyFormat.dateTime(dateString(point.t)))
                                                .font(.caption2)
                                                .foregroundStyle(palette.textSecondary)
                                            Spacer()
                                            Text("\(point.v ?? "")\(device.unit ?? "")")
                                                .font(.caption.monospacedDigit())
                                                .foregroundStyle(palette.text)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                .ihomyCardList()
            }
            .ihomyPageBackground(palette)
            .navigationTitle(device.name ?? "历史曲线")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { dismiss() }
                }
            }
            .task { await load() }
        }
    }

    private func dateString(_ millis: Double) -> String {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let date = Date(timeIntervalSince1970: millis / 1000)
        let output = DateFormatter()
        output.dateFormat = "yyyy-MM-dd'T'HH:mm:ss"
        output.locale = Locale(identifier: "en_US_POSIX")
        return output.string(from: date)
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            points = try await env.api.get("/iot/history", query: [
                URLQueryItem(name: "deviceId", value: "\(device.id)"),
                URLQueryItem(name: "hours", value: "24")
            ])
        } catch {
            errorText = apiMessage(error)
        }
    }
}

struct IoTDeviceEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let device: IoTDevice
    var onSaved: () -> Void

    @State private var name = ""
    @State private var room = ""
    @State private var enabled = true
    @State private var visibility = "FAMILY"
    @State private var saving = false
    @State private var errorText: String?

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("设备") {
                    TextField("名称", text: $name)
                    TextField("房间", text: $room)
                    Toggle("启用同步", isOn: $enabled)
                    Picker("可见范围", selection: $visibility) {
                        Text("家庭").tag("FAMILY")
                        Text("仅自己").tag("PRIVATE")
                    }
                }
                .listRowBackground(palette.card)
                if let errorText {
                    Section {
                        Text(errorText).font(.footnote).foregroundStyle(palette.danger)
                    }
                    .listRowBackground(palette.card)
                }
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("编辑设备")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving)
                }
            }
            .onAppear {
                name = device.name ?? ""
                room = device.room ?? ""
                enabled = device.enabled ?? true
                visibility = device.visibility ?? "FAMILY"
            }
        }
    }

    private func save() async {
        saving = true
        errorText = nil
        defer { saving = false }
        let request = IoTDeviceUpdateRequest(
            name: name.trimmingCharacters(in: .whitespacesAndNewlines),
            room: room.trimmingCharacters(in: .whitespacesAndNewlines),
            enabled: enabled,
            visibility: visibility
        )
        do {
            let _: IoTDevice = try await env.api.put("/iot/devices/\(device.id)", body: request)
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

struct IoTConfigSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    var onSaved: () -> Void

    @State private var baseUrl = ""
    @State private var token = ""
    @State private var enabled = true
    @State private var current: IoTConfigView?
    @State private var saving = false
    @State private var testing = false
    @State private var errorText: String?
    @State private var infoMessage: String?

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            Form {
                Section("Home Assistant") {
                    TextField("地址(如 http://192.168.1.10:8123)", text: $baseUrl)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    SecureField(current?.hasToken == true ? "令牌(留空则沿用已保存)" : "长期访问令牌", text: $token)
                    Toggle("启用同步", isOn: $enabled)
                }
                .listRowBackground(palette.card)
                if let current {
                    Section("当前状态") {
                        Text("已同步 \(current.deviceCount ?? 0) 台设备")
                            .font(.footnote)
                            .foregroundStyle(palette.textSecondary)
                        if let error = current.lastError, !error.isEmpty {
                            Text("最近错误:\(error)")
                                .font(.caption)
                                .foregroundStyle(palette.danger)
                        }
                    }
                    .listRowBackground(palette.card)
                }
                if let errorText {
                    Section {
                        Text(errorText).font(.footnote).foregroundStyle(palette.danger)
                    }
                    .listRowBackground(palette.card)
                }
                Section {
                    Button {
                        Task { await test() }
                    } label: {
                        HStack {
                            Text("测试连接")
                            if testing { Spacer(); ProgressView() }
                        }
                    }
                    .disabled(testing || saving)
                    Button(role: .destructive) {
                        Task { await removeConfig() }
                    } label: {
                        Text("清除连接配置")
                    }
                    .disabled(saving)
                }
                .listRowBackground(palette.card)
            }
            .scrollContentBackground(.hidden)
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("连接配置")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { Task { await save() } }
                        .disabled(saving || baseUrl.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .task { await load() }
            .alert("提示", isPresented: Binding(get: { infoMessage != nil }, set: { if !$0 { infoMessage = nil } })) {
                Button("好", role: .cancel) {}
            } message: {
                Text(infoMessage ?? "")
            }
        }
    }

    private func load() async {
        if let config: IoTConfigView = try? await env.api.get("/iot/config") {
            current = config
            baseUrl = config.baseUrl ?? ""
            enabled = config.enabled ?? true
        }
    }

    private func save() async {
        saving = true
        errorText = nil
        defer { saving = false }
        let trimmedToken = token.trimmingCharacters(in: .whitespacesAndNewlines)
        let request = IoTConfigRequest(
            baseUrl: baseUrl.trimmingCharacters(in: .whitespacesAndNewlines),
            token: trimmedToken.isEmpty ? nil : trimmedToken,
            enabled: enabled
        )
        do {
            let _: IoTConfigView = try await env.api.put("/iot/config", body: request)
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func test() async {
        testing = true
        errorText = nil
        defer { testing = false }
        let trimmedToken = token.trimmingCharacters(in: .whitespacesAndNewlines)
        let request = IoTConfigRequest(
            baseUrl: baseUrl.trimmingCharacters(in: .whitespacesAndNewlines),
            token: trimmedToken.isEmpty ? nil : trimmedToken,
            enabled: enabled
        )
        do {
            let _: [String: JSONValue] = try await env.api.post("/iot/test", body: request)
            infoMessage = "连接成功"
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func removeConfig() async {
        saving = true
        defer { saving = false }
        do {
            try await env.api.deleteVoid("/iot/config")
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

/// 用于只关心成功与否的 JSON 响应(任意对象/值)。
enum JSONValue: Decodable {
    case string(String)
    case number(Double)
    case bool(Bool)
    case object([String: JSONValue])
    case array([JSONValue])
    case null

    init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        if container.decodeNil() {
            self = .null
        } else if let value = try? container.decode(Bool.self) {
            self = .bool(value)
        } else if let value = try? container.decode(Double.self) {
            self = .number(value)
        } else if let value = try? container.decode(String.self) {
            self = .string(value)
        } else if let value = try? container.decode([String: JSONValue].self) {
            self = .object(value)
        } else if let value = try? container.decode([JSONValue].self) {
            self = .array(value)
        } else {
            throw APIError.decoding("无法解析响应")
        }
    }
}
