import SwiftUI

/// 回收站:照片 / 相册 / 视频 / 图书共用,保留 7 天后由服务端清理。
struct RecycleBinView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var type = "photo"
    @State private var entries: [RecycleEntry] = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var pendingPurge: RecycleEntry?
    @State private var confirmEmpty = false
    @State private var busyIds: Set<Int64> = []

    private let types = ["photo", "album", "video", "book"]

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                Picker("类型", selection: $type) {
                    ForEach(types, id: \.self) { value in
                        Text(typeLabel(value)).tag(value)
                    }
                }
                .pickerStyle(.segmented)

                if let errorText {
                    ErrorBanner(message: errorText) { Task { await load() } }
                }
                if loading && entries.isEmpty {
                    LoadingBlock()
                } else if entries.isEmpty && errorText == nil {
                    EmptyStateView(icon: "trash", title: "回收站是空的", message: "删除的\(typeLabel(type))会在这里保留 7 天。")
                } else {
                    ForEach(entries) { entry in
                        card(entry, palette: palette)
                    }
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("回收站")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button(role: .destructive) {
                    confirmEmpty = true
                } label: {
                    Image(systemName: "trash.slash")
                }
                .disabled(entries.isEmpty)
                .accessibilityLabel("清空回收站")
            }
        }
        .task(id: type) { await load() }
        .refreshable { await load() }
        .confirmationDialog("彻底删除这项内容？删除后无法恢复。", isPresented: Binding(get: { pendingPurge != nil }, set: { if !$0 { pendingPurge = nil } }), titleVisibility: .visible, presenting: pendingPurge) { entry in
            Button("彻底删除", role: .destructive) { Task { await purge(entry) } }
            Button("取消", role: .cancel) {}
        }
        .confirmationDialog("确定清空\(typeLabel(type))回收站？此操作无法恢复。", isPresented: $confirmEmpty, titleVisibility: .visible) {
            Button("清空", role: .destructive) { Task { await emptyAll() } }
            Button("取消", role: .cancel) {}
        }
    }

    private func typeLabel(_ value: String) -> String {
        switch value {
        case "album": return "相册"
        case "video": return "视频"
        case "book": return "图书"
        default: return "照片"
        }
    }

    private func card(_ entry: RecycleEntry, palette: ThemePalette) -> some View {
        CardBox(padding: 12) {
            HStack(spacing: 12) {
                if let url = entry.url, !url.isEmpty {
                    RemoteImage(path: url, thumbnail: true)
                        .frame(width: 64, height: 64)
                        .clipped()
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                } else {
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .fill(palette.backgroundSecondary)
                        .frame(width: 64, height: 64)
                        .overlay(Image(systemName: "photo").foregroundStyle(palette.textTertiary))
                }
                VStack(alignment: .leading, spacing: 4) {
                    Text(entry.title)
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                    if let deletedAt = entry.deletedAt {
                        Text("删除于 \(IhomyFormat.dateTime(deletedAt))")
                            .font(.caption)
                            .foregroundStyle(palette.textTertiary)
                    }
                    HStack(spacing: 14) {
                        if busyIds.contains(entry.id) {
                            ProgressView().controlSize(.small)
                        } else {
                            Button("恢复") { Task { await restore(entry) } }
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(palette.brand)
                            Button("彻底删除") { pendingPurge = entry }
                                .font(.footnote.weight(.semibold))
                                .foregroundStyle(palette.danger)
                        }
                    }
                    .padding(.top, 2)
                }
                Spacer(minLength: 0)
            }
        }
    }

    private func load() async {
        loading = true
        errorText = nil
        defer { loading = false }
        do {
            entries = try await env.api.get("/recycle/list", query: [URLQueryItem(name: "type", value: type)])
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func restore(_ entry: RecycleEntry) async {
        busyIds.insert(entry.id)
        defer { busyIds.remove(entry.id) }
        do {
            try await env.api.postVoid("/recycle/\(entry.id)/restore", query: [URLQueryItem(name: "type", value: type)], body: EmptyBody())
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func purge(_ entry: RecycleEntry) async {
        busyIds.insert(entry.id)
        defer { busyIds.remove(entry.id) }
        do {
            try await env.api.deleteVoid("/recycle/\(entry.id)", query: [URLQueryItem(name: "type", value: type)])
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func emptyAll() async {
        do {
            let _: RecycleEmptyResult = try await env.api.delete("/recycle/empty", query: [URLQueryItem(name: "type", value: type)])
            await load()
        } catch {
            errorText = apiMessage(error)
        }
    }
}
