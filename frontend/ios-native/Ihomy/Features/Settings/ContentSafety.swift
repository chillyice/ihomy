import SwiftUI

struct ContentReportButton: View {
    @Environment(AppEnvironment.self) private var env
    let kind: String
    let id: Int64
    let author: Int64?
    @State private var choosing = false
    @State private var busy = false
    @State private var status: String?

    var body: some View {
        if let actor = env.session.user?.id, let family = env.session.user?.familyId,
           let author, author != actor, id > 0 {
            Button { choosing = true } label: {
                Image(systemName: "flag").frame(minWidth: 32, minHeight: 32)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("举报此内容")
            .disabled(busy)
            .confirmationDialog("举报此内容", isPresented: $choosing, titleVisibility: .visible) {
                Button("骚扰") { submit("ABUSE", actor, family) }
                Button("垃圾信息") { submit("SPAM", actor, family) }
                Button("侵犯隐私") { submit("PRIVACY", actor, family) }
                Button("有害内容") { submit("HARM", actor, family) }
            } message: {
                Text("仅提交原因、内容类型和编号，不附正文或照片，不会自动处罚。")
            }
            .alert("举报此内容", isPresented: Binding(get: { status != nil }, set: { if !$0 { status = nil } })) {
                Button("知道了") { status = nil }
            } message: { Text(status ?? "") }
            .id("\(kind):\(id):\(actor):\(family)")
        }
    }

    private func submit(_ reason: String, _ actor: Int64, _ family: Int64) {
        guard !busy else { return }
        busy = true
        let generation = env.session.sessionGeneration
        let request = StoreActionRequest(action: "REPORT_CONTENT", target: id,
                                         note: "\(reason):\(kind):\(actor):\(family)", password: nil)
        Task {
            defer { busy = false }
            do {
                try await env.api.postVoid("/store/actions", body: request)
                if generation == env.session.sessionGeneration { status = "已提交，可在账号管理查看进度" }
            } catch {
                if generation == env.session.sessionGeneration { status = "请检查安全守护和待处理举报后重试" }
            }
        }
    }
}

struct CommunicationChoices: View {
    static let kinds = ["DM_DENY", "CALL_DENY", "ROOM_HIDE"]
    let profile: StoreProfile
    let peer: Int64
    var restoreOnly = false
    let update: (String, String) -> Void

    var body: some View {
        if let actor = profile.userId, let family = profile.familyId {
            VStack(alignment: .leading, spacing: 10) {
                Text("通信保护 · #\(peer) · 适用于所有家庭，保留历史。已打开的群聊请重新加载。")
                    .font(.footnote).foregroundStyle(.secondary)
                ForEach(Self.kinds, id: \.self) { kind in
                    let active = (profile.cases ?? []).contains {
                        $0.actorId == actor && $0.subjectId == peer && $0.kind == kind && $0.state == "ACTIVE"
                    }
                    if !restoreOnly || active {
                        Button {
                            update(kind, (active ? "OFF" : "ON") + ":\(actor):\(family)")
                        } label: {
                            Label(title(kind, active), systemImage: active ? "checkmark.circle.fill" : "circle")
                        }.buttonStyle(.borderless)
                    }
                }
            }
        }
    }

    private func title(_ kind: String, _ active: Bool) -> String {
        switch kind {
        case "DM_DENY": return active ? "恢复私聊" : "拒收私聊"
        case "CALL_DENY": return active ? "恢复来电" : "拒接来电"
        default: return active ? "显示群聊消息" : "隐藏群聊消息"
        }
    }
}

struct ChatProtectionSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let peer: Int64
    let actor: Int64?
    let family: Int64?
    @State private var profile: StoreProfile?
    @State private var busy = false
    @State private var failed = false

    var body: some View {
        NavigationStack {
            Form {
                if failed {
                    Button("请检查安全守护，点此重试") { Task { await refresh() } }
                } else if let profile {
                    CommunicationChoices(profile: profile, peer: peer) { kind, note in
                        Task { await refresh(StoreActionRequest(action: kind, target: peer, note: note, password: nil)) }
                    }
                } else { ProgressView() }
            }
            .disabled(busy)
            .navigationTitle("通信保护")
            .toolbar { Button("完成") { dismiss() } }
        }
        .task { await refresh() }
    }

    private func refresh(_ request: StoreActionRequest? = nil) async {
        guard !busy else { return }
        busy = true
        defer { busy = false }
        do {
            if let request { try await env.api.postVoid("/store/actions", body: request) }
            let data: StoreProfile = try await env.api.get("/store/profile")
            guard data.userId == actor, data.familyId == family else { dismiss(); return }
            profile = data
            failed = false
        } catch { failed = true }
    }
}
