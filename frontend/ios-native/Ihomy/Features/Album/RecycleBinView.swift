import SwiftUI

/// 回收站:照片 / 相册 / 视频 / 图书的逻辑删内容,可恢复或彻底删除,超 7 天自动物理清理。
/// 对应 Web `Recycle.vue`。
struct RecycleBinView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var type = "photo"
    @State private var entries: [RecycleEntry] = []
    @State private var loading = false
    @State private var loadFailed = false
    @State private var loadSequence = 0
    @State private var busyIds: Set<Int64> = []
    @State private var clearing = false
    @State private var confirm: RecycleConfirm?
    @State private var toast = AlbumToastState()

    private let types = ["photo", "album", "video", "book"]

    var body: some View {
        let palette = env.theme.palette
        ZStack(alignment: .top) {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    if !mobile && !palette.isWarm {
                        breadcrumb(palette: palette)
                            .padding(.bottom, 12)
                    }
                    toolbar(palette: palette)
                        .padding(.bottom, 12)
                    tabBar(palette: palette)
                        .padding(.bottom, 12)
                    content(palette: palette)
                }
                .padding(.horizontal, mobile ? 12 : 16)
                .padding(.top, 12)
                .padding(.bottom, 28)
                .frame(maxWidth: 1100, alignment: .leading)
                .frame(maxWidth: .infinity)
            }
            .scrollDismissesKeyboard(.immediately)
            .refreshable { await load() }
            .ihomyPageBackground(palette)

            AlbumToastView(state: toast, palette: palette)
                .padding(.top, 8)
                .allowsHitTesting(false)
        }
        .navigationTitle("回收站")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: type) { await load() }
        .onChange(of: type) { _, _ in
            entries = []
            loadFailed = false
        }
        .alert(
            "提示",
            isPresented: Binding(
                get: { confirm != nil },
                set: { if !$0 { confirm = nil } }
            ),
            presenting: confirm
        ) { item in
            Button("取消", role: .cancel) { confirm = nil }
            Button("确定", role: .destructive) {
                Task { await performConfirm(item) }
            }
        } message: { item in
            Text(confirmMessage(item))
        }
    }

    private var mobile: Bool { env.layout.isMobileLayout }

    private func typeLabel(_ value: String) -> String {
        switch value {
        case "album": return "相册"
        case "video": return "视频"
        case "book": return "图书"
        default: return "照片"
        }
    }

    private func confirmMessage(_ item: RecycleConfirm) -> String {
        switch item {
        case .purge(let entry, _):
            return "彻底删除「\(entry.title)」？此操作不可恢复。"
        case .empty(let tab, _):
            return "确定清空「\(tab)」？此操作不可恢复。"
        }
    }

    // MARK: - 面包屑 / 工具栏 / 分类标签

    private func breadcrumb(palette: ThemePalette) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "house.fill")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
            Text("首页")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            Text("/")
                .font(.system(size: 13))
                .foregroundStyle(palette.textTertiary)
            Text("回收站")
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(palette.leafInk)
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .background(palette.card)
        .overlay(alignment: .bottom) {
            Rectangle()
                .fill(palette.border)
                .frame(height: 1)
        }
        .padding(.horizontal, -16)
        .padding(.top, -12)
        .padding(.bottom, -2)
    }

    @ViewBuilder
    private func toolbar(palette: ThemePalette) -> some View {
        let base = HStack(alignment: .center, spacing: 12) {
            Text("回收站内容保留 7 天，超期将自动彻底删除")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .lineSpacing(2)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 0)
            if !entries.isEmpty {
                Button {
                    confirm = .empty(tab: typeLabel(type), type: type)
                } label: {
                    HStack(spacing: 5) {
                        if clearing {
                            ProgressView()
                                .controlSize(.small)
                                .tint(palette.danger)
                                .scaleEffect(0.72)
                                .frame(width: 12, height: 12)
                        }
                        Text("清空此分类")
                    }
                }
                .buttonStyle(AlbumButtonStyle(palette: palette, kind: .dangerPlain, compact: true))
                .disabled(clearing)
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            if palette.isWarm {
                WarmPaperHeaderBackground(palette: palette)
            } else {
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .fill(palette.card)
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
            }
        }

        if palette.isWarm {
            base.warmShadow(palette)
        } else {
            base
        }
    }

    private func tabBar(palette: ThemePalette) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                ForEach(types, id: \.self) { value in
                    Button {
                        type = value
                    } label: {
                        Text(typeLabel(value))
                            .font(.system(size: 14, weight: type == value ? .medium : .regular))
                            .foregroundStyle(type == value ? palette.brand : palette.textSecondary)
                            .padding(.horizontal, 16)
                            .frame(height: 40)
                            .overlay(alignment: .bottom) {
                                if type == value {
                                    Rectangle()
                                        .fill(palette.leaf)
                                        .frame(height: 2)
                                }
                            }
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(type == value ? [.isSelected] : [])
                }
                Spacer(minLength: 0)
            }
            Rectangle()
                .fill(palette.border)
                .frame(height: 1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    // MARK: - 列表

    @ViewBuilder
    private func content(palette: ThemePalette) -> some View {
        if loading && entries.isEmpty {
            HStack {
                Spacer()
                ProgressView()
                    .controlSize(.regular)
                    .tint(palette.brand)
                Spacer()
            }
            .frame(minHeight: 160)
            .padding(.vertical, 20)
        } else if loadFailed && entries.isEmpty {
            AlbumLoadErrorView {
                Task { await load() }
            }
        } else if entries.isEmpty {
            emptyBlock(palette: palette)
        } else {
            let minWidth: CGFloat = mobile ? 150 : 200
            LazyVGrid(
                columns: [GridItem(.adaptive(minimum: minWidth, maximum: .infinity), spacing: 16, alignment: .top)],
                alignment: .leading,
                spacing: 16
            ) {
                ForEach(entries) { entry in
                    card(entry, palette: palette)
                }
            }
            .overlay {
                if loading {
                    ZStack {
                        Color.black.opacity(0.001)
                        ProgressView()
                            .controlSize(.regular)
                            .tint(palette.brand)
                    }
                }
            }
        }
    }

    private func emptyBlock(palette: ThemePalette) -> some View {
        VStack(spacing: 10) {
            Image(systemName: "tray")
                .font(.system(size: 36, weight: .light))
                .foregroundStyle(palette.textTertiary)
            Text("回收站是空的")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 46)
    }

    @ViewBuilder
    private func card(_ entry: RecycleEntry, palette: ThemePalette) -> some View {
        let busy = busyIds.contains(entry.id)
        let shape = RoundedRectangle(cornerRadius: 16, style: .continuous)
        let base = VStack(spacing: 0) {
            Color.clear
                .aspectRatio(4 / 3, contentMode: .fit)
                .overlay {
                    if let url = entry.url, !url.isEmpty {
                        AlbumThumbnailView(url: url, alt: entry.title, size: 48, publicAccess: false)
                    } else {
                        ZStack {
                            Color(red: 31 / 255, green: 58 / 255, blue: 95 / 255).opacity(0.06)
                            Image(systemName: "photo")
                                .font(.system(size: 26))
                                .foregroundStyle(palette.textSecondary)
                        }
                    }
                }
                .clipped()

            VStack(alignment: .leading, spacing: 4) {
                Text(entry.title)
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                    .truncationMode(.tail)
                Text("删除时间：\(AlbumDate.dateTime(entry.deletedAt))")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
                    .truncationMode(.tail)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.top, 10)
            .padding(.horizontal, 14)

            HStack(spacing: 6) {
                Spacer(minLength: 0)
                Button {
                    Task { await restore(entry, type: type) }
                } label: {
                    HStack(spacing: 4) {
                        if busy {
                            ProgressView()
                                .controlSize(.small)
                                .tint(palette.brand)
                                .scaleEffect(0.65)
                                .frame(width: 10, height: 10)
                        }
                        Text("恢复")
                    }
                }
                .buttonStyle(AlbumButtonStyle(palette: palette, kind: .ghost, compact: true))
                .disabled(busy)

                Button {
                    guard !busy else { return }
                    confirm = .purge(entry, type: type)
                } label: {
                    HStack(spacing: 4) {
                        if busy {
                            ProgressView()
                                .controlSize(.small)
                                .tint(palette.danger)
                                .scaleEffect(0.65)
                                .frame(width: 10, height: 10)
                        }
                        Text("彻底删除")
                    }
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(palette.danger)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 6)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(busy)
            }
            .padding(.top, 8)
            .padding(.horizontal, 12)
            .padding(.bottom, 12)
        }
        .background {
            if palette.isWarm {
                WarmPaperSurfaceBackground(palette: palette)
            } else {
                palette.card
            }
        }
        .clipShape(shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))

        if palette.isWarm {
            base.warmShadow(palette)
        } else {
            base
        }
    }

    // MARK: - 请求

    @MainActor
    private func load() async {
        loadSequence += 1
        let sequence = loadSequence
        let requestedType = type
        loading = true
        loadFailed = false
        defer {
            if sequence == loadSequence {
                loading = false
            }
        }
        do {
            let list: [RecycleEntry] = try await env.api.get(
                "/recycle/list",
                query: [URLQueryItem(name: "type", value: requestedType)]
            )
            guard sequence == loadSequence else { return }
            entries = list
        } catch {
            if sequence == loadSequence {
                loadFailed = true
                toast.show(apiMessage(error), style: .error)
            }
        }
    }

    @MainActor
    private func restore(_ entry: RecycleEntry, type targetType: String) async {
        guard !busyIds.contains(entry.id) else { return }
        busyIds.insert(entry.id)
        defer { busyIds.remove(entry.id) }
        do {
            try await env.api.postVoid(
                "/recycle/\(entry.id)/restore",
                query: [URLQueryItem(name: "type", value: targetType)],
                body: EmptyBody()
            )
            toast.show("已恢复", style: .success)
            await load()
        } catch {
            toast.show(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func purge(_ entry: RecycleEntry, type targetType: String) async {
        guard !busyIds.contains(entry.id) else { return }
        busyIds.insert(entry.id)
        defer { busyIds.remove(entry.id) }
        do {
            try await env.api.deleteVoid(
                "/recycle/\(entry.id)",
                query: [URLQueryItem(name: "type", value: targetType)]
            )
            toast.show("已彻底删除", style: .success)
            await load()
        } catch {
            toast.show(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func emptyAll(type targetType: String) async {
        guard !clearing else { return }
        clearing = true
        defer { clearing = false }
        do {
            let _: RecycleEmptyResult = try await env.api.delete(
                "/recycle/empty",
                query: [URLQueryItem(name: "type", value: targetType)]
            )
            toast.show("已清空", style: .success)
            await load()
        } catch {
            toast.show(apiMessage(error), style: .error)
        }
    }

    @MainActor
    private func performConfirm(_ item: RecycleConfirm) async {
        confirm = nil
        switch item {
        case .purge(let entry, let targetType):
            await purge(entry, type: targetType)
        case .empty(_, let targetType):
            await emptyAll(type: targetType)
        }
    }
}

private enum RecycleConfirm {
    case purge(RecycleEntry, type: String)
    case empty(tab: String, type: String)
}
