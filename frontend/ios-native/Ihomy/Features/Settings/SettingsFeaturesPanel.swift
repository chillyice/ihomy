import SwiftUI

/// 设置 → 功能开关:按账号在本机把每个功能设为启用 / 禁用 / 仅成年人。
struct SettingsFeaturesPanel: View {
    @Environment(AppEnvironment.self) private var env

    @State private var targetId: Int64?
    @State private var members: [SettingsFeatureMemberOption] = []
    @State private var gates: [String: String] = [:]
    @State private var showGames = false

    private var myId: Int64? { env.session.user?.id }
    private var isOwner: Bool { env.session.isOwner }

    private var targetIsSelf: Bool {
        if targetId == nil { return true }
        return targetId == myId
    }

    private var resolvedTargetId: Int64? {
        targetIsSelf ? myId : targetId
    }

    private var targetName: String {
        if targetIsSelf {
            let nickname = env.session.user?.nickname ?? ""
            let username = env.session.user?.username ?? ""
            return !nickname.isEmpty ? nickname : (!username.isEmpty ? username : "我")
        }
        if let found = members.first(where: { $0.id == targetId }) { return found.name }
        return "我"
    }

    private var memberOptions: [SettingsFeatureMemberOption] {
        if !members.isEmpty { return members }
        return [SettingsFeatureMemberOption(id: myId ?? 0, name: targetName)]
    }

    private var tunedCount: Int {
        gates.count
    }

    private var tunedGames: Int {
        SettingsFeatureCatalog.games.filter { gate(of: "game:\($0.key)") != "on" }.count
    }

    private var storageKey: String {
        "ihomy:feature-gates:u\(resolvedTargetId.map { String($0) } ?? "guest"):v1"
    }

    var body: some View {
        let palette = env.theme.palette
        SettingsSectionCard(title: "功能开关") {
            VStack(alignment: .leading, spacing: 14) {
                SettingsTipText(text: "逐个决定这台设备上显示哪些功能,记录跟着账号保存在本机。")

                if isOwner {
                    VStack(alignment: .leading, spacing: 6) {
                        SettingsFormLabel(text: "为谁设置")
                        Menu {
                            ForEach(memberOptions) { option in
                                Button {
                                    targetId = option.id
                                } label: {
                                    if (targetId ?? myId) == option.id {
                                        Label(option.name, systemImage: "checkmark")
                                    } else {
                                        Text(option.name)
                                    }
                                }
                            }
                        } label: {
                            HStack(spacing: 4) {
                                Text(targetName)
                                    .font(.system(size: 13))
                                    .foregroundStyle(palette.text)
                                    .lineLimit(1)
                                Spacer(minLength: 2)
                                Image(systemName: "chevron.up.chevron.down")
                                    .font(.system(size: 9, weight: .semibold))
                                    .foregroundStyle(palette.textTertiary)
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 10)
                            .frame(maxWidth: 260, alignment: .leading)
                            .background(palette.backgroundSecondary.opacity(0.45), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                    .strokeBorder(palette.border, lineWidth: 1)
                            )
                        }
                        SettingsTipText(text: "家长可以为家庭里任一成员设置,普通成员只能给自己设置。")
                    }
                }

                VStack(alignment: .leading, spacing: 4) {
                    legendLine(title: "启用", desc: "导航、首页与直达链接都正常显示。", palette: palette)
                    legendLine(title: "禁用", desc: "这台设备上收起入口,内容与账号权限都不受影响。", palette: palette)
                    legendLine(title: "仅成年人", desc: "只在未成年模式下隐藏,默认与老人模式正常显示。", palette: palette)
                }
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(palette.cardSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 10, style: .continuous))

                ForEach(Array(SettingsFeatureCatalog.groups.enumerated()), id: \.offset) { _, group in
                    VStack(alignment: .leading, spacing: 4) {
                        if group.id != SettingsFeatureCatalog.groups.first?.id {
                            SettingsDashedDivider()
                        }
                        Text(group.title)
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(palette.textTertiary)
                            .padding(.top, 8)
                            .padding(.bottom, 2)

                        ForEach(group.modules) { module in
                            VStack(alignment: .leading, spacing: 0) {
                                featureRow(title: module.title, featureId: module.id)
                                    .overlay(alignment: .bottom) {
                                        Rectangle().fill(palette.border.opacity(0.6)).frame(height: 1)
                                    }
                                if module.id == "games" {
                                    gamesBlock(palette: palette)
                                }
                            }
                        }
                    }
                }

                SettingsDashedDivider()

                HStack(spacing: 12) {
                    Button {
                        resetAll()
                    } label: {
                        Text("全部恢复默认")
                    }
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    .disabled(tunedCount == 0)
                    .opacity(tunedCount == 0 ? 0.5 : 1)
                    Text("已调整 \(tunedCount) 项")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                    Spacer(minLength: 0)
                }

                Text("开关只改这台设备上的入口,不改变账号权限,也不会删除任何内容。")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(palette.cardSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
        }
        .task { await setup() }
        .onChange(of: targetId) { _, _ in
            gates = SettingsFeatureGateStore.read(userId: resolvedTargetId)
        }
    }

    private func legendLine(title: String, desc: String, palette: ThemePalette) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 8) {
            Text(title)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(palette.text)
            Text(desc)
                .font(.system(size: 13))
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    @ViewBuilder
    private func featureRow(title: String, featureId: String, isSub: Bool = false) -> some View {
        let palette = env.theme.palette
        let current = gate(of: featureId)
        let nameView = Text(title)
            .font(.system(size: isSub ? 13 : 14))
            .foregroundStyle(current == "off" ? palette.textTertiary : palette.text)
            .fixedSize(horizontal: false, vertical: true)
        let picker = SettingsSegmentedPicker(
            options: [("启用", "on"), ("禁用", "off"), ("仅成年人", "adult")],
            selection: Binding(
                get: { current },
                set: { setGate(featureId, state: $0) }
            )
        )
        .frame(maxWidth: 220)

        ViewThatFits(in: .horizontal) {
            HStack(alignment: .center, spacing: 12) {
                nameView
                Spacer(minLength: 8)
                picker
            }
            VStack(alignment: .leading, spacing: 8) {
                nameView
                picker
            }
        }
        .padding(.vertical, 8)
        .padding(.leading, isSub ? 16 : 0)
    }

    @ViewBuilder
    private func gamesBlock(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Button {
                showGames.toggle()
            } label: {
                HStack(spacing: 8) {
                    Text("单个小游戏")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                    if tunedGames > 0 {
                        Text("已调整 \(tunedGames) 款")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.text)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 1)
                            .background(palette.brand.opacity(0.14), in: Capsule())
                    }
                    Spacer(minLength: 4)
                    Text(showGames ? "收起" : "展开设置")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.brand)
                    Image(systemName: showGames ? "chevron.up" : "chevron.down")
                        .font(.system(size: 9, weight: .semibold))
                        .foregroundStyle(palette.brand)
                }
                .padding(.vertical, 6)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            if showGames {
                VStack(alignment: .leading, spacing: 0) {
                    ForEach(SettingsFeatureCatalog.games) { game in
                        featureRow(title: game.title, featureId: "game:\(game.key)", isSub: true)
                            .overlay(alignment: .top) {
                                if game.id != SettingsFeatureCatalog.games.first?.id {
                                    Rectangle().fill(palette.border.opacity(0.55)).frame(height: 1)
                                }
                            }
                    }
                    SettingsTipText(text: "「游戏」总开关关掉时,单个小游戏跟着一起隐藏;想分开控制就让总开关保持启用。")
                        .padding(.top, 6)
                }
                .padding(.leading, 10)
                .overlay(alignment: .leading) {
                    Rectangle()
                        .fill(palette.border.opacity(0.6))
                        .frame(width: 2)
                }
                .padding(.leading, 10)
            }
        }
        .padding(.bottom, 2)
    }

    private func gate(of featureId: String) -> String {
        let value = gates[featureId] ?? "on"
        return ["on", "off", "adult"].contains(value) ? value : "on"
    }

    private func setGate(_ featureId: String, state: String) {
        var next = SettingsFeatureGateStore.read(userId: resolvedTargetId)
        if state == "on" {
            next.removeValue(forKey: featureId)
        } else if state == "off" || state == "adult" {
            next[featureId] = state
        }
        gates = next
        SettingsFeatureGateStore.write(next, userId: resolvedTargetId)
    }

    private func resetAll() {
        SettingsFeatureGateStore.remove(userId: resolvedTargetId)
        gates = [:]
        env.showMobileToast("已恢复默认", style: .success)
    }

    private func setup() async {
        if targetId == nil { targetId = myId }
        gates = SettingsFeatureGateStore.read(userId: resolvedTargetId)
        guard isOwner else { return }
        do {
            let list: [MemberItem] = try await env.api.get("/member/list")
            var mapped = list.map { member in
                SettingsFeatureMemberOption(
                    id: member.id,
                    name: (member.nickname?.isEmpty == false ? member.nickname! : (member.username?.isEmpty == false ? member.username! : String(member.id)))
                )
            }
            if let myId, !mapped.contains(where: { $0.id == myId }) {
                mapped.append(SettingsFeatureMemberOption(id: myId, name: targetName))
            }
            members = mapped
        } catch {
            members = []
        }
    }
}

private struct SettingsFeatureMemberOption: Identifiable, Equatable {
    let id: Int64
    let name: String
}

struct SettingsFeatureModule: Identifiable {
    let id: String
    let title: String
}

struct SettingsFeatureGroup: Identifiable {
    let id: String
    let title: String
    let modules: [SettingsFeatureModule]
}

struct SettingsFeatureGame: Identifiable {
    let key: String
    let title: String
    var id: String { key }
}

enum SettingsFeatureGateStore {
    static let prefix = "ihomy:feature-gates:u"

    static func key(userId: Int64?) -> String {
        "\(prefix)\(userId.map { String($0) } ?? "guest"):v1"
    }

    static func read(userId: Int64?) -> [String: String] {
        let key = key(userId: userId)
        var raw: String?
        if let text = UserDefaults.standard.string(forKey: key) {
            raw = text
        } else if let data = UserDefaults.standard.data(forKey: key) {
            raw = String(data: data, encoding: .utf8)
        }
        guard let raw, let data = raw.data(using: .utf8),
              let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            return [:]
        }
        var out: [String: String] = [:]
        for (featureId, value) in object {
            guard let state = value as? String, ["off", "adult"].contains(state), !featureId.isEmpty else { continue }
            out[featureId] = state
        }
        return out
    }

    static func write(_ gates: [String: String], userId: Int64?) {
        var out: [String: String] = [:]
        for (featureId, state) in gates where !featureId.isEmpty && ["off", "adult"].contains(state) {
            out[featureId] = state
        }
        let key = key(userId: userId)
        guard !out.isEmpty else {
            UserDefaults.standard.removeObject(forKey: key)
            return
        }
        guard let data = try? JSONSerialization.data(withJSONObject: out),
              let text = String(data: data, encoding: .utf8) else { return }
        UserDefaults.standard.set(text, forKey: key)
    }

    static func remove(userId: Int64?) {
        UserDefaults.standard.removeObject(forKey: key(userId: userId))
    }
}

enum SettingsFeatureCatalog {
    static let groups: [SettingsFeatureGroup] = ModuleCatalog.groups.compactMap { group in
        let modules = group.modules
            .filter { $0.id != "settings" && $0.id != "ops" }
            .map { SettingsFeatureModule(id: $0.id, title: $0.title) }
        guard !modules.isEmpty else { return nil }
        return SettingsFeatureGroup(id: group.id, title: group.title, modules: modules)
    }

    static let games: [SettingsFeatureGame] = [
        SettingsFeatureGame(key: "homestead", title: "瓦舍炊烟"),
        SettingsFeatureGame(key: "petlink", title: "宠物连连看-ihomy版"),
        SettingsFeatureGame(key: "sudoku", title: "数独"),
        SettingsFeatureGame(key: "arrow-escape", title: "箭头出逃"),
        SettingsFeatureGame(key: "huarong", title: "华容道"),
        SettingsFeatureGame(key: "2048", title: "2048"),
        SettingsFeatureGame(key: "minesweeper", title: "扫雷"),
        SettingsFeatureGame(key: "solitaire", title: "纸牌接龙"),
        SettingsFeatureGame(key: "spider", title: "蜘蛛纸牌"),
        SettingsFeatureGame(key: "freecell", title: "空当接龙"),
        SettingsFeatureGame(key: "tetris", title: "俄罗斯方块"),
        SettingsFeatureGame(key: "snake", title: "贪吃蛇"),
        SettingsFeatureGame(key: "chinese-checkers", title: "跳棋"),
        SettingsFeatureGame(key: "gomoku", title: "五子棋"),
        SettingsFeatureGame(key: "eight_ball", title: "双人八球"),
        SettingsFeatureGame(key: "mahjong", title: "麻将"),
        SettingsFeatureGame(key: "ludo", title: "飞行棋"),
        SettingsFeatureGame(key: "doudizhu", title: "斗地主"),
        SettingsFeatureGame(key: "mahjong3d", title: "立体麻将"),
        SettingsFeatureGame(key: "guandan", title: "掼蛋"),
        SettingsFeatureGame(key: "baohuang", title: "保皇"),
        SettingsFeatureGame(key: "gouji", title: "够级"),
        SettingsFeatureGame(key: "xiangqi", title: "中国象棋"),
        SettingsFeatureGame(key: "reversi", title: "黑白棋"),
        SettingsFeatureGame(key: "match3", title: "消消乐"),
        SettingsFeatureGame(key: "bubble", title: "泡泡龙"),
        SettingsFeatureGame(key: "space-cadet", title: "三维弹球·太空军校生"),
        SettingsFeatureGame(key: "trex", title: "小恐龙快跑")
    ]
}
