import SwiftUI
import UIKit

/// 博客详情：Markdown 正文、目录、点赞、评论树、分享、编辑/删除入口，以及图片全屏缩放。
struct BlogDetailView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let blogId: String
    var onChanged: () -> Void

    @State private var post: BlogPost?
    @State private var comments: [BlogComment] = []
    @State private var liked = false
    @State private var likeCount = 0
    @State private var commentText = ""
    @State private var replyTarget: BlogComment?
    @State private var submittingComment = false
    @State private var togglingLike = false
    @State private var loading = true
    @State private var notFound = false
    @State private var errorText: String?
    @State private var actionError: String?
    @State private var toc: [BlogHeading] = []
    @State private var showToc = false
    @State private var showEdit = false
    @State private var confirmDelete = false
    @State private var deleting = false
    @State private var refreshToken = 0
    @State private var shareItem: BlogSharePayload?
    @State private var deletingCommentId: Int64?

    init(blogId: String, onChanged: @escaping () -> Void = {}) {
        self.blogId = blogId
        self.onChanged = onChanged
    }

    private var mobile: Bool { env.layout.isMobileLayout }
    private var wideEnoughForToc: Bool { !env.layout.isMobileLayout && env.layout.size.width > 900 }

    var body: some View {
        let palette = env.theme.palette
        ScrollViewReader { proxy in
            ScrollView {
                if loading && post == nil {
                    LoadingBlock().padding(.top, 60)
                } else if notFound {
                    EmptyStateView(icon: "doc.questionmark", title: "博客不存在或无权查看")
                        .padding(.top, 40)
                } else if let post {
                    VStack(alignment: .leading, spacing: 14) {
                        if let errorText {
                            ErrorBanner(message: errorText) { refreshToken += 1 }
                        }
                        if let actionError {
                            ErrorBanner(message: actionError) { self.actionError = nil }
                        }
                        articleCard(post, palette: palette, proxy: proxy)
                        likeBar(post, palette: palette)
                        commentsCard(palette: palette)
                    }
                    .padding(.horizontal, mobile ? 12 : 24)
                    .padding(.top, 12)
                    .padding(.bottom, 32)
                    .frame(maxWidth: wideEnoughForToc ? 1080 : 860)
                    .frame(maxWidth: .infinity)
                } else {
                    EmptyStateView(icon: "doc.text", title: "暂无内容")
                }
            }
            .ihomyPageBackground(palette)
            .navigationTitle("博客详情")
            .navigationBarTitleDisplayMode(.inline)
            .refreshable { refreshToken += 1 }
            .task(id: refreshToken) { await loadAll() }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    HStack(spacing: 12) {
                        if let post, toc.count > 1 {
                            Button {
                                showToc.toggle()
                            } label: {
                                Image(systemName: "list.bullet.indent")
                            }
                            .accessibilityLabel("目录")
                        }
                        if let post, env.session.isLoggedIn && BlogFormat.canEdit(post, session: env.session) {
                            Button { showEdit = true } label: {
                                Image(systemName: "pencil")
                            }
                            .accessibilityLabel("编辑博客")
                            if !mobile {
                                Button(role: .destructive) { confirmDelete = true } label: {
                                    Image(systemName: "trash")
                                }
                                .accessibilityLabel("删除博客")
                            }
                        }
                        Button {
                            refreshToken += 1
                        } label: {
                            Image(systemName: "arrow.clockwise")
                        }
                        .accessibilityLabel("刷新")
                    }
                }
            }
            .navigationDestination(isPresented: $showEdit) {
                BlogEditView(blogId: blogId, onSaved: {
                    refreshToken += 1
                    onChanged()
                })
            }
            .sheet(isPresented: $showToc) {
                tocSheet(palette: palette, proxy: proxy)
            }
            .sheet(item: $shareItem) { payload in
                BlogActivityShareSheet(items: [payload.text])
            }
            .alert("确定删除这篇博客？", isPresented: $confirmDelete) {
                Button("取消", role: .cancel) {}
                Button("删除", role: .destructive) { Task { await deleteBlog() } }
            }
        }
    }

    // MARK: - 文章

    private func articleCard(_ post: BlogPost, palette: ThemePalette, proxy: ScrollViewProxy) -> some View {
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 14, style: .continuous)
        return VStack(alignment: .leading, spacing: 0) {
            Text(post.title ?? "未命名博客")
                .font(.system(size: mobile ? 20 : 24, weight: .semibold))
                .foregroundStyle(env.theme.primaryColor)
                .fixedSize(horizontal: false, vertical: true)
            HStack(spacing: 8) {
                if let author = post.authorName, !author.isEmpty {
                    Label(author, systemImage: "person")
                }
                if let created = post.createdAt, !created.isEmpty {
                    Text(IhomyFormat.dateTime(created))
                }
                Text("\(post.viewCount ?? 0) 次浏览")
                if post.status == "DRAFT" {
                    Text("草稿")
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(palette.brand)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 1)
                        .background(palette.brand.opacity(0.14), in: RoundedRectangle(cornerRadius: 6))
                }
            }
            .font(.system(size: 13))
            .foregroundStyle(palette.textSecondary)
            .padding(.top, 10)
            HStack(spacing: 6) {
                if let category = post.category, !category.isEmpty {
                    Text(category)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.accent)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 2)
                        .background(palette.brand.opacity(0.10), in: RoundedRectangle(cornerRadius: 8))
                }
                ForEach(BlogFormat.tags(post), id: \.self) { tag in
                    Text("#\(tag)")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(palette.brand.opacity(0.06), in: RoundedRectangle(cornerRadius: 8))
                }
            }
            .padding(.top, 8)
            if let shared = post.sharedFrom {
                HStack(spacing: 6) {
                    Image(systemName: "arrowshape.turn.up.left").font(.system(size: 11))
                    Text(BlogFormat.sharedFromText(shared)).font(.system(size: 12))
                    if post.readOnly == true {
                        Text("只读").font(.system(size: 11))
                            .padding(.horizontal, 6).padding(.vertical, 1)
                            .background(palette.accent.opacity(0.14), in: RoundedRectangle(cornerRadius: 6))
                    }
                }
                .foregroundStyle(palette.accent)
                .padding(.top, 8)
            }
            if let cover = post.coverImage, !cover.isEmpty {
                RemoteImage(path: cover, contentMode: .fit, thumbnail: false)
                    .frame(maxWidth: .infinity)
                    .frame(maxHeight: 300)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .padding(.top, 16)
            }
            Divider().overlay(palette.line).padding(.vertical, 14)
            HStack(alignment: .top, spacing: 20) {
                if mobile {
                    markdownBody(post, palette: palette)
                        .frame(maxWidth: .infinity, alignment: .leading)
                } else {
                    markdownBody(post, palette: palette)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    if wideEnoughForToc && toc.count > 1 {
                        desktopToc(proxy: proxy, palette: palette)
                            .frame(width: 200)
                    }
                }
            }
        }
        .padding(.horizontal, mobile ? 16 : 28)
        .padding(.vertical, mobile ? 16 : 24)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        .modifier(BlogWarmShadowIfNeeded(palette: palette))
    }

    private func markdownBody(_ post: BlogPost, palette: ThemePalette) -> some View {
        let content = post.content ?? ""
        let doc = BlogMarkdownParser.parse(content)
        return Group {
            if content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                Text("暂无正文")
                    .font(.system(size: 14))
                    .foregroundStyle(palette.textTertiary)
                    .padding(.vertical, 12)
            } else {
                BlogMarkdownView(blocks: doc.blocks)
            }
        }
        .onAppear { toc = doc.toc }
        .onChange(of: blogId) { _, _ in toc = doc.toc }
    }

    private func desktopToc(proxy: ScrollViewProxy, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("目录")
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(palette.textSecondary)
            ForEach(toc) { heading in
                Button {
                    withAnimation(.easeInOut(duration: 0.25)) {
                        proxy.scrollTo(heading.id, anchor: .top)
                    }
                } label: {
                    Text(heading.text)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                        .padding(.leading, CGFloat(max(0, heading.level - 2)) * 10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                .buttonStyle(.plain)
            }
        }
        .padding(12)
        .background(palette.cardSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 10))
        .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(palette.border, lineWidth: 1))
    }

    private func tocSheet(palette: ThemePalette, proxy: ScrollViewProxy) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("目录")
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(palette.text)
            ScrollView {
                VStack(alignment: .leading, spacing: 4) {
                    ForEach(toc) { heading in
                        Button {
                            showToc = false
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.25) {
                                withAnimation(.easeInOut(duration: 0.25)) {
                                    proxy.scrollTo(heading.id, anchor: .top)
                                }
                            }
                        } label: {
                            Text(heading.text)
                                .font(.system(size: 14))
                                .foregroundStyle(palette.text)
                                .padding(.leading, CGFloat(max(0, heading.level - 2)) * 14)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(.vertical, 8)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
        .padding(20)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(palette.card)
        .presentationDetents([.medium, .large])
        .presentationBackground(palette.card)
    }

    // MARK: - 点赞 / 分享 / 删除

    private func likeBar(_ post: BlogPost, palette: ThemePalette) -> some View {
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 14, style: .continuous)
        return HStack(spacing: 10) {
            Button {
                Task { await toggleLike() }
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: liked ? "heart.fill" : "heart")
                        .font(.system(size: 16))
                    Text("\(likeCount)")
                        .font(.system(size: 14, weight: .medium))
                }
                .foregroundStyle(liked ? palette.danger : palette.textSecondary)
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .background(liked ? palette.danger.opacity(0.10) : palette.cardSecondary.opacity(0.6), in: Capsule())
                .overlay(Capsule().strokeBorder(liked ? palette.danger.opacity(0.35) : palette.border, lineWidth: 1))
            }
            .buttonStyle(.plain)
            .disabled(togglingLike)

            ContentReportButton(kind: "BLOG", id: post.id, author: post.authorId)
            Button {
                shareBlog(post)
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: "square.and.arrow.up").font(.system(size: 14))
                    Text("分享").font(.system(size: 14))
                }
                .foregroundStyle(palette.textSecondary)
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .background(palette.cardSecondary.opacity(0.6), in: Capsule())
                .overlay(Capsule().strokeBorder(palette.border, lineWidth: 1))
            }
            .buttonStyle(.plain)

            Spacer(minLength: 0)

            if mobile, env.session.isLoggedIn, BlogFormat.canEdit(post, session: env.session) {
                Button(role: .destructive) {
                    confirmDelete = true
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: "trash").font(.system(size: 13))
                        Text("删除").font(.system(size: 14))
                    }
                    .foregroundStyle(palette.danger)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                }
                .buttonStyle(.plain)
            }
            Text("\(comments.count) 条评论")
                .font(.system(size: 13))
                .foregroundStyle(palette.textTertiary)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .background(palette.card, in: shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
    }

    private func shareBlog(_ post: BlogPost) {
        let url = AppConfig.webURL("blog/\(post.id)")?.absoluteString ?? "https://ihomy.top/blog/\(post.id)"
        let text = [post.title ?? "", url].filter { !$0.isEmpty }.joined(separator: "\n")
        shareItem = BlogSharePayload(text: text)
    }

    // MARK: - 评论

    private func commentsCard(palette: ThemePalette) -> some View {
        let shape = RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 14, style: .continuous)
        return VStack(alignment: .leading, spacing: 12) {
            Text("评论 (\(comments.count))")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(palette.text)
            if env.session.isLoggedIn {
                commentComposer(palette: palette)
                if !comments.isEmpty {
                    Divider().overlay(palette.line)
                }
                ForEach(comments) { comment in
                    commentRow(comment, isReply: false, palette: palette)
                }
                if comments.isEmpty {
                    Text("还没有评论，来抢沙发吧")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textTertiary)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 16)
                }
            } else {
                Text("登录后参与评论")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textTertiary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 18)
            }
        }
        .padding(.horizontal, mobile ? 16 : 28)
        .padding(.vertical, 20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        .modifier(BlogWarmShadowIfNeeded(palette: palette))
    }

    private func commentComposer(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            if let replyTarget {
                HStack(spacing: 6) {
                    Text("回复 \(replyTarget.authorName ?? "评论")")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.brand)
                    Spacer()
                    Button {
                        self.replyTarget = nil
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .font(.system(size: 14))
                            .foregroundStyle(palette.textTertiary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("取消回复")
                }
            }
            HStack(alignment: .bottom, spacing: 8) {
                TextField(replyTarget == nil ? "写下你的评论…" : "回复 \(replyTarget?.authorName ?? "")…", text: $commentText, axis: .vertical)
                    .font(.system(size: 14))
                    .lineLimit(1...4)
                    .ihomyField(palette: palette)
                BlogActionButton(title: "发送", primary: true, loading: submittingComment) {
                    Task { await submitComment() }
                }
                .disabled(commentText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || submittingComment)
            }
        }
    }

    private func commentRow(_ comment: BlogComment, isReply: Bool, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            HStack(spacing: 6) {
                Text(comment.authorName ?? "家人")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(palette.text)
                if let replyTo = comment.replyToName, !replyTo.isEmpty {
                    Text("回复 \(replyTo)")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
                Spacer(minLength: 4)
                Text(IhomyFormat.dateTime(comment.createdAt))
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textTertiary)
                if !isReply {
                    Button {
                        replyTarget = comment
                    } label: {
                        Text("回复")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.brand)
                    }
                    .buttonStyle(.plain)
                }
                ContentReportButton(kind: "COMMENT", id: comment.id, author: comment.authorId)
                if env.session.isLoggedIn && BlogFormat.canDeleteComment(comment, session: env.session) {
                    Button {
                        deletingCommentId = comment.id
                    } label: {
                        Image(systemName: "trash")
                            .font(.system(size: 11))
                            .foregroundStyle(palette.danger)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("删除评论")
                }
            }
            Text(comment.content ?? "")
                .font(.system(size: 14))
                .foregroundStyle(palette.text)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
            if let replies = comment.replies, !replies.isEmpty {
                VStack(alignment: .leading, spacing: 10) {
                    ForEach(replies) { reply in
                        AnyView(commentRow(reply, isReply: true, palette: palette))
                    }
                }
                .padding(.leading, 12)
                .padding(.vertical, 4)
                .overlay(alignment: .leading) {
                    Rectangle().fill(palette.line == .clear ? palette.border : palette.line).frame(width: 2)
                }
                .padding(.top, 4)
            }
        }
        .padding(.vertical, 6)
        .alert("删除这条评论？", isPresented: Binding(
            get: { deletingCommentId == comment.id },
            set: { if !$0, deletingCommentId == comment.id { deletingCommentId = nil } }
        )) {
            Button("取消", role: .cancel) { deletingCommentId = nil }
            Button("删除", role: .destructive) {
                deletingCommentId = nil
                Task { await deleteComment(comment.id) }
            }
        }
    }

    // MARK: - 数据

    private func loadAll() async {
        if post == nil { loading = true }
        errorText = nil
        notFound = false
        let idText = blogId
        let generation = env.session.sessionGeneration
        do {
            let loaded: BlogPost = try await env.api.get("/blog/\(idText)")
            guard !Task.isCancelled, generation == env.session.sessionGeneration else { return }
            post = loaded
            RecentDoingSync.record(env, generation: generation, kind: "BLOG_READ",
                                   id: String(loaded.id), title: loaded.title ?? "")
            toc = BlogMarkdownParser.parse(loaded.content ?? "").toc
            async let commentsTask: [BlogComment] = env.api.get("/comment/list", query: [
                URLQueryItem(name: "contentType", value: "blog"),
                URLQueryItem(name: "contentId", value: idText)
            ])
            async let likeTask: BlogLikeState = env.api.get("/like/state", query: [
                URLQueryItem(name: "contentType", value: "blog"),
                URLQueryItem(name: "contentId", value: idText)
            ])
            let (list, state) = try await (commentsTask, likeTask)
            comments = list
            liked = state.liked ?? false
            likeCount = state.likeCount ?? loaded.likeCount ?? 0
        } catch {
            if post == nil {
                let message = apiMessage(error)
                errorText = message
                if message.contains("不存在") || message.lowercased().contains("not found") {
                    notFound = true
                }
            } else {
                errorText = apiMessage(error)
            }
        }
        loading = false
    }

    private func toggleLike() async {
        guard env.session.isLoggedIn else {
            env.showMobileToast("请先登录", style: .warning)
            return
        }
        guard let post, !togglingLike else { return }
        togglingLike = true
        do {
            let state: BlogLikeState = try await env.api.post("/like/toggle", body: BlogLikeRequest(contentType: "blog", contentId: post.id))
            liked = state.liked ?? !liked
            likeCount = state.likeCount ?? likeCount
        } catch {
            actionError = apiMessage(error)
        }
        togglingLike = false
    }

    private func submitComment() async {
        guard let post, env.session.isLoggedIn, !submittingComment else { return }
        let text = commentText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        submittingComment = true
        actionError = nil
        let target = replyTarget
        do {
            try await env.api.postVoid("/comment", body: BlogCommentRequest(
                contentType: "blog",
                contentId: post.id,
                content: text,
                parentId: target?.id,
                replyToUserId: target?.authorId
            ))
            commentText = ""
            replyTarget = nil
            let list: [BlogComment] = try await env.api.get("/comment/list", query: [
                URLQueryItem(name: "contentType", value: "blog"),
                URLQueryItem(name: "contentId", value: blogId)
            ])
            comments = list
            env.showMobileToast("评论成功", style: .success)
        } catch {
            actionError = apiMessage(error)
        }
        submittingComment = false
    }

    private func deleteComment(_ id: Int64) async {
        do {
            try await env.api.deleteVoid("/comment/\(id)")
            if replyTarget?.id == id { replyTarget = nil }
            let list: [BlogComment] = try await env.api.get("/comment/list", query: [
                URLQueryItem(name: "contentType", value: "blog"),
                URLQueryItem(name: "contentId", value: blogId)
            ])
            comments = list
            env.showMobileToast("删除成功", style: .success)
        } catch {
            actionError = apiMessage(error)
        }
    }

    private func deleteBlog() async {
        guard let post, !deleting else { return }
        deleting = true
        do {
            try await env.api.deleteVoid("/blog/\(post.id)")
            env.showMobileToast("删除成功", style: .success)
            onChanged()
            dismiss()
        } catch {
            actionError = apiMessage(error)
        }
        deleting = false
    }
}

// MARK: - 私有辅助

private struct BlogSharePayload: Identifiable {
    let id = UUID()
    let text: String
}

private struct BlogWarmShadowIfNeeded: ViewModifier {
    let palette: ThemePalette
    func body(content: Content) -> some View {
        if palette.isWarm {
            content.warmStandardShadow(palette)
        } else {
            content
        }
    }
}

private struct BlogActivityShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}
