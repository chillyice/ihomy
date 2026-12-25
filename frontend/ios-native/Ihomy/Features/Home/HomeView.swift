import SwiftUI

struct HomeView: View {
    @Environment(AppEnvironment.self) private var env

    private struct ModuleEntry: Identifiable {
        let id: String
        let title: String
        let icon: String
        let stage: String
    }

    private let entries: [ModuleEntry] = [
        ModuleEntry(id: "album", title: "相册", icon: "photo.on.rectangle", stage: "阶段 1"),
        ModuleEntry(id: "schedule", title: "日程", icon: "calendar", stage: "阶段 1"),
        ModuleEntry(id: "chat", title: "消息", icon: "bubble.left.and.bubble.right", stage: "阶段 2"),
        ModuleEntry(id: "ledger", title: "记账", icon: "yensign.circle", stage: "阶段 3"),
        ModuleEntry(id: "health", title: "健康", icon: "heart.text.square", stage: "阶段 3"),
        ModuleEntry(id: "games", title: "游戏", icon: "gamecontroller", stage: "阶段 4")
    ]

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    greeting(palette: palette)
                    summaryCard(palette: palette)
                    moduleGrid(palette: palette)
                }
                .padding(.horizontal, 20)
                .padding(.top, 8)
                .padding(.bottom, 28)
                .frame(maxWidth: 720)
                .frame(maxWidth: .infinity)
            }
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("ihomy")
            .navigationBarTitleDisplayMode(.inline)
        }
    }

    private func greeting(palette: ThemePalette) -> some View {
        let user = env.session.user
        return VStack(alignment: .leading, spacing: 6) {
            Text("\(greetingText())，\(user?.displayName ?? "家人")")
                .font(.title2.weight(.bold))
                .foregroundStyle(palette.text)
            Text("\(user?.roleDisplayName ?? "成员") · 家庭空间")
                .font(.subheadline)
                .foregroundStyle(palette.textSecondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func summaryCard(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Label("今日", systemImage: "sun.max")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(palette.brand)
                Spacer()
                Text("V\(AppConfig.appVersion)")
                    .font(.caption)
                    .foregroundStyle(palette.textTertiary)
            }
            Text("首页聚合（日程、任务、提醒、相册回忆）将在阶段 1 接入原生。")
                .font(.subheadline)
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
            HStack(spacing: 8) {
                tagChip("日程", palette: palette)
                tagChip("任务", palette: palette)
                tagChip("提醒", palette: palette)
            }
        }
        .padding(18)
        .frame(maxWidth: .infinity, alignment: .leading)
        .glassSurface(cornerRadius: 24, fill: palette.card)
    }

    private func tagChip(_ text: String, palette: ThemePalette) -> some View {
        Text(text)
            .font(.caption.weight(.medium))
            .foregroundStyle(palette.leafInk)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(palette.leafWash, in: Capsule())
    }

    private func moduleGrid(palette: ThemePalette) -> some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 12)], spacing: 12) {
            ForEach(entries) { entry in
                moduleCard(entry, palette: palette)
            }
        }
    }

    private func moduleCard(_ entry: ModuleEntry, palette: ThemePalette) -> some View {
        HStack(spacing: 12) {
            ZStack {
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(palette.brand.opacity(0.12))
                Image(systemName: entry.icon)
                    .font(.system(size: 18, weight: .medium))
                    .foregroundStyle(palette.brand)
            }
            .frame(width: 40, height: 40)
            VStack(alignment: .leading, spacing: 2) {
                Text(entry.title)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(palette.text)
                Text(entry.stage)
                    .font(.caption2)
                    .foregroundStyle(palette.textTertiary)
            }
            Spacer(minLength: 0)
        }
        .padding(12)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(palette.border, lineWidth: 1)
        )
    }

    private func greetingText() -> String {
        let hour = Calendar.current.component(.hour, from: Date())
        switch hour {
        case 5..<11: return "早上好"
        case 11..<13: return "中午好"
        case 13..<18: return "下午好"
        case 18..<23: return "晚上好"
        default: return "夜深了"
        }
    }
}
