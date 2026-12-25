import SwiftUI

/// 世界时间:城市、时区、分组与偏移口径逐条对齐 Web `utils/tools/worldTime.js`。
struct WorldTimeToolView: View {
    @Environment(AppEnvironment.self) private var env
    @State private var query = ""

    var body: some View {
        let palette = env.theme.palette
        TimelineView(.periodic(from: .now, by: 1)) { context in
            let now = context.date
            let filtered = ToolsWorldTimeEngine.cities(regions: filteredRegions, query: query)
            ScrollView {
                VStack(spacing: 14) {
                    ToolsToolbarBar {
                        ToolsPageTitle(title: "世界时间")
                    } trailing: {
                        Text("本机 \(ToolsWorldTimeEngine.offsetLabel(for: TimeZone.current, at: now))")
                            .font(.system(size: 11.5, weight: .medium))
                            .foregroundStyle(palette.textSecondary)
                            .padding(.horizontal, 9)
                            .padding(.vertical, 5)
                            .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    }

                    localCard(now: now)

                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textTertiary)
                        TextField("搜索城市、地区或时区", text: $query)
                            .font(.system(size: 14))
                            .foregroundStyle(palette.text)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                        if !query.isEmpty {
                            Button {
                                query = ""
                            } label: {
                                Image(systemName: "xmark.circle.fill")
                                    .font(.system(size: 15))
                                    .foregroundStyle(palette.textTertiary)
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("清空搜索")
                        }
                    }
                    .padding(.horizontal, 12)
                    .frame(height: 42)
                    .background(palette.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(palette.border, lineWidth: 1))

                    if filtered.isEmpty {
                        EmptyStateView(icon: "globe", title: "没有匹配的城市", message: "换个城市名、地区或时区标识试试")
                    } else {
                        ForEach(filtered, id: \.region.id) { group in
                            VStack(alignment: .leading, spacing: 8) {
                                HStack(spacing: 6) {
                                    Text(group.region.label)
                                        .font(.system(size: 13, weight: .semibold))
                                        .foregroundStyle(palette.textSecondary)
                                    Text("\(group.cities.count)")
                                        .font(.system(size: 10.5, weight: .medium))
                                        .foregroundStyle(palette.textTertiary)
                                        .padding(.horizontal, 6)
                                        .padding(.vertical, 1.5)
                                        .background(palette.cardSecondary.opacity(0.8), in: Capsule())
                                    Spacer(minLength: 0)
                                }
                                .padding(.top, 2)

                                VStack(spacing: 0) {
                                    ForEach(Array(group.cities.enumerated()), id: \.element.id) { index, city in
                                        cityRow(city, now: now, showDivider: index < group.cities.count - 1)
                                    }
                                }
                                .background(palette.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                            }
                        }
                    }

                    HStack(spacing: 6) {
                        Image(systemName: "lock.shield")
                            .font(.system(size: 11))
                        Text("按本机时钟与系统时区计算，不联网")
                            .font(.system(size: 11.5))
                    }
                    .foregroundStyle(palette.textTertiary)
                    .padding(.top, 2)
                }
                .padding(.horizontal, env.layout.isMobileLayout ? 14 : 22)
                .padding(.top, 10)
                .padding(.bottom, 30)
                .frame(maxWidth: 760)
                .frame(maxWidth: .infinity)
            }
            .background { background(palette) }
            .scrollDismissesKeyboard(.interactively)
        }
        .navigationTitle("世界时间")
    }

    private var filteredRegions: [ToolsWorldRegion] {
        ToolsWorldTimeEngine.regions
    }

    @ViewBuilder
    private func background(_ palette: ThemePalette) -> some View {
        if palette.isWarm {
            if env.layout.isMobileLayout {
                WarmStudioPaperBackground(palette: palette).ignoresSafeArea()
            } else {
                WarmPaperBackground(palette: palette)
            }
        } else {
            palette.background.ignoresSafeArea()
        }
    }

    private func localCard(now: Date) -> some View {
        let palette = env.theme.palette
        return HStack(alignment: .center, spacing: 12) {
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Circle()
                        .fill(palette.green)
                        .frame(width: 6, height: 6)
                    Text("本地时间")
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(palette.textSecondary)
                    Text("本机")
                        .font(.system(size: 10.5))
                        .foregroundStyle(palette.textTertiary)
                        .padding(.horizontal, 5)
                        .padding(.vertical, 1)
                        .background(palette.cardSecondary.opacity(0.7), in: RoundedRectangle(cornerRadius: 4, style: .continuous))
                }
                Text(ToolsWorldTimeEngine.timeString(now, timeZone: .current))
                    .font(.system(size: 30, weight: .bold, design: .rounded))
                    .monospacedDigit()
                    .foregroundStyle(palette.isWarm ? palette.accent : palette.brand)
                Text(ToolsWorldTimeEngine.dateString(now, timeZone: .current))
                    .font(.system(size: 12.5))
                    .foregroundStyle(palette.textSecondary)
            }
            Spacer(minLength: 8)
            VStack(alignment: .trailing, spacing: 6) {
                Text(ToolsWorldTimeEngine.offsetLabel(for: .current, at: now))
                    .font(ToolsUI.mono(12, .semibold))
                    .foregroundStyle(palette.textSecondary)
                Text(TimeZone.current.identifier)
                    .font(.system(size: 10.5))
                    .foregroundStyle(palette.textTertiary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
            }
        }
        .padding(16)
        .background(palette.brand.opacity(palette.isWarm ? 0.08 : 0.12), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(palette.brand.opacity(0.22), lineWidth: 1))
    }

    private func cityRow(_ city: ToolsWorldCity, now: Date, showDivider: Bool) -> some View {
        let palette = env.theme.palette
        let zone = TimeZone(identifier: city.tz) ?? .current
        let dayDiff = ToolsWorldTimeEngine.dayDiff(now, target: zone)
        return VStack(spacing: 0) {
            HStack(alignment: .center, spacing: 10) {
                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 6) {
                        Text(city.name)
                            .font(.system(size: 14.5, weight: .semibold))
                            .foregroundStyle(palette.text)
                        dayBadge(dayDiff, palette: palette)
                    }
                    Text(city.tz)
                        .font(.system(size: 10.5))
                        .foregroundStyle(palette.textTertiary)
                        .lineLimit(1)
                }
                Spacer(minLength: 6)
                VStack(alignment: .trailing, spacing: 3) {
                    Text(ToolsWorldTimeEngine.timeString(now, timeZone: zone))
                        .font(.system(size: 21, weight: .semibold, design: .rounded))
                        .monospacedDigit()
                        .foregroundStyle(palette.text)
                    HStack(spacing: 6) {
                        Text(ToolsWorldTimeEngine.dateString(now, timeZone: zone))
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textSecondary)
                        Text(ToolsWorldTimeEngine.offsetLabel(for: zone, at: now))
                            .font(ToolsUI.mono(10.5, .medium))
                            .foregroundStyle(palette.textTertiary)
                    }
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 11)
            if showDivider {
                Rectangle()
                    .fill(palette.line)
                    .frame(height: 1)
                    .padding(.leading, 14)
            }
        }
    }

    @ViewBuilder
    private func dayBadge(_ diff: Int, palette: ThemePalette) -> some View {
        if diff != 0 {
            let text: String = {
                switch diff {
                case 1: return "明天"
                case -1: return "昨天"
                case let d where d > 1: return "快 \(d) 天"
                default: return "慢 \(-diff) 天"
                }
            }()
            Text(text)
                .font(.system(size: 10, weight: .medium))
                .foregroundStyle(diff > 0 ? palette.green : palette.warning)
                .padding(.horizontal, 5)
                .padding(.vertical, 1.5)
                .background((diff > 0 ? palette.green : palette.warning).opacity(0.12), in: RoundedRectangle(cornerRadius: 5, style: .continuous))
        }
    }
}

// MARK: - 城市数据

struct ToolsWorldCity: Identifiable, Hashable {
    let id: String
    let name: String
    let tz: String
}

struct ToolsWorldRegion: Identifiable, Hashable {
    let id: String
    let label: String
    let cities: [ToolsWorldCity]
}

enum ToolsWorldTimeEngine {
    static let regions: [ToolsWorldRegion] = [
        region("asia", "亚洲", [
            ("beijing", "北京", "Asia/Shanghai"), ("hongkong", "香港", "Asia/Hong_Kong"),
            ("taipei", "台北", "Asia/Taipei"), ("tokyo", "东京", "Asia/Tokyo"),
            ("seoul", "首尔", "Asia/Seoul"), ("singapore", "新加坡", "Asia/Singapore"),
            ("bangkok", "曼谷", "Asia/Bangkok"), ("newdelhi", "新德里", "Asia/Kolkata"),
            ("dubai", "迪拜", "Asia/Dubai"),
        ]),
        region("europe", "欧洲", [
            ("london", "伦敦", "Europe/London"), ("paris", "巴黎", "Europe/Paris"),
            ("berlin", "柏林", "Europe/Berlin"), ("rome", "罗马", "Europe/Rome"),
            ("madrid", "马德里", "Europe/Madrid"), ("moscow", "莫斯科", "Europe/Moscow"),
            ("istanbul", "伊斯坦布尔", "Europe/Istanbul"), ("reykjavik", "雷克雅未克", "Atlantic/Reykjavik"),
        ]),
        region("americas", "美洲", [
            ("newYork", "纽约", "America/New_York"), ("chicago", "芝加哥", "America/Chicago"),
            ("losAngeles", "洛杉矶", "America/Los_Angeles"), ("toronto", "多伦多", "America/Toronto"),
            ("vancouver", "温哥华", "America/Vancouver"), ("mexicoCity", "墨西哥城", "America/Mexico_City"),
            ("saoPaulo", "圣保罗", "America/Sao_Paulo"), ("buenosAires", "布宜诺斯艾利斯", "America/Argentina/Buenos_Aires"),
        ]),
        region("oceania", "大洋洲", [
            ("sydney", "悉尼", "Australia/Sydney"), ("melbourne", "墨尔本", "Australia/Melbourne"),
            ("perth", "珀斯", "Australia/Perth"), ("auckland", "奥克兰", "Pacific/Auckland"),
        ]),
        region("africa", "非洲", [
            ("cairo", "开罗", "Africa/Cairo"), ("johannesburg", "约翰内斯堡", "Africa/Johannesburg"),
            ("nairobi", "内罗毕", "Africa/Nairobi"), ("lagos", "拉各斯", "Africa/Lagos"),
        ]),
    ]

    private static func region(_ id: String, _ label: String, _ list: [(String, String, String)]) -> ToolsWorldRegion {
        ToolsWorldRegion(id: id, label: label, cities: list.map { ToolsWorldCity(id: $0.0, name: $0.1, tz: $0.2) })
    }

    static func cities(regions: [ToolsWorldRegion], query: String) -> [(region: ToolsWorldRegion, cities: [ToolsWorldCity])] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return regions.compactMap { region in
            let list = q.isEmpty ? region.cities : region.cities.filter {
                $0.name.lowercased().contains(q)
                    || $0.id.lowercased().contains(q)
                    || $0.tz.lowercased().contains(q)
                    || region.label.lowercased().contains(q)
            }
            return list.isEmpty ? nil : (region: region, cities: list)
        }
    }

    static func timeString(_ date: Date, timeZone: TimeZone) -> String {
        formatter("HH:mm:ss", zone: timeZone).string(from: date)
    }

    static func dateString(_ date: Date, timeZone: TimeZone) -> String {
        let parts = formatter("yyyy-MM-dd|EEE", zone: timeZone).string(from: date).split(separator: "|")
        let ymd = parts.first.map(String.init) ?? ""
        let week = parts.count > 1 ? String(parts[1]) : ""
        return "\(ymd) \(week)"
    }

    private static func formatter(_ format: String, zone: TimeZone) -> DateFormatter {
        let f = DateFormatter()
        f.locale = Locale(identifier: "zh_CN")
        f.calendar = Calendar(identifier: .gregorian)
        f.timeZone = zone
        f.dateFormat = format
        return f
    }

    static func offsetLabel(for zone: TimeZone, at date: Date) -> String {
        let seconds = zone.secondsFromGMT(for: date)
        if seconds == 0 { return "UTC" }
        let sign = seconds >= 0 ? "+" : "-"
        let totalMinutes = abs(seconds) / 60
        let hours = totalMinutes / 60
        let minutes = totalMinutes % 60
        return String(format: "UTC%@%02d:%02d", sign, hours, minutes)
    }

    /// 目标时区的「日」减本机时区的「日」。
    static func dayDiff(_ date: Date, target: TimeZone) -> Int {
        let local = dayNumber(date, zone: .current)
        let remote = dayNumber(date, zone: target)
        return remote - local
    }

    private static func dayNumber(_ date: Date, zone: TimeZone) -> Int {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = zone
        let c = cal.dateComponents([.year, .month, .day], from: date)
        let y = c.year ?? 1970, m = c.month ?? 1, d = c.day ?? 1
        let ms = Date.UTC(y: y, m: m, d: d)
        return Int(floor(ms / 86_400_000.0))
    }
}

private extension Date {
    static func UTC(y: Int, m: Int, d: Int) -> Double {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC") ?? .current
        let comps = DateComponents(year: y, month: m, day: d)
        return (cal.date(from: comps) ?? Date(timeIntervalSince1970: 0)).timeIntervalSince1970 * 1000
    }
}
