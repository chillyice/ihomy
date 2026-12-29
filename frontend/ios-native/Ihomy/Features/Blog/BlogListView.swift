import SwiftUI

/// 对齐 Web 多栏排版，卡片不切断，按实际高度确定由左列换到右列的位置。
struct BlogColumns: Layout {
    private let gap: CGFloat = 16

    nonisolated static func split(_ heights: [CGFloat], gap: CGFloat) -> Int {
        guard heights.count > 1 else { return heights.count }
        let total = heights.reduce(0, +) + gap * CGFloat(heights.count - 2)
        var left: CGFloat = 0
        var best = CGFloat.infinity
        var split = 1
        for index in 0..<(heights.count - 1) {
            left += heights[index] + (index == 0 ? 0 : gap)
            let taller = max(left, total - left)
            if taller <= best {
                best = taller
                split = index + 1
            }
        }
        return split
    }

    private func positions(_ width: CGFloat, _ views: Subviews) -> (CGFloat, [CGPoint], CGFloat) {
        let column = max(0, (width - gap) / 2)
        let proposal = ProposedViewSize(width: column, height: nil)
        let heights = views.map { $0.sizeThatFits(proposal).height }
        let split = Self.split(heights, gap: gap)
        var used: [CGFloat] = [0, 0]
        var points: [CGPoint] = []
        for index in heights.indices {
            let side = index < split ? 0 : 1
            let y = used[side] + (index == 0 || index == split ? 0 : gap)
            points.append(CGPoint(x: side == 0 ? 0 : column + gap, y: y))
            used[side] = y + heights[index]
        }
        return (column, points, max(used[0], used[1]))
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let proposed = proposal.replacingUnspecifiedDimensions().width
        let width = proposed.isFinite ? proposed : 0
        return CGSize(width: width, height: positions(width, subviews).2)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let (column, points, _) = positions(bounds.width, subviews)
        for (index, point) in points.enumerated() {
            subviews[index].place(at: CGPoint(x: bounds.minX + point.x, y: bounds.minY + point.y),
                                  anchor: .topLeading, proposal: ProposedViewSize(width: column, height: nil))
        }
    }
}

private struct BlogCategoryDialogState: Identifiable {
    let id = UUID()
    let mode: String // add / edit
    let categoryId: Int64?
    var name: String
    var parentId: Int64?
    let oldPath: String?
}

private struct BlogDeleteCategoryState: Identifiable {
    let id = UUID()
    let categoryId: Int64
    let name: String
    let path: String
    let blogCount: Int
    var mode: String = "move"
}

/// 博客列表：搜索、分类树、标签、排序、分类管理、删除与新建入口。
/// 暖居为两列杂志瀑布流，其他主题为横向列表卡片；窄屏工具栏折叠为菜单。
struct BlogListView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var posts: [BlogPost] = []
    @State private var categoryCounts: [BlogCategoryItem] = []
    @State private var categories: [BlogCategoryItem] = []
    @State private var activeCategory = ""
    @State private var activeTag = ""
    @State private var searchKeyword = ""
    @State private var sortBy = "recent"
    @State private var expanded: Set<String> = []
    @State private var loading = false
    @State private var errorText: String?
    @State private var refreshToken = 0
    @State private var route: BlogListRoute?
    @State private var categoryDialog: BlogCategoryDialogState?
    @State private var deleteCategoryDialog: BlogDeleteCategoryState?
    @State private var deleteBlogTarget: BlogPost?
    @State private var actionError: String?
    @State private var savingCategory = false

    private var allTags: [String] {
        var seen: Set<String> = []
        var result: [String] = []
        for post in posts {
            for tag in BlogFormat.tags(post) where !seen.contains(tag) {
                seen.insert(tag)
                result.append(tag)
            }
        }
        return result
    }

    private var filteredPosts: [BlogPost] {
        var list = posts
        if !activeTag.isEmpty {
            list = list.filter { BlogFormat.tags($0).contains(activeTag) }
        }
        if sortBy == "views" {
            list.sort { ($0.viewCount ?? 0) > ($1.viewCount ?? 0) }
        }
        return list
    }

    private var totalCatCount: Int {
        categoryCounts.reduce(0) { $0 + ($1.cnt ?? 0) }
    }

    private var showSidePanel: Bool {
        !env.layout.isMobileLayout && env.layout.size.width >= 1400 && (!categoryCounts.isEmpty || env.session.isLoggedIn)
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                toolbar(palette: palette)
                if let errorText {
                    ErrorBanner(message: errorText) { refreshToken += 1 }
                }
                if let actionError {
                    ErrorBanner(message: actionError) { self.actionError = nil }
                }
                if loading && posts.isEmpty {
                    LoadingBlock()
                } else if posts.isEmpty && !loading {
                    emptyView(palette: palette)
                } else {
                    HStack(alignment: .top, spacing: 20) {
                        if showSidePanel {
                            categorySidePanel(palette: palette)
                                .frame(width: 220)
                        }
                        blogContent(palette: palette)
                    }
                }
            }
            .padding(.horizontal, env.layout.isMobileLayout ? 12 : 22)
            .padding(.top, 12)
            .padding(.bottom, 28)
            .frame(maxWidth: 1180)
            .frame(maxWidth: .infinity)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("博客")
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { refreshToken += 1 }
        .task(id: refreshToken) { await loadAll() }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    refreshToken += 1
                } label: {
                    if loading && !posts.isEmpty {
                        ProgressView().controlSize(.small)
                    } else {
                        Image(systemName: "arrow.clockwise")
                    }
                }
                .accessibilityLabel("刷新")
            }
        }
        .navigationDestination(item: $route) { target in
            switch target {
            case .detail(let id):
                BlogDetailView(blogId: String(id), onChanged: { refreshToken += 1 })
            case .edit(let id):
                BlogEditView(blogId: id.map { String($0) }, onSaved: { refreshToken += 1 })
            }
        }
        .sheet(item: $categoryDialog) { state in
            categoryDialogSheet(state, palette: palette)
        }
        .sheet(item: $deleteCategoryDialog) { state in
            deleteCategorySheet(state, palette: palette)
        }
        .alert("确定删除这篇博客？", isPresented: Binding(
            get: { deleteBlogTarget != nil },
            set: { if !$0 { deleteBlogTarget = nil } }
        )) {
            Button("取消", role: .cancel) { deleteBlogTarget = nil }
            Button("删除", role: .destructive) {
                if let post = deleteBlogTarget {
                    deleteBlogTarget = nil
                    Task { await removeBlog(post) }
                }
            }
        }
    }

    // MARK: - 工具栏

    private func toolbar(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                HStack(spacing: 6) {
                    Image(systemName: "magnifyingglass")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textTertiary)
                    TextField("搜索标题/内容", text: $searchKeyword)
                        .font(.system(size: 13))
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .submitLabel(.search)
                        .onSubmit { refreshToken += 1 }
                    if !searchKeyword.isEmpty {
                        Button {
                            searchKeyword = ""
                            refreshToken += 1
                        } label: {
                            Image(systemName: "xmark.circle.fill").font(.system(size: 13)).foregroundStyle(palette.textTertiary)
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 7)
                .background(palette.card.opacity(0.8), in: RoundedRectangle(cornerRadius: 9))
                .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
                .frame(maxWidth: env.layout.isMobileLayout ? .infinity : 240)

                if !env.layout.isMobileLayout {
                    categoryFilterMenu(palette: palette)
                }
                if !allTags.isEmpty {
                    tagFilterMenu(palette: palette)
                }
                Button {
                    sortBy = sortBy == "recent" ? "views" : "recent"
                } label: {
                    HStack(spacing: 3) {
                        Image(systemName: sortBy == "recent" ? "chevron.down" : "chevron.up")
                            .font(.system(size: 9, weight: .bold))
                        Text(sortBy == "recent" ? "NEW" : "MOST")
                            .font(.system(size: 11, weight: .bold))
                    }
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 56, height: 28)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(sortBy == "recent" ? "最新发布" : "浏览最多")

                Text("\(filteredPosts.count) 篇")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary.opacity(0.8))
                    .lineLimit(1)

                Spacer(minLength: 0)

                if env.session.isLoggedIn {
                    if !showSidePanel {
                        Button {
                            categoryDialog = BlogCategoryDialogState(mode: "add", categoryId: nil, name: "", parentId: nil, oldPath: nil)
                        } label: {
                            Image(systemName: "folder.badge.plus")
                                .font(.system(size: 15))
                                .foregroundStyle(palette.textSecondary)
                                .frame(width: 30, height: 30)
                                .background(palette.cardSecondary.opacity(0.7), in: Circle())
                        }
                        .accessibilityLabel("管理分类")
                    }
                    BlogActionButton(title: "写博客", icon: "square.and.pencil", primary: true) {
                        route = .edit(nil)
                    }
                }
            }

            if env.layout.isMobileLayout {
                HStack(spacing: 8) {
                    categoryFilterMenu(palette: palette)
                    if !allTags.isEmpty { tagFilterMenu(palette: palette) }
                    Spacer(minLength: 0)
                }
            }
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            if palette.isWarm {
                WarmPaperHeaderBackground(palette: palette)
            } else {
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .fill(palette.card)
                    .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(palette.border, lineWidth: 1))
            }
        }
    }

    private func categoryFilterMenu(palette: ThemePalette) -> some View {
        let flat = flattenedTree(categoryCounts)
        return IhomyMenu("文章分类") {
            IhomyMenuButton("全部") { selectCategory("") }
            if !flat.isEmpty {
                Divider()
                ForEach(flat, id: \.identity) { node in
                    let path = node.path ?? node.name ?? ""
                    IhomyMenuButton("\(String(repeating: "　", count: node.depth ?? 0))\(node.name ?? "")") {
                        selectCategory(path)
                    }
                }
            }
        } label: {
            HStack(spacing: 5) {
                Text(activeCategory.isEmpty ? "全部分类" : activeCategory)
                    .font(.system(size: 13))
                    .lineLimit(1)
                Image(systemName: "chevron.down").font(.system(size: 9, weight: .semibold))
            }
            .foregroundStyle(activeCategory.isEmpty ? palette.textSecondary : palette.text)
            .padding(.horizontal, 10)
            .padding(.vertical, 7)
            .frame(maxWidth: env.layout.isMobileLayout ? 170 : 160, alignment: .leading)
            .background(palette.card.opacity(0.8), in: RoundedRectangle(cornerRadius: 9))
            .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
        }
    }

    private func tagFilterMenu(palette: ThemePalette) -> some View {
        IhomyMenu("标签") {
            IhomyMenuButton("全部标签") { activeTag = "" }
            Divider()
            ForEach(allTags, id: \.self) { tag in
                IhomyMenuButton("#\(tag)") { activeTag = tag }
            }
        } label: {
            HStack(spacing: 4) {
                Text(activeTag.isEmpty ? "标签" : "#\(activeTag)")
                    .font(.system(size: 13))
                    .lineLimit(1)
                Image(systemName: "chevron.down").font(.system(size: 9, weight: .semibold))
            }
            .foregroundStyle(activeTag.isEmpty ? palette.textSecondary : palette.brand)
            .padding(.horizontal, 10)
            .padding(.vertical, 7)
            .frame(maxWidth: 150, alignment: .leading)
            .background(palette.card.opacity(0.8), in: RoundedRectangle(cornerRadius: 9))
            .overlay(RoundedRectangle(cornerRadius: 9).strokeBorder(palette.border, lineWidth: 1))
        }
    }

    // MARK: - 分类侧栏

    private func categorySidePanel(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack {
                Text("分类")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.text)
                Spacer()
                if env.session.isLoggedIn {
                    Button {
                        categoryDialog = BlogCategoryDialogState(mode: "add", categoryId: nil, name: "", parentId: nil, oldPath: nil)
                    } label: {
                        Image(systemName: "plus")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(palette.textSecondary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("新建分类")
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)

            sideCategoryRow(
                name: "全部",
                count: totalCatCount,
                path: "",
                depth: 0,
                childCount: 0,
                node: nil,
                palette: palette
            )

            ForEach(visibleSideNodes(), id: \.identity) { node in
                let path = node.path ?? node.name ?? ""
                let hasChildren = (node.childCount ?? 0) > 0
                sideCategoryRow(
                    name: node.name ?? "",
                    count: BlogFormat.countWithChildren(node, all: categoryCounts),
                    path: path,
                    depth: node.depth ?? 0,
                    childCount: hasChildren ? 1 : 0,
                    node: node,
                    palette: palette
                )
            }
        }
        .padding(.vertical, 6)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            if palette.isWarm {
                WarmPaperSurfaceBackground(palette: palette)
                    .clipShape(RoundedRectangle(cornerRadius: 14))
            } else {
                RoundedRectangle(cornerRadius: 14).fill(palette.card)
            }
        }
        .overlay(RoundedRectangle(cornerRadius: 14).strokeBorder(palette.border, lineWidth: 1))
        .warmStandardShadow(palette)
    }

    private func sideCategoryRow(name: String, count: Int, path: String, depth: Int, childCount: Int, node: BlogCategoryItem?, palette: ThemePalette) -> some View {
        let active = activeCategory == path
        return HStack(spacing: 4) {
            if childCount > 0, node != nil {
                Button {
                    if expanded.contains(path) { expanded.remove(path) } else { expanded.insert(path) }
                } label: {
                    Image(systemName: "chevron.right")
                        .font(.system(size: 9, weight: .bold))
                        .foregroundStyle(palette.textTertiary)
                        .rotationEffect(.degrees(expanded.contains(path) ? 90 : 0))
                        .frame(width: 14, height: 22)
                }
                .buttonStyle(.plain)
            } else {
                Color.clear.frame(width: 14, height: 22)
            }
            Text(name)
                .font(.system(size: 13, weight: active ? .semibold : .regular))
                .foregroundStyle(active ? palette.brand : palette.text)
                .lineLimit(1)
            Spacer(minLength: 4)
            if env.session.isLoggedIn, let node, node.id != nil {
                Button {
                    categoryDialog = BlogCategoryDialogState(
                        mode: "edit",
                        categoryId: node.id,
                        name: node.name ?? "",
                        parentId: node.parentId,
                        oldPath: node.path
                    )
                } label: {
                    Image(systemName: "pencil").font(.system(size: 11)).foregroundStyle(palette.textTertiary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("重命名")
                Button {
                    openDeleteCategory(node)
                } label: {
                    Image(systemName: "trash").font(.system(size: 11)).foregroundStyle(palette.danger)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("删除分类")
            }
            Text("\(count)")
                .font(.system(size: 11))
                .foregroundStyle(palette.textTertiary)
                .frame(minWidth: 18, alignment: .trailing)
        }
        .padding(.leading, 10 + CGFloat(depth) * 16)
        .padding(.trailing, 8)
        .padding(.vertical, 7)
        .background(active ? palette.brand.opacity(0.10) : Color.clear, in: RoundedRectangle(cornerRadius: 8))
        .contentShape(Rectangle())
        .onTapGesture { selectCategory(path) }
        .padding(.horizontal, 4)
    }

    // MARK: - 列表主体

    @ViewBuilder
    private func blogContent(palette: ThemePalette) -> some View {
        if palette.isWarm {
            BlogColumns() {
                ForEach(filteredPosts) { post in
                    warmCard(post, palette: palette)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        } else {
            LazyVStack(spacing: 14) {
                ForEach(filteredPosts) { post in
                    horizontalCard(post, palette: palette)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private func warmCard(_ post: BlogPost, palette: ThemePalette) -> some View {
        let shape = RoundedRectangle(cornerRadius: 16, style: .continuous)
        return Button {
            route = .detail(post.id)
        } label: {
            VStack(alignment: .leading, spacing: 0) {
                if let cover = post.coverImage, !cover.isEmpty {
                    RemoteImage(path: cover, contentMode: .fill, thumbnail: true)
                        .aspectRatio(16.0 / 9.0, contentMode: .fit)
                        .frame(maxWidth: .infinity)
                        .clipped()
                }
                VStack(alignment: .leading, spacing: 6) {
                    HStack(alignment: .top, spacing: 6) {
                        Text(post.title ?? "未命名博客")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(palette.text)
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)
                        Spacer(minLength: 0)
                        if post.status == "DRAFT" { draftBadge(palette: palette) }
                    }
                    if let shared = post.sharedFrom {
                        Text(BlogFormat.sharedFromText(shared))
                            .font(.system(size: 11, weight: .medium))
                            .foregroundStyle(palette.accent)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 1)
                            .background(palette.accent.opacity(0.12), in: RoundedRectangle(cornerRadius: 6))
                    }
                    let summary = BlogFormat.summary(post)
                    if !summary.isEmpty {
                        Text(summary)
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                            .lineSpacing(3)
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)
                    }
                    footerWarm(post, palette: palette)
                }
                .padding(.horizontal, 18)
                .padding(.top, 14)
                .padding(.bottom, 16)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(palette.card)
            .clipShape(shape)
            .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
            .warmStandardShadow(palette)
        }
        .buttonStyle(.plain)
    }

    private func footerWarm(_ post: BlogPost, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            HStack(spacing: 6) {
                if let category = post.category, !category.isEmpty {
                    Text(category)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.accent)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 2)
                        .background(palette.brand.opacity(0.10), in: RoundedRectangle(cornerRadius: 8))
                        .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(palette.brand.opacity(0.15), lineWidth: 1))
                        .lineLimit(1)
                }
                ForEach(BlogFormat.tags(post).prefix(2), id: \.self) { tag in
                    Button {
                        activeTag = activeTag == tag ? "" : tag
                    } label: {
                        Text("#\(tag)")
                            .font(.system(size: 12))
                            .foregroundStyle(activeTag == tag ? palette.accent : palette.textSecondary)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(palette.brand.opacity(0.06), in: RoundedRectangle(cornerRadius: 8))
                    }
                    .buttonStyle(.plain)
                }
                Spacer(minLength: 0)
                if env.session.isLoggedIn && BlogFormat.canEdit(post, session: env.session) {
                    Button {
                        route = .edit(post.id)
                    } label: {
                        Image(systemName: "pencil").font(.system(size: 11)).foregroundStyle(palette.textTertiary)
                            .frame(width: 22, height: 22)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("编辑博客")
                    Button {
                        deleteBlogTarget = post
                    } label: {
                        Image(systemName: "trash").font(.system(size: 11)).foregroundStyle(palette.danger)
                            .frame(width: 22, height: 22)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("删除博客")
                }
            }
            HStack(spacing: 6) {
                Text("\(post.viewCount ?? 0) 次浏览")
                Text("·")
                Text(blogDate(post.createdAt))
            }
            .font(.system(size: 11))
            .foregroundStyle(palette.textSecondary.opacity(0.7))
            .lineLimit(1)
        }
    }

    private func horizontalCard(_ post: BlogPost, palette: ThemePalette) -> some View {
        let shape = RoundedRectangle(cornerRadius: 14, style: .continuous)
        let mobile = env.layout.isMobileLayout
        return Button {
            route = .detail(post.id)
        } label: {
            HStack(alignment: .top, spacing: mobile ? 10 : 16) {
                if let cover = post.coverImage, !cover.isEmpty {
                    RemoteImage(path: cover, contentMode: .fill, thumbnail: true)
                        .frame(width: mobile ? 90 : 120, height: mobile ? 64 : 80)
                        .clipShape(RoundedRectangle(cornerRadius: 10))
                }
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 7) {
                        Text(post.title ?? "未命名博客")
                            .font(.system(size: mobile ? 15 : 16, weight: .semibold))
                            .foregroundStyle(palette.text)
                            .lineLimit(1)
                        if post.status == "DRAFT" { draftBadge(palette: palette) }
                        if let shared = post.sharedFrom {
                            Text(BlogFormat.sharedFromText(shared))
                                .font(.system(size: 11, weight: .medium))
                                .foregroundStyle(palette.accent)
                                .padding(.horizontal, 7)
                                .padding(.vertical, 1)
                                .background(palette.accent.opacity(0.12), in: RoundedRectangle(cornerRadius: 6))
                                .lineLimit(1)
                        }
                        Spacer(minLength: 0)
                        if env.session.isLoggedIn && BlogFormat.canEdit(post, session: env.session) {
                            HStack(spacing: 2) {
                                Button { route = .edit(post.id) } label: {
                                    Image(systemName: "pencil").font(.system(size: 12)).foregroundStyle(palette.textSecondary).frame(width: 26, height: 26)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("编辑博客")
                                Button { deleteBlogTarget = post } label: {
                                    Image(systemName: "trash").font(.system(size: 12)).foregroundStyle(palette.danger).frame(width: 26, height: 26)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("删除博客")
                            }
                        }
                    }
                    let summary = BlogFormat.summary(post)
                    if !summary.isEmpty {
                        Text(summary)
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                            .frame(maxWidth: mobile ? .infinity : 420, alignment: .leading)
                    }
                    if mobile {
                        VStack(alignment: .leading, spacing: 4) {
                            categoryAndTags(post, palette: palette)
                            metaLine(post, palette: palette)
                        }
                    } else {
                        HStack(alignment: .center, spacing: 8) {
                            categoryAndTags(post, palette: palette)
                            Spacer(minLength: 8)
                            metaLine(post, palette: palette)
                        }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.horizontal, mobile ? 12 : 20)
            .padding(.vertical, mobile ? 12 : 18)
            .frame(maxWidth: .infinity, minHeight: 90, alignment: .leading)
            .background(palette.card, in: shape)
            .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }

    @ViewBuilder
    private func categoryAndTags(_ post: BlogPost, palette: ThemePalette) -> some View {
        HStack(spacing: 6) {
            if let category = post.category, !category.isEmpty {
                Text(category)
                    .font(.system(size: 12))
                    .foregroundStyle(palette.accent)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 2)
                    .background(palette.brand.opacity(0.10), in: RoundedRectangle(cornerRadius: 8))
                    .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(palette.brand.opacity(0.15), lineWidth: 1))
                    .lineLimit(1)
            }
            ForEach(BlogFormat.tags(post).prefix(3), id: \.self) { tag in
                Button {
                    activeTag = activeTag == tag ? "" : tag
                } label: {
                    Text("#\(tag)")
                        .font(.system(size: 12))
                        .foregroundStyle(activeTag == tag ? palette.accent : palette.textSecondary)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(palette.brand.opacity(0.06), in: RoundedRectangle(cornerRadius: 8))
                }
                .buttonStyle(.plain)
            }
        }
    }

    private func metaLine(_ post: BlogPost, palette: ThemePalette) -> some View {
        Text("\(post.viewCount ?? 0) 次浏览 · \(blogDate(post.createdAt))")
            .font(.system(size: env.layout.isMobileLayout ? 12 : 11))
            .foregroundStyle(palette.textSecondary.opacity(0.65))
            .lineLimit(1)
    }

    private func draftBadge(palette: ThemePalette) -> some View {
        Text("草稿")
            .font(.system(size: 11, weight: .medium))
            .foregroundStyle(palette.isWarmDusk ? Color(hex: 0xD4B86A) : Color(hex: 0x8A6D3B))
            .padding(.horizontal, 7)
            .padding(.vertical, 1)
            .background(palette.brand.opacity(0.14), in: RoundedRectangle(cornerRadius: 6))
            .fixedSize()
    }

    private func emptyView(palette: ThemePalette) -> some View {
        let description: String
        if !activeCategory.isEmpty {
            description = "分类「\(activeCategory)」下还没有博客"
        } else if !env.session.isLoggedIn {
            description = "暂无公开博客"
        } else {
            description = "还没有博客，去写第一篇吧"
        }
        return VStack(spacing: 12) {
            EmptyStateView(icon: "text.book.closed", title: description)
            if env.session.isLoggedIn {
                BlogActionButton(title: "写第一篇博客", icon: "square.and.pencil", primary: true) {
                    route = .edit(nil)
                }
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 36)
    }

    // MARK: - 分类弹窗

    private func categoryDialogSheet(_ state: BlogCategoryDialogState, palette: ThemePalette) -> some View {
        BlogCategoryEditorSheet(
            state: state,
            categories: categoryCounts,
            saving: savingCategory,
            palette: palette,
            onCancel: { categoryDialog = nil },
            onSave: { name, parentId in
                Task { await saveCategory(state: state, name: name, parentId: parentId) }
            }
        )
        .presentationDetents([.medium, .large])
    }

    private func deleteCategorySheet(_ state: BlogDeleteCategoryState, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("删除分类").font(.system(size: 17, weight: .semibold)).foregroundStyle(palette.text)
            Text(state.name).font(.system(size: 15, weight: .semibold)).foregroundStyle(env.theme.primaryColor)
            if state.blogCount > 0 {
                Text("该分类下有博客，请选择处理方式：")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                VStack(alignment: .leading, spacing: 8) {
                    deleteModeRow("move", title: "移入全部 (\(state.blogCount))", palette: palette)
                    deleteModeRow("delete", title: "删除博客 (\(state.blogCount))", palette: palette, destructive: true)
                }
            } else {
                Text("确认删除分类？")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
            }
            Spacer(minLength: 0)
            HStack(spacing: 10) {
                Spacer()
                BlogActionButton(title: "取消") { deleteCategoryDialog = nil }
                BlogActionButton(title: "确认", primary: true, destructive: true, loading: savingCategory) {
                    Task { await confirmDeleteCategory(state) }
                }
            }
        }
        .padding(20)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(palette.card)
        .presentationDetents([.height(300)])
        .presentationBackground(palette.card)
    }

    private func deleteModeRow(_ value: String, title: String, palette: ThemePalette, destructive: Bool = false) -> some View {
        let selected = deleteCategoryDialog?.mode == value
        return Button {
            deleteCategoryDialog?.mode = value
        } label: {
            HStack(spacing: 8) {
                Image(systemName: selected ? "largecircle.fill.circle" : "circle")
                    .foregroundStyle(selected ? (destructive ? palette.danger : palette.brand) : palette.textTertiary)
                Text(title)
                    .font(.system(size: 13))
                    .foregroundStyle(destructive ? palette.danger : palette.text)
                Spacer()
            }
            .padding(.vertical, 6)
        }
        .buttonStyle(.plain)
    }

    // MARK: - 数据

    private func loadAll() async {
        loading = true
        errorText = nil
        do {
            var query: [URLQueryItem] = [
                URLQueryItem(name: "current", value: "1"),
                URLQueryItem(name: "size", value: "50")
            ]
            if !activeCategory.isEmpty { query.append(URLQueryItem(name: "category", value: activeCategory)) }
            let keyword = searchKeyword.trimmingCharacters(in: .whitespacesAndNewlines)
            if !keyword.isEmpty { query.append(URLQueryItem(name: "keyword", value: keyword)) }
            let page: BlogPage = try await env.api.get("/blog/list", query: query)
            posts = page.records ?? []
        } catch {
            errorText = apiMessage(error)
        }
        loading = false
        await loadCategoryCounts()
    }

    private func loadCategoryCounts() async {
        if let counts: [BlogCategoryItem] = try? await env.api.get("/blog/categories/counts") {
            categoryCounts = counts
        }
        if let list: [BlogCategoryItem] = try? await env.api.get("/blog/categories") {
            categories = list
        }
    }

    private func selectCategory(_ path: String) {
        activeCategory = path
        refreshToken += 1
    }

    private func flattenedTree(_ all: [BlogCategoryItem]) -> [BlogCategoryItem] {
        let byParent = Dictionary(grouping: all) { $0.parentId ?? 0 }
        var result: [BlogCategoryItem] = []
        func walk(_ parent: Int64) {
            let children = (byParent[parent] ?? []).sorted { ($0.path ?? "") < ($1.path ?? "") }
            for child in children {
                result.append(child)
                if let id = child.id { walk(id) }
            }
        }
        walk(0)
        return result
    }

    private func visibleSideNodes() -> [BlogCategoryItem] {
        let byParent = Dictionary(grouping: categoryCounts) { $0.parentId ?? 0 }
        var result: [BlogCategoryItem] = []
        func walk(_ parent: Int64) {
            for child in byParent[parent] ?? [] {
                let path = child.path ?? child.name ?? ""
                result.append(child)
                if (child.childCount ?? 0) > 0, expanded.contains(path), let id = child.id {
                    walk(id)
                }
            }
        }
        walk(0)
        return result
    }

    private func openDeleteCategory(_ node: BlogCategoryItem) {
        guard let id = node.id else { return }
        deleteCategoryDialog = BlogDeleteCategoryState(
            categoryId: id,
            name: node.name ?? "",
            path: node.path ?? node.name ?? "",
            blogCount: BlogFormat.countWithChildren(node, all: categoryCounts)
        )
    }

    private func saveCategory(state: BlogCategoryDialogState, name: String, parentId: Int64?) async {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, !savingCategory else { return }
        savingCategory = true
        actionError = nil
        do {
            if state.mode == "add" {
                try await env.api.postVoid("/blog/categories", body: BlogCategoryRequest(name: trimmed, parentId: parentId))
            } else if let id = state.categoryId {
                try await env.api.putVoid("/blog/categories", body: BlogCategoryRenameRequest(id: id, name: trimmed, parentId: parentId))
            }
            categoryDialog = nil
            if state.mode == "edit", activeCategory == (state.oldPath ?? "") {
                activeCategory = ""
            }
            await loadCategoryCounts()
            env.showMobileToast("保存成功", style: .success)
        } catch {
            actionError = apiMessage(error)
        }
        savingCategory = false
    }

    private func confirmDeleteCategory(_ state: BlogDeleteCategoryState) async {
        guard !savingCategory else { return }
        savingCategory = true
        actionError = nil
        do {
            try await env.api.deleteVoid("/blog/categories", query: [
                URLQueryItem(name: "id", value: String(state.categoryId)),
                URLQueryItem(name: "mode", value: state.blogCount > 0 ? state.mode : "move")
            ])
            deleteCategoryDialog = nil
            if activeCategory == state.path { activeCategory = "" }
            env.showMobileToast("删除成功", style: .success)
            await loadCategoryCounts()
            refreshToken += 1
        } catch {
            actionError = apiMessage(error)
        }
        savingCategory = false
    }

    private func removeBlog(_ post: BlogPost) async {
        do {
            try await env.api.deleteVoid("/blog/\(post.id)")
            env.showMobileToast("删除成功", style: .success)
            await loadAll()
        } catch {
            actionError = apiMessage(error)
        }
    }

    private func blogDate(_ raw: String?) -> String {
        guard let raw, !raw.isEmpty else { return "" }
        return String(raw.prefix(10))
    }
}

/// 分类新增 / 重命名弹窗（父分类排除自身及后代）。
private struct BlogCategoryEditorSheet: View {
    let state: BlogCategoryDialogState
    let categories: [BlogCategoryItem]
    let saving: Bool
    let palette: ThemePalette
    let onCancel: () -> Void
    let onSave: (String, Int64?) -> Void

    @State private var name: String
    @State private var parentId: Int64?

    init(state: BlogCategoryDialogState, categories: [BlogCategoryItem], saving: Bool, palette: ThemePalette, onCancel: @escaping () -> Void, onSave: @escaping (String, Int64?) -> Void) {
        self.state = state
        self.categories = categories
        self.saving = saving
        self.palette = palette
        self.onCancel = onCancel
        self.onSave = onSave
        self._name = State(initialValue: state.name)
        self._parentId = State(initialValue: state.parentId)
    }

    private var choices: [BlogCategoryItem] {
        BlogFormat.parentChoices(categories, excluding: state.mode == "edit" ? state.categoryId : nil)
    }

    private var selectedParentName: String {
        guard let parentId, let hit = choices.first(where: { $0.id == parentId }) else { return "顶级分类" }
        return hit.path ?? hit.name ?? "分类"
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text(state.mode == "add" ? "新建分类" : "重命名")
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(palette.text)
            VStack(alignment: .leading, spacing: 6) {
                Text("父分类")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                IhomyMenu("上级分类") {
                    IhomyMenuButton("顶级分类") { parentId = nil }
                    Divider()
                    ForEach(choices, id: \.identity) { item in
                        if let id = item.id {
                            IhomyMenuButton("\(String(repeating: "　", count: item.depth ?? 0))\(item.name ?? "")") { parentId = id }
                        }
                    }
                } label: {
                    HStack {
                        Text(selectedParentName).font(.system(size: 14)).foregroundStyle(palette.text).lineLimit(1)
                        Spacer()
                        Image(systemName: "chevron.down").font(.system(size: 11)).foregroundStyle(palette.textTertiary)
                    }
                    .padding(.horizontal, 11)
                    .padding(.vertical, 9)
                    .background(palette.card, in: RoundedRectangle(cornerRadius: 10))
                    .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(palette.border, lineWidth: 1))
                }
            }
            VStack(alignment: .leading, spacing: 6) {
                Text("输入分类名称")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                TextField("分类名称", text: $name)
                    .font(.system(size: 14))
                    .ihomyField(palette: palette)
            }
            Spacer(minLength: 0)
            HStack(spacing: 10) {
                Spacer()
                BlogActionButton(title: "取消", action: onCancel)
                BlogActionButton(title: "确认", primary: true, loading: saving) {
                    onSave(name, parentId)
                }
                .disabled(name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || saving)
            }
        }
        .padding(20)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(palette.card)
        .presentationBackground(palette.card)
    }
}
