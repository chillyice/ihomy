import SwiftUI

struct OpsServerView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var server: OpsJSON?
    @State private var serverRead = OpsRead()
    @State private var silentRefresh = false
    private var loading: Bool { serverRead.loading && !silentRefresh }
    @State private var failed = false
    @State private var autoRefresh = true

    private let columns = [
        GridItem(.flexible(), spacing: 10),
        GridItem(.flexible(), spacing: 10)
    ]

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                OpsNotice(text: "服务器与运行环境的实时状态;本页打开时每 5 秒自动刷新。")

                CardBox(padding: 14) {
                    HStack(spacing: 8) {
                        OpsActionButton(title: loading ? "刷新中…" : "刷新", systemImage: "arrow.clockwise", disabled: loading) {
                            Task { await load(silent: false) }
                        }
                        Toggle(isOn: $autoRefresh) {
                            Text("自动刷新(每 5 秒)")
                                .font(.footnote)
                                .foregroundStyle(palette.textSecondary)
                        }
                        .labelsHidden()
                        Text("自动刷新(每 5 秒)")
                            .font(.caption)
                            .foregroundStyle(palette.textSecondary)
                        Spacer(minLength: 0)
                    }
                    HStack(spacing: 12) {
                        Text("采集时间 \(OpsFormat.dateTime(server?.str("time")))")
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                        Spacer(minLength: 0)
                        Text("版本 \(AppConfig.appVersion)")
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                    .padding(.top, 8)
                }

                if failed {
                    ErrorBanner(message: "服务器状态加载失败") {
                        Task { await load(silent: false) }
                    }
                }

                if loading && server == nil {
                    LoadingBlock()
                }

                if let server {
                    let os = server.obj("os")
                    let jvm = server.obj("jvm")
                    LazyVGrid(columns: columns, spacing: 10) {
                        OpsMetricCard(
                            label: "CPU 使用率",
                            value: OpsFormat.pct(os.double("cpuProcess")),
                            tint: usageColor(os.double("cpuProcess") ?? 0),
                            fraction: (os.double("cpuProcess") ?? 0) / 100,
                            detail: "系统 CPU \(OpsFormat.pct(os.double("cpuSystem")))"
                        )
                        OpsMetricCard(
                            label: "物理内存",
                            value: "\(OpsFormat.mb(os.double("memUsed"))) MB",
                            tint: usageColor(memoryRatio(os)),
                            fraction: memoryRatio(os),
                            detail: "总量 \(OpsFormat.mb(os.double("memTotal"))) MB"
                        )
                        OpsMetricCard(
                            label: "堆内存已用",
                            value: "\(OpsFormat.mb(jvm.double("heapUsed"))) MB",
                            tint: usageColor(heapRatio(jvm)),
                            fraction: heapRatio(jvm),
                            detail: "堆内存上限 \(OpsFormat.mb(jvm.double("heapMax"))) MB"
                        )
                        OpsMetricCard(
                            label: "线程数",
                            value: "\(jvm.int("threads") ?? 0)",
                            detail: "峰值线程 \(jvm.int("peakThreads") ?? 0)"
                        )
                        OpsMetricCard(
                            label: "GC 回收",
                            value: "\(jvm.int("gcCount") ?? 0)",
                            detail: "GC 回收耗时 \(OpsFormat.ms(jvm.double("gcTimeMs")))"
                        )
                    }

                    jvmCard(jvm)
                    osCard(server, os: os)
                    diskCard(server.arr("disks"))
                }
            }
            .ihomyCardList()
        }
        .refreshable { await load(silent: false) }
        .task(id: autoRefresh) {
            await load(silent: server != nil)
            guard autoRefresh else { return }
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 5_000_000_000)
                if Task.isCancelled { break }
                await load(silent: true)
            }
        }
    }

    private func jvmCard(_ jvm: OpsJSON) -> some View {
        let palette = env.theme.palette
        let gcRows = jvm.arr("gc")
        return OpsCardBox(title: "JVM", subtitle: "运行时") {
            VStack(alignment: .leading, spacing: 7) {
                OpsKeyValueRow(label: "Java 版本", value: jvm.strOrEmpty("javaVersion"))
                OpsKeyValueRow(label: "PID", value: jvm.int("pid").map(String.init) ?? "—")
                OpsKeyValueRow(label: "堆内存已用", value: "\(OpsFormat.mb(jvm.double("heapUsed"))) MB")
                OpsKeyValueRow(label: "堆内存上限", value: "\(OpsFormat.mb(jvm.double("heapMax"))) MB")
                OpsKeyValueRow(label: "非堆(元空间)已用", value: "\(OpsFormat.mb(jvm.double("nonHeapUsed"))) MB")
                OpsKeyValueRow(label: "线程数", value: "\(jvm.int("threads") ?? 0) / 峰值 \(jvm.int("peakThreads") ?? 0)")
                OpsKeyValueRow(label: "运行时长", value: OpsFormat.uptime(jvm.double("uptimeSec")))
                OpsKeyValueRow(label: "启动时间", value: OpsFormat.dateTime(jvm.str("startTime")))
            }
            if !gcRows.isEmpty {
                Divider().overlay(palette.border.opacity(0.6)).padding(.vertical, 10)
                Text("GC 回收")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(palette.textSecondary)
                    .padding(.bottom, 4)
                VStack(spacing: 0) {
                    HStack(spacing: 8) {
                        Text("回收器").font(.caption2).foregroundStyle(palette.textTertiary).frame(maxWidth: .infinity, alignment: .leading)
                        Text("次数").font(.caption2).foregroundStyle(palette.textTertiary).frame(width: 64, alignment: .trailing)
                        Text("耗时").font(.caption2).foregroundStyle(palette.textTertiary).frame(width: 84, alignment: .trailing)
                    }
                    .padding(.vertical, 4)
                    ForEach(Array(gcRows.enumerated()), id: \.offset) { _, row in
                        HStack(spacing: 8) {
                            Text(row.strOrEmpty("name")).font(.caption).foregroundStyle(palette.text).frame(maxWidth: .infinity, alignment: .leading)
                            Text("\(row.int("count") ?? 0)").font(.caption.monospacedDigit()).foregroundStyle(palette.textSecondary).frame(width: 64, alignment: .trailing)
                            Text(OpsFormat.ms(row.double("timeMs"))).font(.caption.monospacedDigit()).foregroundStyle(palette.textSecondary).frame(width: 84, alignment: .trailing)
                        }
                        .padding(.vertical, 5)
                        .overlay(alignment: .top) { Divider().overlay(palette.border.opacity(0.45)) }
                    }
                }
            }
        }
    }

    private func osCard(_ server: OpsJSON, os: OpsJSON) -> some View {
        let system = "\(os.strOrEmpty("name")) (\(os.strOrEmpty("arch")))"
        return OpsCardBox(title: "操作系统", subtitle: "运行环境") {
            VStack(alignment: .leading, spacing: 7) {
                OpsKeyValueRow(label: "系统", value: system)
                OpsKeyValueRow(label: "CPU 核数", value: "\(os.int("cores") ?? 0)")
                OpsKeyValueRow(label: "系统负载", value: OpsFormat.load(os.double("loadAvg")))
                OpsKeyValueRow(label: "进程 CPU", value: OpsFormat.pct(os.double("cpuProcess")))
                OpsKeyValueRow(label: "系统 CPU", value: OpsFormat.pct(os.double("cpuSystem")))
                OpsKeyValueRow(label: "物理内存", value: "\(OpsFormat.mb(os.double("memUsed"))) / \(OpsFormat.mb(os.double("memTotal"))) MB")
                OpsKeyValueRow(label: "采集时间", value: OpsFormat.dateTime(server.str("time")))
            }
        }
    }

    private func diskCard(_ disks: [OpsJSON]) -> some View {
        let palette = env.theme.palette
        return OpsCardBox(title: "磁盘") {
            if disks.isEmpty {
                EmptyStateView(icon: "externaldrive", title: "暂无磁盘信息")
            } else {
                VStack(spacing: 0) {
                    HStack(spacing: 8) {
                        Text("挂载点").font(.caption2).foregroundStyle(palette.textTertiary).frame(maxWidth: .infinity, alignment: .leading)
                        Text("类型").font(.caption2).foregroundStyle(palette.textTertiary).frame(width: 54, alignment: .leading)
                        Text("使用率").font(.caption2).foregroundStyle(palette.textTertiary).frame(width: 76, alignment: .trailing)
                    }
                    .padding(.vertical, 4)

                    ForEach(Array(disks.enumerated()), id: \.offset) { _, disk in
                        let percent = disk.double("usedPercent") ?? 0
                        let color: Color = percent >= 90 ? palette.danger : (percent >= 70 ? palette.warning : palette.brand)
                        VStack(alignment: .leading, spacing: 5) {
                            HStack(spacing: 8) {
                                Text(disk.strOrEmpty("path"))
                                    .font(.caption.monospaced())
                                    .foregroundStyle(palette.text)
                                    .lineLimit(1)
                                    .truncationMode(.middle)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                Text(disk.strOrEmpty("type"))
                                    .font(.caption2)
                                    .foregroundStyle(palette.textSecondary)
                                    .frame(width: 54, alignment: .leading)
                                Text(String(format: "%.1f%%", percent))
                                    .font(.caption.monospacedDigit().weight(.medium))
                                    .foregroundStyle(color)
                                    .frame(width: 76, alignment: .trailing)
                            }
                            GeometryReader { geo in
                                ZStack(alignment: .leading) {
                                    Capsule().fill(palette.line.opacity(palette.isWarm ? 0.9 : 0.4))
                                    Capsule().fill(color)
                                        .frame(width: max(0, min(1, percent / 100)) * geo.size.width)
                                }
                            }
                            .frame(height: 5)
                            Text("\(OpsFormat.mb(disk.double("free"))) MB 可用 / \(OpsFormat.mb(disk.double("total"))) MB")
                                .font(.caption2)
                                .foregroundStyle(palette.textTertiary)
                        }
                        .padding(.vertical, 8)
                        .overlay(alignment: .top) { Divider().overlay(palette.border.opacity(0.45)) }
                    }
                }
            }
        }
    }

    private func usageColor(_ value: Double) -> Color {
        let palette = env.theme.palette
        if value >= 90 { return palette.danger }
        if value >= 70 { return palette.warning }
        return palette.brand
    }

    private func memoryRatio(_ os: OpsJSON) -> Double {
        let used = os.double("memUsed") ?? 0
        let total = os.double("memTotal") ?? 0
        guard total > 0 else { return 0 }
        return used / total
    }

    private func heapRatio(_ jvm: OpsJSON) -> Double {
        let used = jvm.double("heapUsed") ?? 0
        let maxValue = jvm.double("heapMax") ?? 0
        guard maxValue > 0 else { return 0 }
        return used / maxValue
    }

    @MainActor
    private func load(silent: Bool) async {
        guard !Task.isCancelled, !silent || !serverRead.loading else { return }
        silentRefresh = silent
        if !silent { failed = false }
        await serverRead.run {
            try await OpsAPI(env: env).get("/ops/server")
        } apply: { value in
            server = value
            failed = false
        } failure: { _ in
            if !silent { failed = true }
        }
    }
}
