import SwiftUI

private struct OpsKadaDetail: Identifiable {
    let id: Int
    let item: OpsJSON
    let content: String
}

struct OpsKadaView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var status = "PENDING"
    @State private var level = ""
    @State private var q = ""
    @State private var records: [OpsJSON] = []
    @State private var total = 0
    @State private var page = 1
    @State private var pageSize = 20
    @State private var listRead = OpsRead()
    private var loading: Bool { listRead.loading }
    @State private var failed = false
    @State private var summary: OpsJSON?
    @State private var detail: OpsKadaDetail?
    @State private var detailLoadingId: Int?
    @State private var summaryRead = OpsRead()
    @State private var detailRead = OpsRead()

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                CardBox(padding: 12) {
                    VStack(alignment: .leading, spacing: 9) {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 6) {
                                OpsSegmentedOptions(
                                    options: [("待审核", "PENDING"), ("已上架", "APPROVED"), ("已驳回", "REJECTED"), ("全部", "")],
                                    selection: Binding(
                                        get: { status },
                                        set: { value in
                                            status = value
                                            Task { await load(1) }
                                        }
                                    )
                                )
                            }
                        }
                        HStack(spacing: 8) {
                            IhomyMenu("危险等级") {
                                IhomyMenuButton("全部危险等级") { level = "" }
                                IhomyMenuButton("安全") { level = "0" }
                                IhomyMenuButton("低风险") { level = "1" }
                                IhomyMenuButton("中风险") { level = "2" }
                                IhomyMenuButton("高风险") { level = "3" }
                            } label: {
                                HStack(spacing: 4) {
                                    Text(levelLabel(Int(level))).font(.caption)
                                    Image(systemName: "chevron.down").font(.caption2)
                                }
                                .foregroundStyle(palette.textSecondary)
                                .padding(.horizontal, 9)
                                .padding(.vertical, 7)
                                .background(palette.cardSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            }
                            OpsFilterField(label: "", text: $q, placeholder: "搜索名称 / 作者 / 说明")
                                .onSubmit { Task { await load(1) } }
                            OpsActionButton(title: "查询", primary: true) {
                                Task { await load(1) }
                            }
                        }
                    }
                }

                HStack(spacing: 20) {
                    summaryItem(label: "待审核", value: summary?.int("pending") ?? 0, danger: true)
                    summaryItem(label: "待审中高风险", value: summary?.int("risky") ?? 0, danger: true)
                    summaryItem(label: "已上架", value: summary?.int("approved") ?? 0, danger: false)
                    summaryItem(label: "已驳回", value: summary?.int("rejected") ?? 0, danger: false)
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 4)

                if failed {
                    ErrorBanner(message: "卡带列表加载失败") {
                        Task { await load(page) }
                    }
                }

                if loading && records.isEmpty {
                    LoadingBlock()
                } else if records.isEmpty && !loading {
                    OpsNotice(text: "暂无待审核卡带", style: .info)
                } else {
                    LazyVStack(spacing: 8) {
                        ForEach(Array(records.enumerated()), id: \.offset) { _, row in
                            kadaRow(row)
                        }
                    }
                }

                if total > pageSize {
                    OpsPaginationBar(current: page, size: pageSize, total: total, sizes: [20, 50, 100]) { nextPage, nextSize in
                        let changed = nextSize != pageSize
                        pageSize = nextSize
                        Task { await load(changed ? 1 : nextPage) }
                    }
                }
            }
            .ihomyCardList()
        }
        .refreshable {
            await load(page)
            await loadSummary()
        }
        .task { await load(1) }
        .task { await loadSummary() }
        .onDisappear { detailRead.invalidate() }
        .sheet(item: $detail) { item in
            OpsKadaDetailSheet(item: item.item, content: item.content) {
                Task {
                    await load(page)
                    await loadSummary()
                }
            }
        }
    }

    private func summaryItem(label: String, value: Int, danger: Bool) -> some View {
        let palette = env.theme.palette
        return VStack(alignment: .leading, spacing: 2) {
            Text("\(value)")
                .font(.title3.weight(.semibold).monospacedDigit())
                .foregroundStyle(danger && value > 0 ? palette.danger : palette.text)
            Text(label)
                .font(.caption2)
                .foregroundStyle(palette.textSecondary)
        }
    }

    private func levelLabel(_ level: Int?) -> String {
        switch level {
        case 0: return "安全"
        case 1: return "低风险"
        case 2: return "中风险"
        case 3: return "高风险"
        default: return "危险等级"
        }
    }

    private func levelColor(_ level: Int?) -> Color {
        let palette = env.theme.palette
        switch level {
        case 0: return palette.green
        case 2: return palette.warning
        case 3: return palette.danger
        default: return palette.brand
        }
    }

    private func statusSpec(_ value: String) -> (String, Color) {
        let palette = env.theme.palette
        switch value {
        case "APPROVED": return ("已上架", palette.green)
        case "REJECTED": return ("已驳回", palette.textSecondary)
        default: return ("待审核", palette.warning)
        }
    }

    private func kadaRow(_ row: OpsJSON) -> some View {
        let palette = env.theme.palette
        let id = row.int("id") ?? 0
        let level = row.int("dangerLevel")
        let statusInfo = statusSpec(row.strOrEmpty("status"))
        let hasLegal = !OpsFormat.jsonList(row.str("legalFlagsJson")).isEmpty
        return VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .top, spacing: 8) {
                Button {
                    Task { await openDetail(id) }
                } label: {
                    Text(row.str("name") ?? "—")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.brand)
                        .multilineTextAlignment(.leading)
                }
                .buttonStyle(.plain)
                Spacer(minLength: 4)
                if detailRead.loading && detailLoadingId == id {
                    ProgressView().controlSize(.small)
                }
                OpsIconButton(systemImage: "eye", label: "查看") {
                    Task { await openDetail(id) }
                }
                if let url = row.str("publishedUrl"), !url.isEmpty {
                    OpsIconButton(systemImage: "link", label: "打开") {
                        opsOpenURL(url)
                    }
                }
            }
            HStack(spacing: 6) {
                TagChip(text: levelLabel(level), tint: levelColor(level))
                TagChip(text: statusInfo.0, tint: statusInfo.1)
                if hasLegal {
                    TagChip(text: "法务命中", tint: palette.danger)
                }
            }
            Text("\(row.strOrEmpty("author").isEmpty ? "—" : row.strOrEmpty("author")) · \(OpsFormat.dateTime(row.str("createdAt")))")
                .font(.caption2)
                .foregroundStyle(palette.textTertiary)
            if let description = row.str("description"), !description.isEmpty {
                Text(description)
                    .font(.caption)
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(2)
            }
        }
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    @MainActor
    private func loadSummary() async {
        await summaryRead.run {
            try await OpsAPI(env: env).get("/ops/kada/snippets/summary")
        } apply: { summary = $0 }
    }

    @MainActor
    private func load(_ target: Int) async {
        guard !Task.isCancelled else { return }
        detailRead.invalidate()
        failed = false
        page = target
        var query = ["current": String(target), "size": String(pageSize)]
        if !status.isEmpty { query["status"] = status }
        if !level.isEmpty { query["level"] = level }
        let keyword = q.trimmingCharacters(in: .whitespacesAndNewlines)
        if !keyword.isEmpty { query["q"] = keyword }
        await listRead.run {
            try await OpsAPI(env: env).page("/ops/kada/snippets", query: query)
        } apply: { value in
            records = value.records
            total = value.total
            page = value.current
        } failure: { _ in
            failed = true
            records = []
            total = 0
        }
    }

    @MainActor
    private func openDetail(_ id: Int) async {
        guard !Task.isCancelled else { return }
        detailLoadingId = id
        await detailRead.run {
            try await OpsAPI(env: env).get("/ops/kada/snippets/\(id)")
        } apply: { value in
            detail = OpsKadaDetail(id: id, item: value.obj("item"), content: value.strOrEmpty("content"))
        } failure: { error in
            OpsToast.error(env, apiMessage(error))
        }
    }
}

private struct OpsKadaDetailSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let item: OpsJSON
    let content: String
    let onChanged: () -> Void

    @State private var note = ""
    @State private var working = false
    @State private var confirm: OpsConfirm?

    private var id: Int { item.int("id") ?? 0 }
    private var name: String { item.str("name") ?? "" }
    private var status: String { item.strOrEmpty("status") }
    private var level: Int? { item.int("dangerLevel") }
    private var legalFlags: [String] { OpsFormat.jsonList(item.str("legalFlagsJson")) }
    private var findings: [String] { OpsFormat.jsonList(item.str("findingsJson")) }
    private var tags: [String] { OpsFormat.jsonList(item.str("tags")) }

    private func levelLabel(_ level: Int?) -> String {
        switch level {
        case 0: return "安全"
        case 1: return "低风险"
        case 2: return "中风险"
        case 3: return "高风险"
        default: return "—"
        }
    }

    private func levelColor(_ level: Int?) -> Color {
        let palette = env.theme.palette
        switch level {
        case 0: return palette.green
        case 2: return palette.warning
        case 3: return palette.danger
        default: return palette.brand
        }
    }

    var body: some View {
        let palette = env.theme.palette
        OpsDetailSheet(title: "卡带详情") {
            VStack(alignment: .leading, spacing: 10) {
                if item.isNull || item.object.isEmpty {
                    LoadingBlock()
                } else {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(name)
                            .font(.headline.weight(.semibold))
                            .foregroundStyle(palette.text)
                        HStack(spacing: 6) {
                            TagChip(text: levelLabel(level), tint: levelColor(level))
                            TagChip(text: status == "APPROVED" ? "已上架" : (status == "REJECTED" ? "已驳回" : "待审核"), tint: status == "APPROVED" ? palette.green : (status == "REJECTED" ? palette.textSecondary : palette.warning))
                        }
                        Text("作者：\(item.strOrEmpty("author").isEmpty ? "—" : item.strOrEmpty("author"))")
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                        Text("#\(id) · \(OpsFormat.dateTime(item.str("createdAt")))")
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                        if !tags.isEmpty {
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 5) {
                                    ForEach(tags, id: \.self) { tag in
                                        TagChip(text: tag)
                                    }
                                }
                            }
                        }
                        if let description = item.str("description"), !description.isEmpty {
                            Text(description)
                                .font(.footnote)
                                .foregroundStyle(palette.textSecondary)
                        }
                    }

                    if !legalFlags.isEmpty {
                        OpsNotice(text: "命中法务关键词，请重点核对是否含违法 / 侮辱 / 侵权内容", style: .danger)
                        VStack(alignment: .leading, spacing: 3) {
                            ForEach(legalFlags, id: \.self) { flag in
                                Text("• \(flag)")
                                    .font(.caption)
                                    .foregroundStyle(palette.danger)
                            }
                        }
                    }

                    Divider().overlay(palette.border.opacity(0.6))
                    Text("机器检查发现")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.text)
                    if findings.isEmpty {
                        Text("未发现风险动作")
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    } else {
                        VStack(alignment: .leading, spacing: 3) {
                            ForEach(findings, id: \.self) { finding in
                                Text("• \(finding)")
                                    .font(.caption)
                                    .foregroundStyle(palette.textSecondary)
                            }
                        }
                    }

                    Text("卡带 JSON（只读）")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(palette.text)
                    ScrollView(.horizontal, showsIndicators: true) {
                        Text(content.isEmpty ? "（空）" : content)
                            .font(.caption.monospaced())
                            .foregroundStyle(palette.text)
                            .textSelection(.enabled)
                            .fixedSize(horizontal: true, vertical: false)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(10)
                    .background(palette.cardSecondary.opacity(palette.isWarm ? 0.36 : 0.55), in: RoundedRectangle(cornerRadius: 10, style: .continuous))

                    VStack(alignment: .leading, spacing: 4) {
                        TextEditor(text: $note)
                            .font(.footnote)
                            .frame(minHeight: 68, maxHeight: 110)
                            .scrollContentBackground(.hidden)
                            .padding(6)
                            .background(palette.cardSecondary.opacity(palette.isWarm ? 0.36 : 0.55), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                            .onChange(of: note) { _, newValue in
                                if newValue.count > 500 { note = String(newValue.prefix(500)) }
                            }
                        HStack {
                            Text("审核备注（驳回 / 下架时建议写明原因）")
                                .font(.caption2)
                                .foregroundStyle(palette.textTertiary)
                            Spacer()
                            Text("\(note.count)/500")
                                .font(.caption2.monospacedDigit())
                                .foregroundStyle(palette.textTertiary)
                        }
                    }

                    if let reviewNote = item.str("reviewNote"), !reviewNote.isEmpty {
                        Text("审核备注：\(reviewNote)")
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                    }

                    Divider().overlay(palette.border.opacity(0.6))
                    HStack(spacing: 8) {
                        OpsActionButton(title: "关闭", disabled: working) { dismiss() }
                        Spacer(minLength: 4)
                        if status != "REJECTED" {
                            OpsActionButton(title: status == "APPROVED" ? "下架" : "驳回", destructive: true, disabled: working) {
                                askReject()
                            }
                        }
                        if status != "APPROVED" {
                            OpsActionButton(title: "通过并上架", primary: true, disabled: working) {
                                askApprove()
                            }
                        }
                    }
                }
            }
        }
        .opsConfirmAlert($confirm)
    }

    private func askApprove() {
        confirm = OpsConfirm(
            title: "通过并上架",
            message: "确认通过「\(name)」并立即上架？上架前会再跑一次机器审核。",
            actionTitle: "通过并上架",
            destructive: false
        ) {
            Task { await approve() }
        }
    }

    private func askReject() {
        let isTakedown = status == "APPROVED"
        confirm = OpsConfirm(
            title: isTakedown ? "下架" : "驳回",
            message: isTakedown ? "确认下架「\(name)」？卡带文件与社区索引会一并移除。" : "确认驳回「\(name)」？可填写备注说明原因。",
            actionTitle: isTakedown ? "下架" : "驳回",
            destructive: true
        ) {
            Task { await reject(isTakedown: isTakedown) }
        }
    }

    @MainActor
    private func approve() async {
        working = true
        do {
            try await OpsAPI(env: env).postVoid("/ops/kada/snippets/\(id)/approve", body: .object(["note": .string(note)]))
            OpsToast.success(env, "已通过并上架")
            dismiss()
            onChanged()
        } catch is CancellationError {
            working = false
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
        working = false
    }

    @MainActor
    private func reject(isTakedown: Bool) async {
        working = true
        do {
            try await OpsAPI(env: env).postVoid("/ops/kada/snippets/\(id)/reject", body: .object(["note": .string(note)]))
            OpsToast.success(env, isTakedown ? "已下架" : "已驳回")
            dismiss()
            onChanged()
        } catch is CancellationError {
            working = false
            return
        } catch {
            OpsToast.error(env, apiMessage(error))
        }
        working = false
    }
}
