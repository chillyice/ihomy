import SwiftUI
import UIKit

struct ShareFileEntry: Identifiable, Hashable {
    let id = UUID()
    let name: String
    let path: String?
    let size: Int?
}

/// 分享收件箱:展示系统分享扩展刚写入 App Group 的内容,可复制文本或清空。
struct ShareInboxView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var text = ""
    @State private var subject = ""
    @State private var files: [ShareFileEntry] = []
    @State private var skipped = ""
    @State private var receivedAt: Date?
    @State private var infoMessage: String?

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                if receivedAt == nil && text.isEmpty && files.isEmpty {
                    CardBox(padding: 12) {
                        EmptyStateView(icon: "tray.and.arrow.down", title: "暂无最近分享", message: "在系统相册、浏览器或其它 App 中分享到 ihomy,内容会暂存在这里,可复制文本后到对应模块发布。")
                    }
                } else {
                    if let receivedAt {
                        Text("接收于 \(IhomyFormat.dateTime(ISO8601DateFormatter().string(from: receivedAt)))")
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                    if !text.isEmpty || !subject.isEmpty {
                        CardBox(padding: 14) {
                            VStack(alignment: .leading, spacing: 8) {
                                SectionTitle(title: "分享文本", trailing: subject.isEmpty ? nil : subject)
                                Text(text.isEmpty ? "(无文本)" : text)
                                    .font(.subheadline)
                                    .foregroundStyle(palette.text)
                                    .textSelection(.enabled)
                                if !text.isEmpty {
                                    Button {
                                        UIPasteboard.general.string = text
                                        infoMessage = "文本已复制"
                                    } label: {
                                        Label("复制文本", systemImage: "doc.on.doc")
                                            .font(.footnote.weight(.semibold))
                                            .foregroundStyle(palette.brand)
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    }
                    if !files.isEmpty {
                        CardBox(padding: 14) {
                            VStack(alignment: .leading, spacing: 8) {
                                SectionTitle(title: "文件", trailing: "\(files.count) 个")
                                ForEach(files) { file in
                                    HStack(spacing: 8) {
                                        Image(systemName: "doc")
                                            .foregroundStyle(palette.brand)
                                        Text(file.name)
                                            .font(.footnote)
                                            .foregroundStyle(palette.text)
                                            .lineLimit(1)
                                        Spacer(minLength: 4)
                                        if let size = file.size {
                                            Text(ByteCountFormatter.string(fromByteCount: Int64(size), countStyle: .file))
                                                .font(.caption2)
                                                .foregroundStyle(palette.textTertiary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if !skipped.isEmpty {
                        Text(skipped)
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                    Button(role: .destructive) {
                        IhomyShareStore.clear()
                        load()
                    } label: {
                        Text("清空收件箱")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(palette.danger)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                            .background(palette.danger.opacity(0.12), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("分享收件箱")
        .navigationBarTitleDisplayMode(.inline)
        .task { load() }
        .alert("提示", isPresented: Binding(get: { infoMessage != nil }, set: { if !$0 { infoMessage = nil } })) {
            Button("好", role: .cancel) {}
        } message: {
            Text(infoMessage ?? "")
        }
    }

    private func load() {
        guard let payload = IhomyShareStore.read() else {
            text = ""
            subject = ""
            files = []
            skipped = ""
            receivedAt = nil
            return
        }
        text = payload["text"] as? String ?? ""
        subject = payload["subject"] as? String ?? ""
        if let millis = payload["receivedAt"] as? Double {
            receivedAt = Date(timeIntervalSince1970: millis / 1000)
        } else {
            receivedAt = Date()
        }
        files = []
        if let rawFiles = payload["files"] as? [[String: Any]] {
            for raw in rawFiles {
                let name = raw["name"] as? String ?? "文件"
                let path = raw["path"] as? String
                let size = raw["size"] as? Int
                files.append(ShareFileEntry(name: name, path: path, size: size))
            }
        } else if let rawFiles = payload["files"] as? [String] {
            files = rawFiles.map { ShareFileEntry(name: URL(fileURLWithPath: $0).lastPathComponent, path: $0, size: nil) }
        }
        let skippedImages = payload["skippedImages"] as? Int ?? 0
        let skippedDocs = payload["skippedDocs"] as? Int ?? 0
        if skippedImages > 0 || skippedDocs > 0 {
            var parts: [String] = []
            if skippedImages > 0 { parts.append("\(skippedImages) 张图片") }
            if skippedDocs > 0 { parts.append("\(skippedDocs) 个文件") }
            skipped = "已跳过:\(parts.joined(separator: "、"))(可在对应模块内直接上传)"
        } else {
            skipped = ""
        }
    }
}
