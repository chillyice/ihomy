import SwiftUI

// MARK: - 智能家居模型(对应 Web views/iot/Iot.vue)

private struct IoTDevice: Decodable, Identifiable, Equatable {
    let id: Int64
    var entityId: String?
    var name: String?
    var domain: String?
    var deviceClass: String?
    var unit: String?
    var room: String?
    var state: String?
    var enabled: Bool?
    var visibility: String?
    var controllable: Bool?
    var lastSeenAt: String?
}

private struct IoTConfigView: Decodable {
    var configured: Bool?
    var baseUrl: String?
    var hasToken: Bool?
    var enabled: Bool?
    var lastSyncAt: String?
    var lastError: String?
    var deviceCount: Int?
}

private struct IoTConfigRequest: Encodable {
    var baseUrl: String?
    var token: String?
    var enabled: Bool?
}

private struct IoTControlRequest: Encodable {
    let entityId: String
    let service: String
    let data: [String: Double]?
}

private struct IoTDeviceUpdateRequest: Encodable {
    let name: String?
    let room: String?
    let enabled: Bool?
    let visibility: String?
}

private struct IoTTestRequest: Encodable {
    let baseUrl: String
    let token: String
}

private struct IoTTestResponse: Decodable {
    let ok: Bool?
    let locationName: String?
    let version: String?
    let message: String?
}

private struct IoTHistoryPoint: Decodable {
    let t: Double
    let v: JSONValue?
}

private struct IoTGroup: Identifiable {
    let room: String
    let items: [IoTDevice]
    var id: String { room }
}

// MARK: - 文案与字典(与 Web i18n iot 对齐)

private func iotDomainLabel(_ domain: String?) -> String {
    switch domain ?? "" {
    case "sensor": return "传感器"
    case "binary_sensor": return "状态"
    case "switch": return "开关"
    case "light": return "灯"
    case "climate": return "空调"
    case "cover": return "窗帘"
    case "fan": return "风扇"
    case "lock": return "门锁"
    case "humidifier": return "加湿器"
    case "number": return "数值"
    case "input_boolean": return "开关"
    case "input_number": return "数值"
    case "media_player": return "播放器"
    default: return domain ?? ""
    }
}

private func iotStateLabel(_ raw: String?) -> String {
    switch raw ?? "" {
    case "on": return "开"
    case "off": return "关"
    case "locked": return "已锁"
    case "unlocked": return "已解锁"
    case "open": return "已打开"
    case "closed": return "已关闭"
    case "opening": return "打开中"
    case "closing": return "关闭中"
    case "playing": return "播放中"
    case "paused": return "已暂停"
    case "idle": return "待机"
    default: return ""
    }
}

private func iotClimateLabel(_ raw: String?) -> String {
    switch raw ?? "" {
    case "cool": return "制冷"
    case "heat": return "制热"
    case "heat_cool": return "冷暖"
    case "dry": return "除湿"
    case "fan_only": return "送风"
    case "auto": return "自动"
    case "off": return "关闭"
    case "idle": return "待机"
    default: return ""
    }
}

private func iotStateText(_ device: IoTDevice) -> String {
    let raw = device.state ?? ""
    let first = device.domain == "climate" ? iotClimateLabel(raw) : iotStateLabel(raw)
    if !first.isEmpty { return first }
    let second = device.domain == "climate" ? iotStateLabel(raw) : iotClimateLabel(raw)
    if !second.isEmpty { return second }
    return raw
}

private func iotJsonText(_ value: JSONValue?) -> String? {
    guard let value else { return nil }
    switch value {
    case .string(let s): return s
    case .number(let n): return n == n.rounded() ? String(format: "%.0f", n) : String(n)
    case .bool(let b): return b ? "true" : "false"
    default: return nil
    }
}

func iotNumOf(_ value: String?) -> Double? {
    guard let value, !value.isEmpty else { return nil }
    if value == "on" || value == "open" || value == "unlocked" || value == "playing" { return 1 }
    if value == "off" || value == "closed" || value == "locked" || value == "paused" || value == "idle" { return 0 }
    if let number = Double(value) { return number.isFinite ? number : nil }
    let text = value.trimmingCharacters(in: .whitespacesAndNewlines)
    guard let prefix = text.range(of: #"^[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?"#, options: .regularExpression),
          let number = Double(text[prefix]), number.isFinite else { return nil }
    return number
}

private func iotFmtNum(_ value: Double) -> String {
    if value == value.rounded() { return String(format: "%.0f", value) }
    return String(format: "%.1f", value)
}

private func iotIsSwitchable(_ device: IoTDevice) -> Bool {
    let switchable = ["switch", "light", "fan", "humidifier", "input_boolean"]
    return switchable.contains(device.domain ?? "")
}

private func iotIsEditable(_ device: IoTDevice) -> Bool {
    let domain = device.domain ?? ""
    return (domain == "number" || domain == "input_number") && iotNumOf(device.state) != nil
}

private func iotFormatTime(_ raw: String?) -> String {
    IhomyFormat.dateTime(raw)
}

// MARK: - 智能家居中控

struct IoTListView: View {
    @Environment(AppEnvironment.self) private var env
    var body: some View {
        IoTDashboard().id(env.session.familyScopeKey)
    }
}

private struct IoTDashboard: View {
    @Environment(AppEnvironment.self) private var env

    @State private var devices: [IoTDevice] = []
    @State private var config: IoTConfigView?
    @State private var loading = false
    @State private var loadError: String?
    @State private var keyword = ""
    @State private var busyIds = Set<Int64>()
    @State private var loadRequest = UUID()
    @State private var historyDevice: IoTDevice?
    @State private var showManage = false
    @State private var showConfig = false
    @State private var toastText: String?
    @State private var toastStyle: MobileToastStyle = .success
    @State private var toastTask: Task<Void, Never>?

    private var palette: ThemePalette { env.theme.palette }
    private var mobile: Bool { env.layout.isMobileLayout }

    private var canManage: Bool {
        if env.session.isOwner { return true }
        return env.session.user?.permissions?.contains("storage:manage") ?? false
    }

    private var canControl: Bool {
        if env.session.isOwner { return true }
        return env.session.user?.permissions?.contains("iot:control") ?? false
    }

    private var filtered: [IoTDevice] {
        let k = keyword.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return devices.filter { d in
            d.enabled != false && (k.isEmpty || (d.name ?? "").lowercased().contains(k) ||
                (d.room ?? "").lowercased().contains(k))
        }
    }

    private var groups: [IoTGroup] {
        var order: [String] = []
        var buckets: [String: [IoTDevice]] = [:]
        for d in filtered {
            let key = d.room ?? ""
            if buckets[key] == nil {
                buckets[key] = []
                order.append(key)
            }
            buckets[key, default: []].append(d)
        }
        return order.map { IoTGroup(room: $0, items: buckets[$0] ?? []) }
    }

    var body: some View {
        ZStack {
            if palette.isWarm {
                WarmPaperBackground(palette: palette)
            } else {
                palette.background.ignoresSafeArea()
            }
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    toolbar
                    if let loadError {
                        ErrorBanner(message: loadError) {
                            Task { await load() }
                        }
                    } else if loading && devices.isEmpty {
                        LoadingBlock()
                    } else if !groups.isEmpty {
                        if canManage, let err = config?.lastError, !err.isEmpty {
                            errorBannerCard("最近一次同步出了点问题:\(err)")
                        }
                        ForEach(groups) { g in
                            groupSection(g)
                        }
                    } else if keyword.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        emptyCard
                    } else {
                        EmptyStateView(icon: "magnifyingglass", title: "搜索设备或房间", message: "没有找到匹配的设备")
                    }
                }
                .padding(.horizontal, mobile ? 10 : 24)
                .padding(.vertical, 12)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .refreshable {
                await load()
            }
        }
        .overlay(alignment: .top) {
            if let text = toastText {
                Text(text)
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.isWarm ? palette.brandText : palette.background)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 9)
                    .background(toastColor(toastStyle), in: Capsule())
                    .shadow(color: Color.black.opacity(0.16), radius: 12, y: 5)
                    .padding(.top, 8)
            }
        }
        .navigationTitle("智能家居")
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .sheet(item: $historyDevice) { device in
            IoTHistorySheet(device: device)
        }
        .sheet(isPresented: $showManage) {
            IoTManageSheet(devices: $devices, canManage: canManage, onReload: { await load() })
                .presentationDetents(mobile ? [.large] : [.large])
        }
        .sheet(isPresented: $showConfig) {
            IoTConfigSheet(initialConfig: config) { message in
                Task {
                    await load()
                    notify(message)
                }
            }
        }
        .onDisappear {
            toastTask?.cancel()
            toastTask = nil
        }
    }

    // MARK: 顶栏

    private var toolbar: some View {
        Group {
            if mobile {
                HStack(spacing: 6) {
                    searchBox
                    refreshButton(compact: true)
                    if canManage {
                        Button {
                            showManage = true
                        } label: {
                            Image(systemName: "slider.horizontal.3")
                                .font(.system(size: 14, weight: .medium))
                                .foregroundStyle(palette.textSecondary)
                                .frame(width: 34, height: 34)
                                .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("管理设备")
                        Button {
                            showConfig = true
                        } label: {
                            Image(systemName: "gearshape")
                                .font(.system(size: 14, weight: .medium))
                                .foregroundStyle(palette.brandText)
                                .frame(width: 34, height: 34)
                                .background(palette.brand, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("接入配置")
                    }
                }
            } else {
                HStack(spacing: 8) {
                    searchBox
                        .frame(width: 220)
                    Spacer(minLength: 8)
                    refreshButton(compact: false)
                    if canManage {
                        Button {
                            showManage = true
                        } label: {
                            Text("管理设备")
                        }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        Button {
                            showConfig = true
                        } label: {
                            Text("接入配置")
                        }
                        .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                    }
                }
            }
        }
    }

    private var searchBox: some View {
        HStack(spacing: 6) {
            Image(systemName: "magnifyingglass")
                .font(.system(size: 12))
                .foregroundStyle(palette.textTertiary)
            TextField("搜索设备或房间", text: $keyword)
                .font(.system(size: 13))
                .foregroundStyle(palette.text)
                .submitLabel(.search)
            if !keyword.isEmpty {
                Button {
                    keyword = ""
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textTertiary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("清空")
            }
        }
        .padding(.horizontal, 9)
        .frame(height: 34)
        .frame(maxWidth: mobile ? .infinity : nil)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
    }

    private func refreshButton(compact: Bool) -> some View {
        Button {
            Task { await load() }
        } label: {
            Group {
                if loading {
                    ProgressView().controlSize(.small).tint(palette.brand)
                } else if compact {
                    Image(systemName: "arrow.clockwise")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(palette.textSecondary)
                } else {
                    Text("刷新")
                }
            }
            .frame(width: compact ? 34 : nil, height: compact ? 34 : nil)
            .background(compact ? palette.card : Color.clear, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 9)
                    .strokeBorder(compact ? palette.border : Color.clear, lineWidth: 1)
            )
        }
        .buttonStyle(compact ? AnyLocalButtonStyle(PlainButtonStyle()) : AnyLocalButtonStyle(WarmGhostButtonStyle(palette: palette, compact: true)))
        .disabled(loading)
        .accessibilityLabel("刷新")
    }

    private func errorBannerCard(_ text: String) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "exclamationmark.triangle")
                .font(.system(size: 13))
            Text(text)
                .font(.system(size: 13))
            Spacer(minLength: 0)
        }
        .foregroundStyle(palette.warning)
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(palette.warning.opacity(0.3), lineWidth: 1))
    }

    private var emptyCard: some View {
        let configured = !devices.isEmpty || config?.configured == true
        return CardBox(padding: 24) {
            VStack(spacing: 8) {
                Text(configured ? "还没有设备" : "还没接入家里的设备")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(palette.text)
                Text(
                    configured
                        ? (devices.isEmpty ? "接入成功后设备会陆续同步过来，稍等片刻刷新看看。" :
                           (canManage ? "可以在「管理设备」中开启展示。" : "暂无可展示的设备，请联系家长。"))
                        : (canManage ? "请家长在「接入配置」里填上家里的 Home Assistant 地址和令牌,设备就会自动同步过来。" : "接入配置由家长负责,可以先问问家长。")
                )
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .multilineTextAlignment(.center)
                .lineSpacing(2)
                .frame(maxWidth: 460)
                if canManage {
                    Button {
                        showConfig = true
                    } label: {
                        Text("接入配置")
                    }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: false))
                    .padding(.top, 8)
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 26)
        }
    }

    private func groupSection(_ group: IoTGroup) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(group.room.isEmpty ? "未分组" : group.room)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.text)
                Text("\(group.items.count)")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
            LazyVGrid(
                columns: [GridItem(.adaptive(minimum: mobile ? 150 : 210), spacing: 12)],
                alignment: .leading,
                spacing: 12
            ) {
                ForEach(group.items) { device in
                    IoTCardView(
                        device: device,
                        busy: busyIds.contains(device.id) || loading,
                        canControl: canControl && device.controllable == true,
                        onControl: { service, data in
                            Task { await control(device, service: service, data: data) }
                        },
                        onHistory: {
                            historyDevice = device
                        }
                    )
                }
            }
        }
    }

    // MARK: 数据

    private func load() async {
        guard busyIds.isEmpty else { return }
        let request = UUID()
        loadRequest = request
        loading = true
        loadError = nil
        defer { if request == loadRequest { loading = false } }
        do {
            let current: [IoTDevice] = try await env.api.get("/iot/devices")
            guard !Task.isCancelled, request == loadRequest else { return }
            devices = current
        } catch {
            guard !Task.isCancelled, request == loadRequest else { return }
            devices = []
            loadError = apiMessage(error)
            return
        }
        if canManage {
            let current: IoTConfigView? = try? await env.api.get("/iot/config")
            if request == loadRequest { config = current }
        }
    }

    private func control(_ device: IoTDevice, service: String, data: [String: Double]?) async {
        guard canControl, !loading, device.enabled != false, device.controllable == true,
              let entityId = device.entityId, !entityId.isEmpty, !busyIds.contains(device.id) else { return }
        busyIds.insert(device.id)
        defer { busyIds.remove(device.id) }
        do {
            let fresh: IoTDevice = try await env.api.post(
                "/iot/control",
                body: IoTControlRequest(entityId: entityId, service: service, data: data)
            )
            if let index = devices.firstIndex(where: { $0.id == device.id }) {
                devices[index] = fresh
            } else {
                devices.append(fresh)
            }
        } catch {
            notify("操作没成功,再试一次", style: .error)
        }
    }

    // MARK: 提示

    private func toastColor(_ style: MobileToastStyle) -> Color {
        switch style {
        case .error: return palette.danger
        case .warning: return palette.warning
        case .success: return palette.isWarm ? palette.brand : palette.green
        default: return palette.isWarm ? palette.brand : palette.text
        }
    }

    private func notify(_ text: String, style: MobileToastStyle = .success) {
        if mobile {
            env.showMobileToast(text, style: style)
            return
        }
        toastTask?.cancel()
        toastStyle = style
        withAnimation(.easeOut(duration: 0.18)) { toastText = text }
        toastTask = Task {
            try? await Task.sleep(nanoseconds: 2_400_000_000)
            guard !Task.isCancelled else { return }
            if toastText == text {
                withAnimation(.easeIn(duration: 0.2)) { toastText = nil }
            }
        }
    }
}

private struct AnyLocalButtonStyle: ButtonStyle {
    private let makeBodyClosure: (Configuration) -> AnyView

    init<S: ButtonStyle>(_ style: S) {
        makeBodyClosure = { configuration in AnyView(style.makeBody(configuration: configuration)) }
    }

    func makeBody(configuration: Configuration) -> some View {
        makeBodyClosure(configuration)
    }
}

// MARK: - 设备卡片

private struct IoTCardView: View {
    @Environment(AppEnvironment.self) private var env
    let device: IoTDevice
    let busy: Bool
    let canControl: Bool
    var onControl: (String, [String: Double]?) -> Void
    var onHistory: () -> Void

    @State private var draft = ""
    @FocusState private var editing: Bool

    private var palette: ThemePalette { env.theme.palette }
    private var mobile: Bool { env.layout.isMobileLayout }

    private var valueOn: Bool {
        switch device.domain ?? "" {
        case "binary_sensor": return device.state == "on"
        case "lock": return device.state == "unlocked"
        case "media_player": return device.state == "playing"
        default: return device.state == "on"
        }
    }

    private var valueSize: CGFloat { mobile ? 22 : 26 }

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous)
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                Text(device.name ?? device.entityId ?? "设备")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                Spacer(minLength: 4)
                if device.visibility == "PRIVATE" {
                    TagChip(text: "仅家长", tint: palette.warning, wash: palette.warning.opacity(0.1))
                }
                TagChip(text: iotDomainLabel(device.domain), tint: palette.textSecondary, wash: palette.backgroundSecondary)
            }
            readingArea
            Text(device.lastSeenAt != nil ? iotFormatTime(device.lastSeenAt) : " ")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(1)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        .shadow(color: palette.isWarm ? WarmPaper.shadow(palette) : Color.clear, radius: 12, x: 0, y: 6)
        .contentShape(Rectangle())
        .onTapGesture {
            onHistory()
        }
        .onAppear {
            draft = iotNumOf(device.state).map { iotFmtNum($0) } ?? (device.state ?? "")
        }
        .onChange(of: device.state) { _, _ in
            if !editing {
                draft = iotNumOf(device.state).map { iotFmtNum($0) } ?? (device.state ?? "")
            }
        }
    }

    @ViewBuilder
    private var readingArea: some View {
        if iotIsEditable(device) {
            HStack(spacing: 8) {
                TextField("", text: $draft)
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .keyboardType(.decimalPad)
                    .textFieldStyle(.plain)
                    .multilineTextAlignment(.center)
                    .frame(width: 96, height: 30)
                    .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(palette.border, lineWidth: 1))
                    .disabled(busy || !canControl)
                    .focused($editing)
                    .onSubmit { commitDraft() }
                    .onChange(of: editing) { _, focused in
                        if !focused { commitDraft() }
                    }
                Text(device.unit ?? "")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                if busy {
                    ProgressView().controlSize(.small).tint(palette.brand)
                }
                Spacer(minLength: 0)
            }
            .frame(minHeight: 34)
            .toolbar {
                ToolbarItemGroup(placement: .keyboard) {
                    Spacer()
                    Button("完成") {
                        editing = false
                        commitDraft()
                    }
                }
            }
        } else if iotIsSwitchable(device) {
            HStack(spacing: 8) {
                Text(iotStateText(device))
                    .font(.system(size: valueSize, weight: .semibold))
                    .foregroundStyle(device.state == "on" ? palette.brand : palette.text)
                    .lineLimit(1)
                Spacer(minLength: 4)
                if canControl {
                    if busy {
                        ProgressView().controlSize(.small).tint(palette.brand)
                    }
                    Toggle("", isOn: Binding(
                        get: { device.state == "on" },
                        set: { on in
                            if !busy { onControl(on ? "turn_on" : "turn_off", nil) }
                        }
                    ))
                    .labelsHidden()
                    .tint(palette.brand)
                    .disabled(busy)
                }
            }
            .frame(minHeight: 34)
        } else if device.domain == "cover" {
            VStack(alignment: .leading, spacing: 6) {
                Text(iotStateText(device))
                    .font(.system(size: valueSize, weight: .semibold))
                    .foregroundStyle(palette.text)
                if canControl {
                    HStack(spacing: 6) {
                        actionButton("打开", busy: busy) { onControl("open_cover", nil) }
                        actionButton("关闭", busy: busy) { onControl("close_cover", nil) }
                        if device.state == "opening" || device.state == "closing" {
                            actionButton("停止", busy: busy) { onControl("stop_cover", nil) }
                        }
                    }
                }
            }
            .frame(minHeight: 34, alignment: .leading)
        } else if device.domain == "lock" {
            VStack(alignment: .leading, spacing: 6) {
                Text(iotStateText(device))
                    .font(.system(size: valueSize, weight: .semibold))
                    .foregroundStyle(device.state == "unlocked" ? palette.brand : palette.text)
                if canControl {
                    actionButton(device.state == "locked" ? "解锁" : "锁定", busy: busy) {
                        onControl(device.state == "locked" ? "unlock" : "lock", nil)
                    }
                }
            }
            .frame(minHeight: 34, alignment: .leading)
        } else if device.domain == "media_player" {
            VStack(alignment: .leading, spacing: 6) {
                Text(iotStateText(device))
                    .font(.system(size: valueSize, weight: .semibold))
                    .foregroundStyle(device.state == "playing" ? palette.brand : palette.text)
                if canControl {
                    actionButton(device.state == "playing" ? "暂停" : "播放", busy: busy) {
                        onControl(device.state == "playing" ? "media_pause" : "media_play", nil)
                    }
                }
            }
            .frame(minHeight: 34, alignment: .leading)
        } else {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text(iotStateText(device))
                    .font(.system(size: valueSize, weight: .semibold))
                    .foregroundStyle(valueOn ? palette.brand : palette.text)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                if let unit = device.unit, !unit.isEmpty {
                    Text(unit)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
                Spacer(minLength: 0)
            }
            .frame(minHeight: 34)
        }
    }

    private func actionButton(_ title: String, busy: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Group {
                if busy {
                    ProgressView().controlSize(.mini).tint(palette.textSecondary)
                } else {
                    Text(title)
                }
            }
            .font(.system(size: 12, weight: .medium))
            .foregroundStyle(palette.textSecondary)
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .background(palette.backgroundSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .disabled(busy)
    }

    private func commitDraft() {
        guard canControl, !busy else { return }
        let trimmed = draft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let value = Double(trimmed), value.isFinite else {
            draft = iotNumOf(device.state).map { iotFmtNum($0) } ?? (device.state ?? "")
            return
        }
        if let current = iotNumOf(device.state), abs(current - value) < 0.000001 { return }
        onControl("set_value", ["value": value])
    }
}

// MARK: - 历史曲线

private struct IoTHistorySheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let device: IoTDevice

    @State private var hours = 24
    @State private var points: [IoTHistoryPoint] = []
    @State private var loading = false
    @State private var errorText: String?

    private var palette: ThemePalette { env.theme.palette }

    private var validPoints: [(i: Int, n: Double)] {
        var out: [(i: Int, n: Double)] = []
        for (i, p) in points.enumerated() {
            if let n = iotNumOf(iotJsonText(p.v)) {
                out.append((i, n))
            }
        }
        return out
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                Text(device.name ?? "历史曲线")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                Spacer()
                Button("完成") { dismiss() }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .background(palette.card)
            Rectangle().fill(palette.line).frame(height: 1)
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    HStack(spacing: 8) {
                        hoursButton(24, title: "24 小时")
                        hoursButton(168, title: "7 天")
                        Spacer(minLength: 4)
                        Text(iotStateText(device) + ((device.unit?.isEmpty == false) ? " \(device.unit ?? "")" : ""))
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                    }
                    if let errorText {
                        ErrorBanner(message: errorText) {
                            Task { await loadHistory() }
                        }
                    }
                    CardBox(padding: 14) {
                        VStack(alignment: .leading, spacing: 0) {
                            if loading {
                                LoadingBlock()
                            } else if validPoints.isEmpty {
                                EmptyStateView(icon: "chart.xyaxis.line", title: "这段时间还没有记录")
                            } else {
                                curveView
                            }
                        }
                        .frame(maxWidth: .infinity)
                    }
                }
                .padding(.horizontal, env.layout.isMobileLayout ? 10 : 24)
                .padding(.vertical, 12)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .task(id: hours) {
            await loadHistory()
        }
    }

    private func hoursButton(_ value: Int, title: String) -> some View {
        Button {
            hours = value
        } label: {
            Text(title)
                .font(.system(size: 12, weight: hours == value ? .semibold : .regular))
                .foregroundStyle(hours == value ? palette.brandText : palette.textSecondary)
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(hours == value ? palette.brand : palette.card, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(hours == value ? palette.brand : palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    private var curveView: some View {
        let valid = validPoints
        let nums = valid.map { $0.n }
        let lo = nums.min() ?? 0
        let hi = nums.max() ?? 0
        var minV = lo
        var maxV = hi
        if minV == maxV {
            minV -= 1
            maxV += 1
        }
        let span = Double(max(points.count - 1, 1))
        let firstTime = points.first?.t ?? 0
        let lastTime = points.last?.t ?? 0
        return VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(iotFmtNum(hi))
                Spacer()
                Text(iotFmtNum(lo))
            }
            .font(.system(size: 12))
            .foregroundStyle(palette.textSecondary)
            GeometryReader { geo in
                let w = geo.size.width
                let h = geo.size.height
                let pad: CGFloat = 24
                let path = Path { p in
                    for (idx, entry) in valid.enumerated() {
                        let x = pad + CGFloat(Double(entry.i) / span) * (w - 2 * pad)
                        let ratio = CGFloat((entry.n - minV) / (maxV - minV))
                        let y = h - pad - ratio * (h - 2 * pad)
                        if idx == 0 {
                            p.move(to: CGPoint(x: x, y: y))
                        } else {
                            p.addLine(to: CGPoint(x: x, y: y))
                        }
                    }
                }
                path
                    .stroke(palette.brand, style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
            }
            .frame(height: 200)
            HStack {
                Text(iotFormatTime(iotMillisString(firstTime)))
                Spacer()
                Text(iotFormatTime(iotMillisString(lastTime)))
            }
            .font(.system(size: 12))
            .foregroundStyle(palette.textSecondary)
        }
    }

    private func iotMillisString(_ millis: Double) -> String {
        let date = Date(timeIntervalSince1970: millis / 1000)
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd'T'HH:mm:ss"
        return formatter.string(from: date)
    }

    private func loadHistory() async {
        let requestedHours = hours
        points = []
        loading = true
        errorText = nil
        defer { if requestedHours == hours { loading = false } }
        do {
            let result: [IoTHistoryPoint] = try await env.api.get("/iot/history", query: [
                URLQueryItem(name: "deviceId", value: "\(device.id)"),
                URLQueryItem(name: "hours", value: "\(requestedHours)")
            ])
            guard !Task.isCancelled, requestedHours == hours else { return }
            points = result
        } catch {
            guard !Task.isCancelled, requestedHours == hours else { return }
            points = []
            errorText = apiMessage(error)
        }
    }
}

// MARK: - 管理设备

private struct IoTManageSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    @Binding var devices: [IoTDevice]
    let canManage: Bool
    var onReload: () async -> Void

    @State private var toastText: String?
    @State private var toastStyle: MobileToastStyle = .success
    @State private var toastTask: Task<Void, Never>?

    private var palette: ThemePalette { env.theme.palette }
    private var mobile: Bool { env.layout.isMobileLayout }

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                Text("管理设备")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer()
                Button("完成") { dismiss() }
                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .background(palette.card)
            Rectangle().fill(palette.line).frame(height: 1)
            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    Text("改名和分组只影响这里怎么显示,不影响设备本身;「仅家长」的设备只有家长能看到。")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .lineSpacing(2)
                    if devices.isEmpty {
                        EmptyStateView(icon: "house.and.flag", title: "还没有设备")
                    } else if mobile {
                        LazyVStack(spacing: 8) {
                            ForEach($devices) { $device in
                                IoTManageRow(
                                    device: $device,
                                    canManage: canManage,
                                    onCommit: { changed in
                                        Task { await save(changed) }
                                    }
                                )
                            }
                        }
                    } else {
                        VStack(spacing: 0) {
                            HStack(spacing: 10) {
                                Text("显示名").frame(maxWidth: .infinity, alignment: .leading)
                                Text("所属房间").frame(maxWidth: .infinity, alignment: .leading)
                                Text("谁能看到").frame(width: 130, alignment: .leading)
                                Text("展示").frame(width: 70, alignment: .leading)
                            }
                            .font(.system(size: 11, weight: .medium))
                            .foregroundStyle(palette.textTertiary)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                            .background(palette.backgroundSecondary.opacity(0.55))
                            ForEach($devices) { $device in
                                IoTManageRow(
                                    device: $device,
                                    canManage: canManage,
                                    desktopTable: true,
                                    onCommit: { changed in
                                        Task { await save(changed) }
                                    }
                                )
                                if device.id != devices.last?.id {
                                    Rectangle().fill(palette.line).frame(height: 1)
                                }
                            }
                        }
                        .background(palette.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(palette.border, lineWidth: 1))
                    }
                }
                .padding(.horizontal, mobile ? 10 : 20)
                .padding(.vertical, 12)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .overlay(alignment: .top) {
            if let text = toastText {
                Text(text)
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.isWarm ? palette.brandText : palette.background)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 9)
                    .background(toastStyle == .error ? palette.danger : (palette.isWarm ? palette.brand : palette.green), in: Capsule())
                    .shadow(color: Color.black.opacity(0.16), radius: 12, y: 5)
                    .padding(.top, 56)
            }
        }
        .onDisappear {
            toastTask?.cancel()
            toastTask = nil
        }
    }

    private func save(_ device: IoTDevice) async {
        do {
            let fresh: IoTDevice = try await env.api.put(
                "/iot/devices/\(device.id)",
                body: IoTDeviceUpdateRequest(
                    name: device.name ?? "",
                    room: device.room ?? "",
                    enabled: device.enabled ?? true,
                    visibility: device.visibility ?? "FAMILY"
                )
            )
            if let index = devices.firstIndex(where: { $0.id == device.id }) {
                devices[index] = fresh
            }
            notify("已保存", style: .success)
        } catch {
            notify(apiMessage(error), style: .error)
            await onReload()
        }
    }

    private func notify(_ text: String, style: MobileToastStyle) {
        if mobile {
            env.showMobileToast(text, style: style)
            return
        }
        toastTask?.cancel()
        toastStyle = style
        withAnimation(.easeOut(duration: 0.18)) { toastText = text }
        toastTask = Task {
            try? await Task.sleep(nanoseconds: 2_200_000_000)
            guard !Task.isCancelled else { return }
            if toastText == text {
                withAnimation(.easeIn(duration: 0.2)) { toastText = nil }
            }
        }
    }
}

private struct IoTManageRow: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var device: IoTDevice
    let canManage: Bool
    var desktopTable: Bool = false
    var onCommit: (IoTDevice) -> Void

    private enum Field: Hashable { case name, room }
    @FocusState private var focusedField: Field?
    @State private var lastSubmitted = ""

    private var palette: ThemePalette { env.theme.palette }
    private var mobile: Bool { env.layout.isMobileLayout }

    private var snapshot: String {
        "\(device.name ?? "")|\(device.room ?? "")|\(device.enabled ?? true)|\(device.visibility ?? "FAMILY")"
    }

    var body: some View {
        Group {
            if desktopTable {
                desktopRow
            } else {
                mobileCard
            }
        }
        .onAppear {
            lastSubmitted = snapshot
        }
        .onChange(of: focusedField) { old, new in
            if old != nil && old != new {
                commit()
            }
        }
    }

    private var nameField: some View {
        TextField("显示名", text: Binding(
            get: { device.name ?? "" },
            set: { device.name = $0 }
        ))
        .font(.system(size: 13))
        .textFieldStyle(.plain)
        .padding(.horizontal, 8)
        .frame(height: 30)
        .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
        .focused($focusedField, equals: .name)
        .submitLabel(.done)
        .onSubmit {
            focusedField = nil
            commit()
        }
        .disabled(!canManage)
    }

    private var roomField: some View {
        TextField("如 客厅", text: Binding(
            get: { device.room ?? "" },
            set: { device.room = $0 }
        ))
        .font(.system(size: 13))
        .textFieldStyle(.plain)
        .padding(.horizontal, 8)
        .frame(height: 30)
        .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
        .focused($focusedField, equals: .room)
        .submitLabel(.done)
        .onSubmit {
            focusedField = nil
            commit()
        }
        .disabled(!canManage)
    }

    private var visibilityMenu: some View {
        Menu {
            Button("家庭成员") {
                device.visibility = "FAMILY"
                commit()
            }
            Button("仅家长") {
                device.visibility = "PRIVATE"
                commit()
            }
        } label: {
            HStack(spacing: 4) {
                Text((device.visibility ?? "FAMILY") == "PRIVATE" ? "仅家长" : "家庭成员")
                    .font(.system(size: 12))
                    .lineLimit(1)
                Image(systemName: "chevron.down")
                    .font(.system(size: 9, weight: .semibold))
            }
            .foregroundStyle(palette.text)
            .padding(.horizontal, 8)
            .frame(height: 30)
            .frame(maxWidth: desktopTable ? nil : .infinity, alignment: .leading)
            .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
        }
        .disabled(!canManage)
    }

    private var enabledToggle: some View {
        Toggle("", isOn: Binding(
            get: { device.enabled ?? true },
            set: { value in
                device.enabled = value
                commit()
            }
        ))
        .labelsHidden()
        .tint(palette.brand)
        .disabled(!canManage)
    }

    private var desktopRow: some View {
        HStack(spacing: 10) {
            nameField.frame(maxWidth: .infinity)
            roomField.frame(maxWidth: .infinity)
            visibilityMenu.frame(width: 130)
            enabledToggle.frame(width: 70, alignment: .leading)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
    }

    private var mobileCard: some View {
        CardBox(padding: 12) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 8) {
                    Text("显示名")
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(palette.textTertiary)
                        .frame(width: 56, alignment: .leading)
                    nameField
                }
                HStack(spacing: 8) {
                    Text("所属房间")
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(palette.textTertiary)
                        .frame(width: 56, alignment: .leading)
                    roomField
                }
                HStack(spacing: 8) {
                    Text("谁能看到")
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(palette.textTertiary)
                        .frame(width: 56, alignment: .leading)
                    visibilityMenu
                }
                HStack(spacing: 8) {
                    Text("展示")
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(palette.textTertiary)
                        .frame(width: 56, alignment: .leading)
                    enabledToggle
                    Spacer()
                }
            }
        }
    }

    private func commit() {
        guard canManage else { return }
        let next = snapshot
        guard next != lastSubmitted else { return }
        lastSubmitted = next
        onCommit(device)
    }
}

// MARK: - 接入配置

private struct IoTConfigSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let initialConfig: IoTConfigView?
    var onSaved: (String) -> Void

    @State private var baseUrl = ""
    @State private var token = ""
    @State private var showToken = false
    @State private var enabled = true
    @State private var current: IoTConfigView?
    @State private var saving = false
    @State private var testing = false
    @State private var removing = false
    @State private var errorText: String?
    @State private var showRemoveConfirm = false
    @State private var toastText: String?
    @State private var toastStyle: MobileToastStyle = .success

    private var palette: ThemePalette { env.theme.palette }
    private var mobile: Bool { env.layout.isMobileLayout }

    var body: some View {
        let cfg = current ?? initialConfig
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                Text("接入 Home Assistant")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer()
                Button {
                    dismiss()
                } label: {
                    Text("取消")
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .background(palette.card)
            Rectangle().fill(palette.line).frame(height: 1)
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    fieldBlock("服务地址") {
                        TextField("http://homeassistant.local:8123", text: $baseUrl)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .keyboardType(.URL)
                            .padding(.horizontal, 10)
                            .frame(height: 38)
                            .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
                    }
                    fieldBlock("长期访问令牌") {
                        VStack(alignment: .leading, spacing: 5) {
                            HStack(spacing: 6) {
                                if showToken {
                                    TextField("在 Home Assistant 个人资料页最下方创建", text: $token)
                                        .font(.system(size: 14))
                                        .foregroundStyle(palette.text)
                                        .textInputAutocapitalization(.never)
                                        .autocorrectionDisabled()
                                } else {
                                    SecureField("在 Home Assistant 个人资料页最下方创建", text: $token)
                                        .font(.system(size: 14))
                                        .foregroundStyle(palette.text)
                                }
                                Button {
                                    showToken.toggle()
                                } label: {
                                    Image(systemName: showToken ? "eye.slash" : "eye")
                                        .font(.system(size: 13))
                                        .foregroundStyle(palette.textTertiary)
                                        .frame(width: 30, height: 30)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel(showToken ? "隐藏令牌" : "显示令牌")
                            }
                            .padding(.horizontal, 10)
                            .frame(height: 38)
                            .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
                            if cfg?.hasToken == true {
                                Text("保存后不再显示,请自行留底。")
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.textSecondary)
                            }
                        }
                    }
                    Toggle(isOn: $enabled) {
                        Text("开始自动采集")
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                    }
                    .tint(palette.brand)
                    if cfg?.configured == true {
                        HStack(spacing: 16) {
                            Text("上次同步:\(cfg?.lastSyncAt != nil ? iotFormatTime(cfg?.lastSyncAt) : "还没同步过")")
                            Text("已接入 \(cfg?.deviceCount ?? 0) 个设备")
                        }
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                    }
                    if let err = cfg?.lastError, !err.isEmpty {
                        HStack(spacing: 8) {
                            Image(systemName: "exclamationmark.triangle")
                            Text("最近一次同步出了点问题:\(err)")
                            Spacer(minLength: 0)
                        }
                        .font(.system(size: 13))
                        .foregroundStyle(palette.warning)
                        .padding(10)
                        .background(palette.warning.opacity(0.08), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                    if let errorText {
                        ErrorBanner(message: errorText)
                    }
                }
                .padding(16)
            }
            Rectangle().fill(palette.line).frame(height: 1)
            HStack(spacing: 8) {
                if cfg?.configured == true {
                    Button {
                        showRemoveConfirm = true
                    } label: {
                        Text("移除接入")
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(palette.danger)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 8)
                    }
                    .buttonStyle(.plain)
                    .disabled(saving || testing || removing)
                }
                Spacer(minLength: 4)
                Button {
                    Task { await test() }
                } label: {
                    HStack(spacing: 5) {
                        if testing { ProgressView().controlSize(.small).tint(palette.textSecondary) }
                        Text("测试连接")
                    }
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .disabled(testing || saving || removing)
                Button {
                    Task { await save() }
                } label: {
                    HStack(spacing: 5) {
                        if saving { ProgressView().controlSize(.small).tint(palette.brandText) }
                        Text("保存")
                    }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                .disabled(saving || testing || removing || baseUrl.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .background(palette.card)
        }
        .background(palette.background.ignoresSafeArea())
        .overlay(alignment: .top) {
            if let text = toastText {
                Text(text)
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.isWarm ? palette.brandText : palette.background)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 9)
                    .background(toastStyle == .error ? palette.danger : (palette.isWarm ? palette.brand : palette.green), in: Capsule())
                    .shadow(color: Color.black.opacity(0.16), radius: 12, y: 5)
                    .padding(.top, 56)
            }
        }
        .alert("移除接入", isPresented: $showRemoveConfirm) {
            Button("取消", role: .cancel) {}
            Button("移除", role: .destructive) {
                Task { await removeConfig() }
            }
        } message: {
            Text("移除后同步来的设备和历史记录都会清掉,确定吗?")
        }
        .task { await loadConfig() }
    }

    private func fieldBlock<Content: View>(_ label: String, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            Text(label)
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(palette.textSecondary)
            content()
        }
    }

    private func loadConfig() async {
        if let v: IoTConfigView = try? await env.api.get("/iot/config") {
            current = v
            baseUrl = v.baseUrl ?? ""
            enabled = v.enabled ?? true
        } else if let initial = initialConfig {
            baseUrl = initial.baseUrl ?? ""
            enabled = initial.enabled ?? true
        }
    }

    private func save() async {
        guard !saving else { return }
        saving = true
        errorText = nil
        defer { saving = false }
        do {
            let req = IoTConfigRequest(
                baseUrl: baseUrl.trimmingCharacters(in: .whitespacesAndNewlines),
                token: token.trimmingCharacters(in: .whitespacesAndNewlines),
                enabled: enabled
            )
            let v: IoTConfigView = try await env.api.put("/iot/config", body: req)
            current = v
            token = ""
            dismiss()
            onSaved("保存成功")
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func test() async {
        guard !testing else { return }
        testing = true
        errorText = nil
        defer { testing = false }
        do {
            let req = IoTTestRequest(
                baseUrl: baseUrl.trimmingCharacters(in: .whitespacesAndNewlines),
                token: token.trimmingCharacters(in: .whitespacesAndNewlines)
            )
            let r: IoTTestResponse = try await env.api.post("/iot/test", body: req)
            if r.ok == true {
                var msg = "连接成功"
                if let loc = r.locationName, !loc.isEmpty { msg += ": \(loc)" }
                if let ver = r.version, !ver.isEmpty { msg += " (\(ver))" }
                notify(msg, style: .success)
            } else {
                notify(r.message?.isEmpty == false ? (r.message ?? "") : "连接不上,再核对一下地址和令牌", style: .error)
            }
        } catch {
            notify(apiMessage(error), style: .error)
        }
    }

    private func removeConfig() async {
        guard !removing else { return }
        removing = true
        errorText = nil
        defer { removing = false }
        do {
            try await env.api.deleteVoid("/iot/config")
            current = IoTConfigView(
                configured: false,
                baseUrl: nil,
                hasToken: false,
                enabled: true,
                lastSyncAt: nil,
                lastError: nil,
                deviceCount: 0
            )
            dismiss()
            onSaved("已删除")
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func notify(_ text: String, style: MobileToastStyle) {
        if mobile {
            env.showMobileToast(text, style: style)
            return
        }
        toastStyle = style
        withAnimation(.easeOut(duration: 0.18)) { toastText = text }
        Task {
            try? await Task.sleep(nanoseconds: 2_400_000_000)
            if toastText == text {
                withAnimation(.easeIn(duration: 0.2)) { toastText = nil }
            }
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
