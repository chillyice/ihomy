import SwiftUI
import UIKit

private struct OssEditForm {
    var id: String?
    var name = ""
    var componentType = "NPM"
    var packageRef = ""
    var currentVersion = ""
    var license = ""
    var repoUrl = ""
    var purpose = ""
    var integrationStatus = "FULL"
    var managedBy = ""
    var deployType = ""
    var probeType = ""
    var probeUrl = ""
    var probeToken = ""
    var hasProbeToken = false
}

struct OpsOssView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var rows: [OpsJSON] = []
    @State private var summary: OpsJSON?
    @State private var listRead = OpsRead()
    private var loading: Bool { listRead.loading }
    @State private var checking = false
    @State private var loaded = false
    @State private var failed = false

    @State private var keyword = ""
    @State private var componentType = ""
    @State private var updateType = ""
    @State private var status = ""
    @State private var integrationStatus = ""

    @State private var probingId = ""
    @State private var planVisible = false
    @State private var planRead = OpsRead()
    @State private var plan: OpsJSON?
    @State private var planComponent: OpsJSON?
    @State private var assess: OpsJSON?
    @State private var assessing = false
    @State private var copied = false
    @State private var upgrading = false

    @State private var editVisible = false
    @State private var editForm = OssEditForm()
    @State private var saving = false

    private let typeFilterOptions: [(label: String, value: String)] = [
        ("全部类型", ""), ("NPM", "NPM"), ("Maven", "MAVEN"), ("服务", "SERVICE")
    ]
    private let updateFilterOptions: [(label: String, value: String)] = [
        ("全部更新", ""), ("大版本", "MAJOR"), ("次版本", "MINOR"), ("补丁", "PATCH")
    ]
    private let statusFilterOptions: [(label: String, value: String)] = [
        ("全部状态", ""), ("启用", "ACTIVE"), ("忽略", "IGNORED")
    ]
    private let integrationFilterOptions: [(label: String, value: String)] = [
        ("全部集成", ""), ("已集成", "FULL"), ("部分集成", "PARTIAL"), ("规划中", "PLANNED")
    ]
    private let editTypeOptions: [(label: String, value: String)] = [
        ("NPM", "NPM"), ("Maven", "MAVEN"), ("服务", "SERVICE")
    ]
    private let editIntegrationOptions: [(label: String, value: String)] = [
        ("已集成", "FULL"), ("部分集成", "PARTIAL"), ("规划中", "PLANNED")
    ]
    private let editManagedOptions: [(label: String, value: String)] = [
        ("未指定", ""), ("Renovate", "RENOVATE"), ("内部维护", "INTERNAL")
    ]
    private let editDeployOptions: [(label: String, value: String)] = [
        ("未设置", ""), ("容器", "CONTAINER"), ("systemd", "SYSTEMD"), ("其他", "OTHER")
    ]
    private let editProbeOptions: [(label: String, value: String)] = [
        ("不探测(手工维护)", ""),
        ("Nextcloud 状态接口", "NEXTCLOUD_STATUS"),
        ("Jellyfin 信息接口", "JELLYFIN_INFO"),
        ("Home Assistant 配置接口", "HA_CONFIG")
    ]

    private let typeLabels = ["NPM": "NPM", "MAVEN": "Maven", "SERVICE": "服务"]
    private let updateLabels = ["MAJOR": "大版本", "MINOR": "次版本", "PATCH": "补丁"]
    private let integLabels = ["FULL": "已集成", "PARTIAL": "部分集成", "PLANNED": "规划中"]

    private var updatableCount: Int { summary?.int("updatable") ?? 0 }
    private var lastChecked: String? { summary?.str("lastCheckedAt") }

    private var filteredRows: [OpsJSON] {
        let kw = keyword.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return rows.filter { row in
            if !componentType.isEmpty, row.str("componentType") != componentType { return false }
            if !updateType.isEmpty, row.str("updateType") != updateType { return false }
            if !status.isEmpty, row.str("status") != status { return false }
            if !integrationStatus.isEmpty, row.str("integrationStatus") != integrationStatus { return false }
            if !kw.isEmpty {
                let hay = [row.str("name"), row.str("packageRef"), row.str("purpose"), row.str("license")]
                    .compactMap { $0 }
                    .joined(separator: " ")
                    .lowercased()
                if !hay.contains(kw) { return false }
            }
            return true
        }
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                CardBox(padding: 12) {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 8) {
                            OpsActionButton(
                                title: checking ? "检测中…" : "立即检查更新",
                                systemImage: "arrow.triangle.2.circlepath",
                                primary: true,
                                disabled: checking || loading
                            ) {
                                Task { await checkOss() }
                            }
                            OpsActionButton(title: "新增组件", systemImage: "plus") {
                                openAdd()
                            }
                            Spacer(minLength: 0)
                        }
                        HStack(spacing: 6) {
                            if let lastChecked, !lastChecked.isEmpty {
                                Text("上次检测: \(OpsFormat.dateTime(lastChecked))")
                                    .font(.caption2)
                                    .foregroundStyle(palette.textSecondary)
                            }
                            if updatableCount > 0 {
                                TagChip(text: "可更新 \(updatableCount) 项", tint: palette.danger)
                            } else if loaded && !checking {
                                TagChip(text: "全部为最新版本", tint: palette.green)
                            }
                        }
                        OpsFilterField(label: "搜索", text: $keyword, placeholder: "搜索名称/包/用途")
                        LazyVGrid(columns: [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)], spacing: 8) {
                            OpsChoiceField(label: "类型", value: $componentType, options: typeFilterOptions)
                            OpsChoiceField(label: "更新", value: $updateType, options: updateFilterOptions)
                            OpsChoiceField(label: "状态", value: $status, options: statusFilterOptions)
                            OpsChoiceField(label: "集成状态", value: $integrationStatus, options: integrationFilterOptions)
                        }
                    }
                }

                if failed {
                    ErrorBanner(message: "开源组件加载失败") {
                        Task { await loadOss() }
                    }
                }

                if loading && rows.isEmpty && !failed {
                    LoadingBlock()
                } else if filteredRows.isEmpty && loaded && !failed {
                    if rows.isEmpty {
                        EmptyStateView(icon: "shippingbox", title: "暂无开源组件", message: "点击「新增组件」添加第一条台账")
                    } else {
                        EmptyStateView(icon: "line.3.horizontal.decrease.circle", title: "没有匹配的组件")
                    }
                } else if !filteredRows.isEmpty {
                    HStack {
                        Text("共 \(filteredRows.count) 项")
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                        if filteredRows.count != rows.count {
                            Text("(全部 \(rows.count) 项)")
                                .font(.caption)
                                .foregroundStyle(palette.textTertiary)
                        }
                        Spacer(minLength: 0)
                    }
                    let list = filteredRows
                    ForEach(Array(list.enumerated()), id: \.offset) { _, row in
                        ossCard(row)
                    }
                }
            }
            .ihomyCardList()
        }
        .refreshable { await loadOss() }
        .task { await loadOss() }
        .onDisappear { planRead.invalidate() }
        .sheet(isPresented: $planVisible) { planSheet }
        .sheet(isPresented: $editVisible) { editSheet }
    }

    private func isUpdatable(_ row: OpsJSON) -> Bool {
        guard row.str("status") == "ACTIVE", let update = row.str("updateType") else { return false }
        return !update.isEmpty && update != "NONE"
    }

    private func ossCard(_ row: OpsJSON) -> some View {
        let palette = env.theme.palette
        let id = row.str("id") ?? ""
        let type = row.strOrEmpty("componentType")
        let update = row.strOrEmpty("updateType")
        let updatable = isUpdatable(row)
        let status = row.strOrEmpty("status")
        let probeType = row.strOrEmpty("probeType")
        let currentVersion = row.strOrEmpty("currentVersion")
        let latestVersion = row.strOrEmpty("latestVersion")
        let license = row.str("license") ?? "—"
        let managedBy = row.strOrEmpty("managedBy")
        let vulnCount = row.int("vulnCount") ?? 0
        let vulnSeverity = row.strOrEmpty("vulnSeverity")
        let probing = probingId == id && !id.isEmpty
        return CardBox(padding: 12) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .top, spacing: 8) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(row.str("name") ?? "—")
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(palette.text)
                        if let purpose = row.str("purpose"), !purpose.isEmpty {
                            Text(purpose)
                                .font(.caption2)
                                .foregroundStyle(palette.textSecondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                    Spacer(minLength: 4)
                    TagChip(text: typeLabels[type] ?? type, tint: type == "MAVEN" ? palette.green : (type == "SERVICE" ? palette.warning : palette.brand))
                }

                if let pkg = row.str("packageRef"), !pkg.isEmpty {
                    Text(pkg)
                        .font(.caption2.monospaced())
                        .foregroundStyle(palette.textTertiary)
                        .textSelection(.enabled)
                }

                HStack(spacing: 6) {
                    Text(currentVersion.isEmpty ? "—" : currentVersion)
                        .font(.caption.monospaced())
                        .foregroundStyle(palette.text)
                    if !probeType.isEmpty {
                        TagChip(text: "自动", tint: palette.textSecondary)
                    }
                    Image(systemName: "arrow.right")
                        .font(.caption2)
                        .foregroundStyle(palette.textTertiary)
                    Text(latestVersion.isEmpty ? "—" : latestVersion)
                        .font(.caption.monospaced())
                        .foregroundStyle(palette.text)
                    Spacer(minLength: 4)
                    if updatable {
                        TagChip(text: updateLabels[update] ?? update, tint: update == "MAJOR" ? palette.danger : (update == "MINOR" ? palette.warning : palette.brand))
                    }
                }

                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 8) {
                        Text("集成")
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                        Text(integLabels[row.strOrEmpty("integrationStatus")] ?? row.strOrEmpty("integrationStatus"))
                            .font(.caption2)
                            .foregroundStyle(palette.textSecondary)
                        if status == "IGNORED" {
                            TagChip(text: "已忽略", tint: palette.textSecondary)
                        }
                        Spacer(minLength: 4)
                        if managedBy == "RENOVATE" {
                            TagChip(text: "Renovate", tint: palette.brand)
                        }
                        if vulnCount > 0 {
                            TagChip(text: "漏洞 \(vulnCount)", tint: (vulnSeverity == "CRITICAL" || vulnSeverity == "HIGH") ? palette.danger : palette.warning)
                        }
                    }
                    HStack(spacing: 8) {
                        Text("许可证")
                            .font(.caption2)
                            .foregroundStyle(palette.textTertiary)
                        Text(license)
                            .font(.caption2)
                            .foregroundStyle(palette.textSecondary)
                        Spacer(minLength: 0)
                    }
                    if !probeType.isEmpty {
                        let probeInfo = [row.str("probedAt").map { OpsFormat.dateTime($0) }, row.str("probeMessage")]
                            .compactMap { $0 }
                            .filter { !$0.isEmpty && $0 != "—" }
                            .joined(separator: " · ")
                        if !probeInfo.isEmpty {
                            Text(probeInfo)
                                .font(.caption2)
                                .foregroundStyle(palette.textTertiary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                }

                Divider().overlay(palette.border.opacity(0.5))

                HStack(spacing: 6) {
                    if !probeType.isEmpty {
                        if probing {
                            ProgressView()
                                .controlSize(.small)
                                .frame(width: 30, height: 30)
                        } else {
                            OpsIconButton(systemImage: "magnifyingglass", label: "探测当前版本", disabled: probingId != "") {
                                Task { await probeOss(row) }
                            }
                        }
                    }
                    if updatable {
                        OpsIconButton(systemImage: "doc.text", label: "生成升级方案") {
                            Task { await openPlan(row) }
                        }
                        OpsIconButton(systemImage: "checkmark.seal", label: "确认已升级", tint: palette.green) {
                            Task { await confirmOss(row) }
                        }
                        OpsIconButton(systemImage: "eye.slash", label: "忽略", tint: palette.warning) {
                            Task { await ignoreOss(row, ignored: true) }
                        }
                    } else if status == "IGNORED" {
                        OpsIconButton(systemImage: "arrow.uturn.backward", label: "恢复", tint: palette.textSecondary) {
                            Task { await ignoreOss(row, ignored: false) }
                        }
                    }
                    OpsIconButton(systemImage: "pencil", label: "编辑", tint: palette.textSecondary) {
                        openEdit(row)
                    }
                    Spacer(minLength: 0)
                }
            }
        }
    }

    // MARK: - 升级方案

    private var autoUpgradeAvailable: Bool {
        guard let auto = plan?["autoUpgrade"] else { return false }
        return auto["available"].bool == true || auto.bool == true
    }

    private var assessStale: Bool {
        guard let assessVersion = assess?.str("latestVersion"), !assessVersion.isEmpty else { return false }
        return assessVersion != plan?.str("latestVersion")
    }

    private var planSheet: some View {
        let palette = env.theme.palette
        let planRow = plan ?? .null
        let component = planComponent ?? .null
        let steps = planRow.arr("steps").map(\.stringValue)
        let name = planRow.str("name") ?? component.str("name") ?? ""
        let current = planRow.str("currentVersion") ?? component.str("currentVersion") ?? ""
        let latest = planRow.str("latestVersion") ?? component.str("latestVersion") ?? ""
        let repoUrl = planRow.str("repoUrl") ?? component.str("repoUrl")
        let componentUpdatable = isUpdatable(component)
        let assessRow = assess ?? .null
        let risk = assessRow.strOrEmpty("riskLevel")
        let feasible = assessRow.boolOrFalse("feasible")
        return OpsDetailSheet(title: "升级方案") {
            if plan == nil {
                LoadingBlock()
            } else {
                VStack(alignment: .leading, spacing: 6) {
                    Text(name)
                        .font(.headline.weight(.semibold))
                        .foregroundStyle(palette.text)
                    Text("\(current.isEmpty ? "—" : current) → \(latest)")
                        .font(.caption.monospaced())
                        .foregroundStyle(palette.textSecondary)
                }

                Text("执行步骤")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(palette.textSecondary)
                VStack(alignment: .leading, spacing: 5) {
                    ForEach(Array(steps.enumerated()), id: \.offset) { index, step in
                        HStack(alignment: .top, spacing: 6) {
                            Text("\(index + 1).")
                                .font(.footnote.monospacedDigit())
                                .foregroundStyle(palette.textTertiary)
                            Text(step)
                                .font(.footnote)
                                .foregroundStyle(palette.text)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                }

                if componentUpdatable {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 6) {
                            OpsActionButton(
                                title: assessing ? "评估中…" : "AI 评估",
                                systemImage: "sparkles",
                                primary: true,
                                disabled: assessing
                            ) {
                                Task { await assessOss(component) }
                            }
                            if assessRow.exists && !assessRow.isNull {
                                TagChip(text: "风险: \(risk.isEmpty ? "—" : risk)", tint: risk == "HIGH" ? palette.danger : (risk == "MEDIUM" ? palette.warning : palette.green))
                                TagChip(text: feasible ? "建议升级" : "不建议升级", tint: feasible ? palette.green : palette.danger)
                            }
                        }
                        if assessStale, let staleVersion = assess?.str("latestVersion"), !staleVersion.isEmpty {
                            TagChip(text: "该评估针对 \(staleVersion),请重新评估", tint: palette.warning)
                        }
                        if assessRow.exists && !assessRow.isNull {
                            if let summaryText = assessRow.str("summary"), !summaryText.isEmpty {
                                Text(summaryText)
                                    .font(.footnote)
                                    .foregroundStyle(palette.text)
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                            let breaking = assessRow.arr("breakingChanges").map(\.stringValue).filter { !$0.isEmpty }
                            if !breaking.isEmpty {
                                Text("破坏性变更/迁移点")
                                    .font(.footnote.weight(.semibold))
                                    .foregroundStyle(palette.textSecondary)
                                VStack(alignment: .leading, spacing: 4) {
                                    ForEach(Array(breaking.enumerated()), id: \.offset) { index, item in
                                        HStack(alignment: .top, spacing: 6) {
                                            Text("\(index + 1).")
                                                .font(.caption.monospacedDigit())
                                                .foregroundStyle(palette.textTertiary)
                                            Text(item)
                                                .font(.caption)
                                                .foregroundStyle(palette.text)
                                                .fixedSize(horizontal: false, vertical: true)
                                        }
                                    }
                                }
                            }
                            let migrations = assessRow.arr("migrationSteps").map(\.stringValue).filter { !$0.isEmpty }
                            if !migrations.isEmpty {
                                Text("迁移/验证步骤")
                                    .font(.footnote.weight(.semibold))
                                    .foregroundStyle(palette.textSecondary)
                                VStack(alignment: .leading, spacing: 4) {
                                    ForEach(Array(migrations.enumerated()), id: \.offset) { index, item in
                                        HStack(alignment: .top, spacing: 6) {
                                            Text("\(index + 1).")
                                                .font(.caption.monospacedDigit())
                                                .foregroundStyle(palette.textTertiary)
                                            Text(item)
                                                .font(.caption)
                                                .foregroundStyle(palette.text)
                                                .fixedSize(horizontal: false, vertical: true)
                                        }
                                    }
                                }
                            }
                            if let disclaimer = assessRow.str("disclaimer"), !disclaimer.isEmpty {
                                Text(disclaimer)
                                    .font(.caption2)
                                    .foregroundStyle(palette.textTertiary)
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                        }
                    }
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(palette.backgroundSecondary.opacity(palette.isWarm ? 0.38 : 0.55), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }

                HStack(spacing: 8) {
                    if autoUpgradeAvailable {
                        OpsActionButton(
                            title: upgrading ? "提交中…" : "生成升级 PR",
                            systemImage: "arrow.triangle.branch",
                            primary: true,
                            disabled: upgrading || assess == nil || !(assess?.boolOrFalse("feasible") ?? false)
                        ) {
                            Task { await requestUpgrade(component) }
                        }
                    }
                    OpsActionButton(title: copied ? "已复制" : "复制", systemImage: copied ? "checkmark" : "doc.on.doc") {
                        copyPlan()
                    }
                    if let repoUrl, !repoUrl.isEmpty {
                        OpsActionButton(title: "查看变更", systemImage: "safari") {
                            opsOpenURL(repoUrl)
                        }
                    }
                }

                if component.str("managedBy") == "RENOVATE" {
                    Text(autoUpgradeAvailable
                         ? "自动升级不可用时,按上面的步骤手工执行即可;复制按钮会连同 AI 建议一起拷出"
                         : "该仓库还没有可触发的自动升级任务(未接入 Renovate 或该项已处理完),按上面的步骤手工升级即可;复制按钮会连同 AI 建议一起拷出")
                        .font(.caption2)
                        .foregroundStyle(palette.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
    }

    // MARK: - 编辑 / 新增

    private var editSheet: some View {
        OpsDetailSheet(title: editForm.id != nil ? "编辑组件" : "新增组件") {
            OpsFilterField(label: "名称", text: $editForm.name)
            OpsChoiceField(label: "类型", value: $editForm.componentType, options: editTypeOptions)
            OpsFilterField(label: "Package / Ref", text: $editForm.packageRef, placeholder: "NPM: element-plus · MAVEN: group:artifact · SERVICE: owner/repo")
            OpsFilterField(label: "当前版本", text: $editForm.currentVersion)
            OpsFilterField(label: "许可证", text: $editForm.license)
            OpsFilterField(label: "Repo", text: $editForm.repoUrl)
            OpsFilterField(label: "用途", text: $editForm.purpose)
            OpsChoiceField(label: "集成状态", value: $editForm.integrationStatus, options: editIntegrationOptions)
            OpsChoiceField(label: "管理方", value: $editForm.managedBy, options: editManagedOptions)
            if editForm.componentType == "SERVICE" {
                OpsChoiceField(label: "部署方式", value: $editForm.deployType, options: editDeployOptions)
                OpsChoiceField(label: "当前版本探测", value: $editForm.probeType, options: editProbeOptions)
                if !editForm.probeType.isEmpty {
                    OpsFilterField(label: "探测地址", text: $editForm.probeUrl, placeholder: "留空则自动取已接入的服务地址")
                }
            }
            if editForm.probeType == "HA_CONFIG" {
                VStack(alignment: .leading, spacing: 4) {
                    Text("访问令牌")
                        .font(.caption2)
                        .foregroundStyle(env.theme.palette.textTertiary)
                    SecureField(editForm.hasProbeToken ? "留空沿用已保存的令牌" : "长期访问令牌,保存后不再显示", text: $editForm.probeToken)
                        .textFieldStyle(.plain)
                        .font(.footnote)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 8)
                        .background(env.theme.palette.cardSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(env.theme.palette.border, lineWidth: 1))
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                }
            }
            HStack(spacing: 8) {
                Spacer(minLength: 0)
                OpsActionButton(title: "取消") {
                    editVisible = false
                }
                OpsActionButton(title: saving ? "保存中…" : "保存", systemImage: "checkmark", primary: true, disabled: saving) {
                    Task { await saveOss() }
                }
            }
            .padding(.top, 4)
        }
    }

    // MARK: - 请求

    @MainActor
    private func loadOss() async {
        guard !Task.isCancelled, !checking else { return }
        failed = false
        let api = OpsAPI(env: env)
        await listRead.run {
            async let list = api.list("/ops/oss/list")
            async let sum = api.get("/ops/oss/summary")
            return try await (list, sum)
        } apply: { values in
            rows = values.0
            summary = values.1
            loaded = true
        } failure: { _ in
            failed = true
        }
    }

    @MainActor
    private func checkOss() async {
        listRead.invalidate()
        checking = true
        let api = OpsAPI(env: env)
        do {
            let result: OpsJSON = try await api.post("/ops/oss/check")
            rows = result.array
            let sum: OpsJSON = try await api.get("/ops/oss/summary")
            summary = sum
            loaded = true
            failed = false
        } catch is CancellationError {
            checking = false
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
        checking = false
    }

    @MainActor
    private func probeOss(_ row: OpsJSON) async {
        guard let id = row.str("id"), !id.isEmpty else { return }
        probingId = id
        do {
            let updated: OpsJSON = try await OpsAPI(env: env).post("/ops/oss/\(id)/probe")
            let msg = updated.str("probeMessage")
            if let msg, msg.hasPrefix("探测失败") {
                OpsToast.warning(env, msg)
            } else {
                OpsToast.success(env, (msg?.isEmpty == false) ? msg! : "操作成功")
            }
            await loadOss()
        } catch is CancellationError {
            probingId = ""
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
        probingId = ""
    }

    @MainActor
    private func openPlan(_ row: OpsJSON) async {
        guard let id = row.str("id"), !id.isEmpty else { return }
        await planRead.run {
            try await OpsAPI(env: env).get("/ops/oss/\(id)/upgrade-plan")
        } apply: { value in
            plan = value
            planComponent = row
            let lastAssess = value["lastAssess"]
            assess = lastAssess.exists && !lastAssess.isNull ? lastAssess : nil
            copied = false
            planVisible = true
        } failure: { error in
            OpsToast.error(env, apiMessage(error))
        }
    }

    @MainActor
    private func assessOss(_ row: OpsJSON) async {
        guard let id = row.str("id"), !id.isEmpty else { return }
        assessing = true
        do {
            let value: OpsJSON = try await OpsAPI(env: env).post("/ops/oss/\(id)/assess")
            if value.isNull {
                assess = nil
            } else {
                assess = value
            }
        } catch is CancellationError {
            assessing = false
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
        assessing = false
    }

    @MainActor
    private func requestUpgrade(_ row: OpsJSON) async {
        guard let id = row.str("id"), !id.isEmpty else { return }
        upgrading = true
        do {
            try await OpsAPI(env: env).postVoid("/ops/oss/\(id)/upgrade")
            OpsToast.success(env, "已标记升级,待 Renovate 生成 PR")
            planVisible = false
            await loadOss()
        } catch is CancellationError {
            upgrading = false
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
        upgrading = false
    }

    @MainActor
    private func confirmOss(_ row: OpsJSON) async {
        guard let id = row.str("id"), !id.isEmpty else { return }
        do {
            try await OpsAPI(env: env).putVoid("/ops/oss/\(id)/confirm")
            OpsToast.success(env, "操作成功")
            await loadOss()
        } catch is CancellationError {
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
    }

    @MainActor
    private func ignoreOss(_ row: OpsJSON, ignored: Bool) async {
        guard let id = row.str("id"), !id.isEmpty else { return }
        do {
            try await OpsAPI(env: env).putVoid("/ops/oss/\(id)/ignore", query: ["ignored": ignored ? "true" : "false"])
            await loadOss()
        } catch is CancellationError {
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
    }

    private func openEdit(_ row: OpsJSON) {
        editForm = OssEditForm(
            id: row.str("id"),
            name: row.strOrEmpty("name"),
            componentType: row.str("componentType") ?? "NPM",
            packageRef: row.strOrEmpty("packageRef"),
            currentVersion: row.strOrEmpty("currentVersion"),
            license: row.strOrEmpty("license"),
            repoUrl: row.strOrEmpty("repoUrl"),
            purpose: row.strOrEmpty("purpose"),
            integrationStatus: row.str("integrationStatus") ?? "FULL",
            managedBy: row.strOrEmpty("managedBy"),
            deployType: row.strOrEmpty("deployType"),
            probeType: row.strOrEmpty("probeType"),
            probeUrl: row.strOrEmpty("probeUrl"),
            probeToken: "",
            hasProbeToken: row.boolOrFalse("hasProbeToken")
        )
        editVisible = true
    }

    private func openAdd() {
        editForm = OssEditForm()
        editVisible = true
    }

    @MainActor
    private func saveOss() async {
        let name = editForm.name.trimmingCharacters(in: .whitespacesAndNewlines)
        let pkg = editForm.packageRef.trimmingCharacters(in: .whitespacesAndNewlines)
        if name.isEmpty || pkg.isEmpty || editForm.componentType.isEmpty {
            OpsToast.warning(env, "名称 / Package/Ref 必填")
            return
        }
        saving = true
        let api = OpsAPI(env: env)
        let payload: OpsJSON = .object([
            "id": .of(editForm.id),
            "name": .string(name),
            "componentType": .string(editForm.componentType),
            "packageRef": .string(pkg),
            "currentVersion": .string(editForm.currentVersion),
            "license": .string(editForm.license),
            "repoUrl": .string(editForm.repoUrl),
            "purpose": .string(editForm.purpose),
            "integrationStatus": .string(editForm.integrationStatus),
            "managedBy": .string(editForm.managedBy),
            "deployType": .string(editForm.deployType),
            "probeType": .string(editForm.probeType),
            "probeUrl": .string(editForm.probeUrl),
            "probeToken": .string(editForm.probeToken),
            "hasProbeToken": .bool(editForm.hasProbeToken)
        ])
        do {
            if let id = editForm.id, !id.isEmpty {
                let _: OpsJSON = try await api.put("/ops/oss/\(id)", body: payload)
            } else {
                let _: OpsJSON = try await api.post("/ops/oss", body: payload)
            }
            editVisible = false
            OpsToast.success(env, "保存成功")
            await loadOss()
        } catch is CancellationError {
            saving = false
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
        saving = false
    }

    private func copyPlan() {
        guard let plan else { return }
        let planName = plan.str("name") ?? ""
        let current = plan.strOrEmpty("currentVersion").isEmpty ? "—" : plan.strOrEmpty("currentVersion")
        let latest = plan.strOrEmpty("latestVersion")
        var lines = ["\(planName) \(current) → \(latest)", "", "执行步骤"]
        plan.arr("steps").map(\.stringValue).enumerated().forEach { index, step in
            lines.append("\(index + 1). \(step)")
        }
        if let ai = assess, !ai.isNull {
            lines.append("")
            let risk = ai.strOrEmpty("riskLevel").isEmpty ? "—" : ai.strOrEmpty("riskLevel")
            lines.append("AI 评估(风险 \(risk))")
            if let summaryText = ai.str("summary"), !summaryText.isEmpty { lines.append(summaryText) }
            let breaking = ai.arr("breakingChanges").map(\.stringValue).filter { !$0.isEmpty }
            if !breaking.isEmpty {
                lines.append("破坏性变更/迁移点")
                breaking.enumerated().forEach { index, item in lines.append("\(index + 1). \(item)") }
            }
            let migrations = ai.arr("migrationSteps").map(\.stringValue).filter { !$0.isEmpty }
            if !migrations.isEmpty {
                lines.append("迁移/验证步骤")
                migrations.enumerated().forEach { index, item in lines.append("\(index + 1). \(item)") }
            }
        }
        UIPasteboard.general.string = lines.joined(separator: "\n")
        copied = true
    }
}
