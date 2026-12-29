import SwiftUI

struct PhotoTransferDetails: View {
    let backup: PhotoBackupManager
    @Environment(AppEnvironment.self) private var env
    @State private var visible = 5

    var body: some View {
        let queue = backup.queue
        if !env.session.isReview, env.session.familyScopeKey == backup.scope {
            ForEach(Array(queue.transfers.keys.sorted { $0.uuidString < $1.uuidString }.enumerated()), id: \.element) { index, id in
                let progress = backup.progress[id]
                let sent = ByteCountFormatter.string(fromByteCount: progress?.sent ?? 0, countStyle: .file)
                let hint = progress?.percent.map { $0 == 100 ? "等待确认" : "\($0)%" } ?? sent
                LabeledContent("上传 \(index + 1)", value: hint)
                    .font(.subheadline.monospacedDigit())
                if let percent = progress?.percent {
                    ProgressView(value: Double(percent), total: 100).tint(env.theme.palette.brand)
                }
            }
            if !queue.failures.isEmpty {
                DisclosureGroup("查看失败项（\(queue.failures.count)）") {
                    let failed = queue.failures.keys.sorted()
                    ForEach(Array(failed.prefix(visible).enumerated()), id: \.element) { index, asset in
                        VStack(alignment: .leading, spacing: 4) {
                            Text("照片 \(index + 1)").font(.subheadline)
                            Text(message(queue.failures[asset])).font(.footnote).foregroundStyle(env.theme.palette.textSecondary)
                            Button("重试这张") { backup.retry(asset) }
                                .disabled(queue.suspended == true || backup.scanning)
                        }.frame(maxWidth: .infinity, alignment: .leading)
                    }
                    if visible < failed.count { Button("查看更多") { visible += 10 } }
                }
            }
            Button(queue.suspended == true ? "继续备份" : "暂停备份") {
                backup.setSuspended(queue.suspended != true)
            }
        }
    }

    private func message(_ reason: String?) -> String {
        if reason?.contains("登录") == true { return "请重新登录后重试。" }
        if reason?.contains("权限") == true { return "请检查照片访问权限。" }
        if reason?.contains("网络") == true { return "连接中断，请检查网络。" }
        return "读取或上传未确认，可单独重试。"
    }
}
