import SwiftUI
import Observation

/// 「给谁看」的亲友圈家庭选择状态：对应 Web `useAudience()`。
/// 家庭清单来自 `/family/share-default`；新建套默认分享家庭，编辑读本条内容已分享的家庭。
@MainActor
@Observable
final class CinemaAudienceStore {
    var families: [CinemaShareFamily] = []
    var selected: Set<Int64> = []
    var defaults: Set<Int64> = []
    var canShare = true
    var hasCircles = false
    var loaded = false
    var loading = false
    var errorText: String?

    func load(env: AppEnvironment, type: String, contentId: Int64?, applyDefaults: Bool) async {
        loading = true
        errorText = nil
        defer {
            loading = false
            loaded = true
        }
        selected = []
        canShare = true
        families = []
        defaults = []
        hasCircles = false
        guard env.session.isLoggedIn else { return }
        do {
            let data: CinemaShareDefaults = try await env.api.get("/family/share-default")
            let list = data.families ?? []
            families = list
            hasCircles = !list.isEmpty
            let defaultIds = data.targetFamilyIds ?? []
            defaults = Set(defaultIds)
        } catch {
            canShare = false
            errorText = apiMessage(error)
            return
        }
        if let contentId {
            do {
                let data: CinemaAudienceState = try await env.api.get("/\(type)/\(contentId)/audience")
                selected = Set(data.selectedFamilyIds ?? [])
                canShare = data.canShare ?? false
            } catch {
                canShare = false
                errorText = apiMessage(error)
            }
        } else if applyDefaults {
            selected = defaults
        }
    }

    func loadForStringID(env: AppEnvironment, type: String, contentId: String, applyDefaults: Bool = false) async {
        loading = true
        errorText = nil
        defer {
            loading = false
            loaded = true
        }
        selected = []
        canShare = true
        families = []
        defaults = []
        hasCircles = false
        guard env.session.isLoggedIn else { return }
        do {
            let data: CinemaShareDefaults = try await env.api.get("/family/share-default")
            let list = data.families ?? []
            families = list
            hasCircles = !list.isEmpty
            let defaultIds = data.targetFamilyIds ?? []
            defaults = Set(defaultIds)
        } catch {
            canShare = false
            errorText = apiMessage(error)
            return
        }
        do {
            let encoded = contentId.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? contentId
            let data: CinemaAudienceState = try await env.api.get("/\(type)/\(encoded)/audience")
            selected = Set(data.selectedFamilyIds ?? [])
            canShare = data.canShare ?? false
        } catch {
            canShare = false
            errorText = apiMessage(error)
        }
    }

    func toggle(_ familyId: Int64) {
        if selected.contains(familyId) {
            selected.remove(familyId)
        } else {
            selected.insert(familyId)
        }
    }

    var selectedIDs: [Int64] {
        Array(selected).sorted()
    }

    @discardableResult
    func save(env: AppEnvironment, type: String, contentId: Int64) async throws -> Int? {
        let body = CinemaAudienceSaveRequest(targetFamilyIds: selectedIDs)
        let response: CinemaAudienceSaveResponse = try await env.api.put("/\(type)/\(contentId)/audience", body: body)
        return response.targetCount
    }

    @discardableResult
    func saveForStringID(env: AppEnvironment, type: String, contentId: String) async throws -> Int? {
        let encoded = contentId.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? contentId
        let body = CinemaAudienceSaveRequest(targetFamilyIds: selectedIDs)
        let response: CinemaAudienceSaveResponse = try await env.api.put("/\(type)/\(encoded)/audience", body: body)
        return response.targetCount
    }
}

/// 分享家庭选择器：不勾任何家庭 = 只给自家人。
struct CinemaAudiencePicker: View {
    @Environment(AppEnvironment.self) private var env
    @Bindable var store: CinemaAudienceStore
    var disabled = false

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        let palette = self.palette
        VStack(alignment: .leading, spacing: 8) {
            Text("分享给哪些家庭")
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
            if store.loading {
                HStack(spacing: 6) {
                    ProgressView().controlSize(.small)
                    Text("加载中…")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
                .padding(.vertical, 4)
            } else if !store.canShare {
                Text("当前设置下，你不能再把这条内容分享到圈外。")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .padding(10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            } else {
                HStack(spacing: 6) {
                    Image(systemName: "lock.fill")
                        .font(.system(size: 11))
                    Text("只给自家人")
                        .font(.system(size: 13))
                    Text("不勾选家庭时，只有本家庭成员能看到。")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
                .foregroundStyle(store.selected.isEmpty ? palette.text : palette.textSecondary)
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .strokeBorder(store.selected.isEmpty ? palette.brand.opacity(0.35) : palette.border, lineWidth: 1)
                )

                if !store.families.isEmpty {
                    CinemaAudienceFlowLayout(spacing: 8) {
                        ForEach(store.families) { family in
                            familyChip(family)
                        }
                    }
                    .padding(.top, 2)
                }
                Text(store.families.isEmpty
                     ? "还没有可分享的亲友圈家庭，可到「设置 → 家庭设置」里创建或加入亲友圈。"
                     : "勾选的家庭也能看到这条内容；加入亲友圈本身不会共享任何内容。")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    private func familyChip(_ family: CinemaShareFamily) -> some View {
        let palette = self.palette
        let on = store.selected.contains(family.id)
        return Button {
            guard !disabled else { return }
            store.toggle(family.id)
        } label: {
            HStack(spacing: 6) {
                Image(systemName: on ? "checkmark.circle.fill" : "circle")
                    .font(.system(size: 13))
                    .foregroundStyle(on ? palette.brand : palette.textTertiary)
                VStack(alignment: .leading, spacing: 1) {
                    Text(family.displayName)
                        .font(.system(size: 13))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                    if !family.circleLabel.isEmpty {
                        Text(family.circleLabel)
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                    }
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 7)
            .background(
                (on ? palette.brand.opacity(0.10) : palette.card),
                in: RoundedRectangle(cornerRadius: 10, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(on ? palette.brand : palette.border, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .disabled(disabled)
        .accessibilityAddTraits(on ? [.isSelected] : [])
    }
}

/// 编辑既有视频的分享范围弹窗（列表卡片上的分享按钮）。
struct CinemaShareSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    let video: CinemaVideo
    var onSaved: () -> Void = {}

    @State private var audience = CinemaAudienceStore()
    @State private var saving = false
    @State private var errorText: String?

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        let palette = self.palette
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("分享给哪些家庭")
                        .font(.system(size: 17, weight: .semibold))
                        .foregroundStyle(palette.text)
                    Text(video.displayTitle)
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                }
                Spacer(minLength: 8)
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 30, height: 30)
                        .background(palette.backgroundSecondary.opacity(0.7), in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("关闭")
            }
            .padding(.horizontal, 20)
            .padding(.top, 16)
            .padding(.bottom, 12)
            Rectangle().fill(palette.border).frame(height: 1)
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    if let errorText {
                        ErrorBanner(message: errorText)
                    }
                    CinemaAudiencePicker(store: audience)
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 14)
            }
            Rectangle().fill(palette.border).frame(height: 1)
            HStack(spacing: 10) {
                Spacer(minLength: 0)
                Button("取消") { dismiss() }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette))
                Button(saving ? "保存中…" : "保存") {
                    Task { await save() }
                }
                .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                .disabled(!audience.canShare || audience.loading || saving)
                .opacity(!audience.canShare || audience.loading || saving ? 0.5 : 1)
            }
            .padding(.horizontal, 20)
            .padding(.top, 12)
            .padding(.bottom, 14)
        }
        .background(palette.card.ignoresSafeArea())
        .task {
            await audience.load(env: env, type: "video", contentId: video.id, applyDefaults: false)
        }
    }

    @MainActor
    private func save() async {
        saving = true
        errorText = nil
        defer { saving = false }
        do {
            let count = try await audience.save(env: env, type: "video", contentId: video.id)
            if !audience.selected.isEmpty, count == 0 {
                env.showMobileToast("还没有勾选具体家庭，保存后仍然只有自家人能看到。", style: .normal)
            } else {
                env.showMobileToast("保存成功", style: .success)
            }
            onSaved()
            dismiss()
        } catch {
            errorText = apiMessage(error)
        }
    }
}

/// 自适应换行布局：用于家庭选择 chips。
struct CinemaAudienceFlowLayout: Layout {
    var spacing: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = max(proposal.width ?? 320, 1)
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        var maxWidth: CGFloat = 0
        for view in subviews {
            let size = view.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > width {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
            maxWidth = max(maxWidth, x - spacing)
        }
        return CGSize(width: min(width, maxWidth), height: y + rowHeight)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let width = max(bounds.width, 1)
        var x = bounds.minX
        var y = bounds.minY
        var rowHeight: CGFloat = 0
        for view in subviews {
            let size = view.sizeThatFits(.unspecified)
            if x > bounds.minX && x + size.width > bounds.minX + width {
                x = bounds.minX
                y += rowHeight + spacing
                rowHeight = 0
            }
            view.place(at: CGPoint(x: x, y: y), anchor: .topLeading, proposal: ProposedViewSize(size))
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
    }
}
