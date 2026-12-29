import SwiftUI

struct OpsTraceView: View {
    @Environment(AppEnvironment.self) private var env
    let preset: OpsTracePreset?

    @State private var tid = ""
    @State private var date = ""
    @State private var selectedSources: Set<String> = []
    @State private var selectedLevels: Set<String> = []
    @State private var result: OpsJSON?
    @State private var traceRead = OpsRead()
    private var loading: Bool { traceRead.loading }
    @State private var failed = false

    private let sources = ["access", "server", "thirdparty"]
    private let levels = ["ERROR", "WARN", "INFO", "DEBUG"]

    private func sourceLabel(_ value: String) -> String {
        switch value {
        case "access": return "访问"
        case "server": return "服务端"
        case "thirdparty": return "第三方"
        default: return value
        }
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                CardBox(padding: 12) {
                    VStack(alignment: .leading, spacing: 8) {
                        OpsFilterField(label: "", text: $tid, placeholder: "追踪号 tid(报错提示 [tid:xxx] 里的那串)")
                            .onSubmit { Task { await loadTrace() } }
                        OpsDateField(label: "日期(默认今天)", value: $date)
                        HStack(spacing: 8) {
                            OpsMultiSelect(
                                label: "日志类型",
                                options: sources.map { (sourceLabel($0), $0) },
                                selection: $selectedSources,
                                placeholder: "全部类型"
                            )
                            OpsMultiSelect(
                                label: "日志级别",
                                options: levels.map { ($0, $0) },
                                selection: $selectedLevels,
                                placeholder: "全部级别"
                            )
                        }
                        HStack {
                            Spacer()
                            OpsActionButton(title: "查询", systemImage: "magnifyingglass", primary: true) {
                                Task { await loadTrace() }
                            }
                        }
                    }
                }

                if let result, result.boolOrFalse("truncated") {
                    OpsNotice(text: "结果过多,仅显示前 3000 条", style: .warning)
                }
                if !loading, let result, result.arr("entries").isEmpty {
                    OpsNotice(text: "该日期未找到此 tid 的日志;日志按天滚动保留,试试调整日期", style: .info)
                }
                if let result, !result.arr("entries").isEmpty {
                    Text("共 \(result.int("count") ?? result.arr("entries").count) 条 · \(result.strOrEmpty("date").isEmpty ? (date.isEmpty ? "今天" : date) : result.strOrEmpty("date"))")
                        .font(.footnote)
                        .foregroundStyle(palette.textSecondary)
                }

                if failed {
                    ErrorBanner(message: "日志查询失败") {
                        Task { await loadTrace() }
                    }
                }

                if loading && result == nil {
                    LoadingBlock()
                } else if let entries = result?.arr("entries"), !entries.isEmpty {
                    if loading {
                        HStack(spacing: 6) {
                            ProgressView().tint(palette.brand)
                            Text("加载中…").font(.caption).foregroundStyle(palette.textTertiary)
                        }
                    }
                    LazyVStack(spacing: 10) {
                        ForEach(Array(entries.enumerated()), id: \.offset) { _, entry in
                            traceEntry(entry)
                        }
                    }
                } else if !loading && result == nil && failed == false && !tid.isEmpty {
                    // 未输入足够长度 tid 时 Web 静默不请求
                    EmptyView()
                }
            }
            .ihomyCardList()
        }
        .task(id: preset?.nonce) {
            await applyPreset()
        }
    }

    private func traceEntry(_ entry: OpsJSON) -> some View {
        let palette = env.theme.palette
        let level = entry.strOrEmpty("level").uppercased()
        let source = entry.strOrEmpty("source")
        let borderColor: Color = level == "ERROR" ? Color(hex: 0xB04A3A) : (level == "WARN" ? palette.brand : Color.clear)
        let sourceColor: Color = source == "access" ? palette.brand : (source == "thirdparty" ? palette.green : palette.warning)
        let levelColor: Color = level == "ERROR" ? palette.danger : (level == "WARN" ? palette.warning : palette.textSecondary)

        return HStack(alignment: .top, spacing: 0) {
            Rectangle()
                .fill(borderColor)
                .frame(width: 3)
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 6) {
                    Text(entry.strOrEmpty("time"))
                        .font(.caption2.monospaced())
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                    TagChip(text: sourceLabel(source), tint: sourceColor)
                    TagChip(text: level, tint: levelColor)
                    Spacer(minLength: 4)
                    Button {
                        copyEntry(entry)
                    } label: {
                        Image(systemName: "doc.on.doc")
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                            .frame(width: 26, height: 26)
                            .background(palette.card.opacity(0.75), in: RoundedRectangle(cornerRadius: 7, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("复制这条日志")
                }
                if !entry.strOrEmpty("logger").isEmpty {
                    Text(entry.strOrEmpty("logger"))
                        .font(.caption2)
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(2)
                }
                Text(entry.strOrEmpty("message"))
                    .font(.caption.monospaced())
                    .foregroundStyle(palette.text)
                    .textSelection(.enabled)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 9)
        }
        .background(palette.cardSecondary.opacity(palette.isWarm ? 0.48 : 0.72), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border.opacity(0.55), lineWidth: 1))
    }

    private func copyEntry(_ entry: OpsJSON) {
        let source = entry.strOrEmpty("source")
        let level = entry.strOrEmpty("level")
        let headParts = [entry.strOrEmpty("time"), source.isEmpty ? "" : "[\(source)]", level.isEmpty ? "" : "[\(level)]", entry.strOrEmpty("logger")]
            .filter { !$0.isEmpty }
        let head = headParts.joined(separator: " ")
        let text = head.isEmpty ? entry.strOrEmpty("message") : "\(head)\n\(entry.strOrEmpty("message"))"
        UIPasteboard.general.string = text
        OpsToast.success(env, "已复制")
    }

    private func applyPreset() async {
        guard !Task.isCancelled, let preset, !preset.tid.isEmpty else { return }
        tid = preset.tid
        date = preset.date
        result = nil
        await loadTrace()
    }

    @MainActor
    private func loadTrace() async {
        let trimmed = tid.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !Task.isCancelled else { return }
        failed = false
        guard trimmed.count >= 6 else {
            traceRead.invalidate()
            result = nil
            return
        }
        var query: [String: String] = ["tid": trimmed]
        if !date.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            query["date"] = date.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        if !selectedSources.isEmpty { query["sources"] = selectedSources.sorted().joined(separator: ",") }
        if !selectedLevels.isEmpty { query["levels"] = selectedLevels.sorted().joined(separator: ",") }
        await traceRead.run {
            try await OpsAPI(env: env).get("/ops/logs/trace", query: query)
        } apply: { result = $0 } failure: { _ in
            failed = true
            result = nil
        }
    }
}
