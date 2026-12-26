import SwiftUI
import UIKit

// MARK: - 健康报表分享弹窗(对应 Web HealthShareDialog.vue)

struct HealthShareSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let report: HealthReport?

    @State private var shares: [HealthShareItem] = []
    @State private var picked: [String] = []
    @State private var includeSensitive = false
    @State private var consentOn = false
    @State private var creating = false
    @State private var loading = false
    @State private var errorText: String?
    @State private var latestLink = ""
    @State private var pendingDelete: HealthShareItem?

    private var pickable: [HealthReportCardMeta] {
        HealthReportCatalog.cards.filter { !$0.sensitive || (consentOn && includeSensitive) }
    }

    private var selectedCards: [String] {
        HealthReportCatalog.shareableCards(picked, allowSensitive: consentOn && includeSensitive)
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text("生成一条链接，对方只能看到这份报告的快照，看不到你的其他健康数据；链接 7 天后自动删除，你也可以随时删掉。")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .fixedSize(horizontal: false, vertical: true)

                    if let errorText {
                        ErrorBanner(message: errorText) { Task { await loadAll() } }
                    }

                    if report == nil {
                        Text("还没有数据可以分享")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                    } else {
                        CardBox(padding: 14) {
                            VStack(alignment: .leading, spacing: 12) {
                                Text("包含的卡片")
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundStyle(palette.text)
                                LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 8, alignment: .leading)], alignment: .leading, spacing: 8) {
                                    ForEach(pickable) { card in
                                        pickRow(card, palette: palette)
                                    }
                                }
                                if !consentOn {
                                    Text("要分享敏感指标，先在「同步设置」里开启「采集生殖健康类指标」")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.textSecondary)
                                }
                                if consentOn {
                                    Toggle(isOn: $includeSensitive) {
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text("包含敏感指标")
                                                .font(.system(size: 13))
                                                .foregroundStyle(palette.text)
                                            Text("月经类指标只有本次勾选才会进快照")
                                                .font(.system(size: 12))
                                                .foregroundStyle(palette.textSecondary)
                                        }
                                    }
                                    .tint(palette.brand)
                                    .disabled(creating)
                                    .onChange(of: includeSensitive) { _, allow in
                                        if !allow {
                                            picked = HealthReportCatalog.shareableCards(picked, allowSensitive: false)
                                        }
                                    }
                                }
                                HStack(spacing: 10) {
                                    Button {
                                        Task { await create() }
                                    } label: {
                                        if creating {
                                            ProgressView().tint(palette.brandText)
                                        } else {
                                            Text("生成分享链接")
                                        }
                                    }
                                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                                    .disabled(creating || selectedCards.isEmpty || !env.session.isLoggedIn)
                                    Text("有效期 7 天")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.textSecondary)
                                }
                                HStack(spacing: 8) {
                                    TextField("", text: .constant(latestLink))
                                        .font(.system(size: 12))
                                        .textSelection(.enabled)
                                        .ihomyField(palette: palette)
                                    Button("复制") {
                                        copy(latestLink)
                                    }
                                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                                    .disabled(latestLink.isEmpty)
                                }
                            }
                        }
                    }

                    Text("我分享过的报告")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .padding(.top, 4)

                    if loading && shares.isEmpty {
                        LoadingBlock()
                    } else if shares.isEmpty {
                        Text("还没有分享过")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                    } else {
                        ForEach(shares) { share in
                            shareRow(share, palette: palette)
                        }
                    }
                }
                .padding(16)
                .frame(maxWidth: 760)
                .frame(maxWidth: .infinity)
            }
            .background(
                palette.isWarm
                    ? AnyView(WarmStudioPaperBackground(palette: palette).ignoresSafeArea())
                    : AnyView(palette.background.ignoresSafeArea())
            )
            .navigationTitle("分享健康报表")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                        .foregroundStyle(palette.brand)
                }
            }
        }
        .task { await loadAll() }
        .alert("删除", isPresented: Binding(get: { pendingDelete != nil }, set: { if !$0 { pendingDelete = nil } })) {
            Button("删除", role: .destructive) {
                if let target = pendingDelete {
                    pendingDelete = nil
                    Task { await remove(target) }
                }
            }
            Button("取消", role: .cancel) { pendingDelete = nil }
        } message: {
            Text("删除后这条链接立刻失效，已经打开的人也会看不到，确定吗？")
        }
    }

    private func pickRow(_ card: HealthReportCardMeta, palette: ThemePalette) -> some View {
        let disabled = creating || (card.sensitive && !(consentOn && includeSensitive))
        let on = picked.contains(card.id)
        return Button {
            guard !disabled else { return }
            if on {
                picked.removeAll { $0 == card.id }
            } else if picked.count < HealthReportCatalog.cards.count {
                picked.append(card.id)
            }
        } label: {
            HStack(spacing: 6) {
                Image(systemName: on ? "checkmark.square.fill" : "square")
                    .foregroundStyle(disabled ? palette.textTertiary : (on ? palette.brand : palette.textSecondary))
                Text(card.title)
                    .font(.system(size: 13))
                    .foregroundStyle(disabled ? palette.textTertiary : palette.text)
                    .lineLimit(1)
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .opacity(disabled ? 0.55 : 1)
    }

    private func shareRow(_ share: HealthShareItem, palette: ThemePalette) -> some View {
        CardBox(padding: 12) {
            HStack(alignment: .center, spacing: 10) {
                VStack(alignment: .leading, spacing: 4) {
                    Text((share.cards ?? []).map { HealthReportCatalog.title($0) }.joined(separator: " · "))
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .fixedSize(horizontal: false, vertical: true)
                    HStack(spacing: 4) {
                        Text("还剩 \(share.remainingDays ?? 0) 天 · \(share.viewCount ?? 0) 次查看")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                        if share.includeSensitive == true {
                            TagChip(text: "含敏感指标", tint: palette.warning)
                        }
                    }
                }
                Spacer(minLength: 6)
                VStack(spacing: 6) {
                    Button("复制") { copy(linkOf(share)) }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    Button("删除") { pendingDelete = share }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        .foregroundStyle(palette.danger)
                }
            }
        }
    }

    private func linkOf(_ share: HealthShareItem) -> String {
        if let path = share.path, !path.isEmpty {
            return AppConfig.serverOrigin.absoluteString + path
        }
        return AppConfig.serverOrigin.absoluteString + "/health/shared/" + (share.token ?? "")
    }

    private func copy(_ link: String) {
        guard !link.isEmpty else { return }
        UIPasteboard.general.string = link
        env.showMobileToast("链接已复制", style: .success)
    }

    private func loadAll() async {
        loading = true
        errorText = nil
        defer { loading = false }
        picked = HealthReportCatalog.shareableCards((report?.cards ?? []).map { $0.id }, allowSensitive: false)
        includeSensitive = false
        latestLink = ""
        if let consent: HealthConsent = try? await env.api.get("/health/consent") {
            consentOn = consent.reproductive ?? false
        } else {
            consentOn = false
        }
        if let list: [HealthShareItem] = try? await env.api.get("/health/share") {
            shares = list
        } else {
            shares = []
        }
    }

    private func create() async {
        let selection = selectedCards
        guard !creating, !selection.isEmpty, env.session.isLoggedIn else { return }
        let sensitive = selection.contains { HealthReportCatalog.isSensitive($0) }
        let account = env.session.familyScopeKey
        creating = true
        errorText = nil
        defer { creating = false }
        let request = HealthShareRequest(
            cards: selection,
            includeSensitive: sensitive,
            date: report?.anchorDate
        )
        do {
            if sensitive {
                let consent: HealthConsent = try await env.api.get("/health/consent")
                guard consent.reproductive == true else {
                    consentOn = false
                    includeSensitive = false
                    picked = HealthReportCatalog.shareableCards(selection, allowSensitive: false)
                    errorText = "敏感指标授权已变更，请重新选择"
                    return
                }
            }
            guard !Task.isCancelled, account == env.session.familyScopeKey else { return }
            let created: HealthShareItem = try await env.api.post("/health/share", body: request)
            latestLink = linkOf(created)
            env.showMobileToast("已生成，7 天内有效", style: .success)
            shares = (try? await env.api.get("/health/share")) ?? shares
        } catch {
            errorText = apiMessage(error)
        }
    }

    private func remove(_ share: HealthShareItem) async {
        errorText = nil
        do {
            try await env.api.deleteVoid("/health/share/\(share.id)")
            if latestLink == linkOf(share) { latestLink = "" }
            env.showMobileToast("已删除", style: .success)
            shares = (try? await env.api.get("/health/share")) ?? shares
        } catch {
            errorText = apiMessage(error)
        }
    }
}
