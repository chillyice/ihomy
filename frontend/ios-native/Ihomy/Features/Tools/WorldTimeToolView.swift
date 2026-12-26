import SwiftUI

/// 本机时区、日期和城市分组与 Web 世界时间页共用口径。
struct WorldTimeToolView: View {
    @Environment(AppEnvironment.self) private var env
    @State private var query = ""

    var body: some View {
        let palette = env.theme.palette
        let groups = ToolsWorldTimeEngine.cities(regions: ToolsWorldTimeEngine.regions, query: query)
        GeometryReader { bounds in
            let narrow = bounds.size.width <= 640
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 18) {
                    toolbar
                    TimelineView(.periodic(from: .now, by: 1)) { context in
                        localCard(now: context.date, narrow: narrow)
                    }
                    if groups.isEmpty {
                        CardBox {
                            Text("没有匹配的城市")
                                .font(.system(size: 14))
                                .foregroundStyle(palette.textSecondary)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 12)
                        }
                    }
                    ForEach(groups, id: \.region.id) { group in
                        VStack(alignment: .leading, spacing: 12) {
                            SectionTitle(title: group.region.label, trailing: String(group.cities.count))
                            LazyVGrid(columns: ToolsUI.adaptiveColumns(minWidth: narrow ? 160 : 210), spacing: 12) {
                                ForEach(group.cities) { city in
                                    TimelineView(.periodic(from: .now, by: 1)) { clock in
                                        cityCard(city, now: clock.date)
                                    }
                                }
                            }
                        }
                    }
                }
                .padding(.horizontal, narrow ? 12 : 20)
                .padding(.top, 10)
                .padding(.bottom, 30)
                .frame(maxWidth: 1120)
                .frame(maxWidth: .infinity)
            }
            .scrollDismissesKeyboard(.interactively)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("世界时间")
    }

    private var toolbar: some View {
        let palette = env.theme.palette
        return ToolsToolbarBar {
            HStack(spacing: 4) {
                TextField("搜索城市、地区或时区", text: $query)
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .frame(minHeight: 44)
                if !query.isEmpty {
                    Button { query = "" } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundStyle(palette.textTertiary)
                            .frame(width: 40, height: 44)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("清除搜索")
                }
            }
            .padding(.leading, 10)
            .padding(.trailing, 4)
            .frame(maxWidth: 220)
            .background(palette.card, in: RoundedRectangle(cornerRadius: 8))
            .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(palette.border, lineWidth: 1))
        } trailing: {
            Text("按本机时钟与系统时区计算")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    private func localCard(now: Date, narrow: Bool) -> some View {
        let palette = env.theme.palette
        let local = TimeZone.current
        let info = "\(local.identifier) · \(ToolsWorldTimeEngine.offsetLabel(for: local, at: now))"
        let time = Text(ToolsWorldTimeEngine.timeString(now, timeZone: local))
            .font(.system(size: narrow ? 30 : 34, weight: .semibold).monospacedDigit())
            .tracking(1)
            .foregroundStyle(palette.text)
        let date = Text(ToolsWorldTimeEngine.dateString(now, timeZone: local))
            .font(.system(size: 14))
            .foregroundStyle(palette.textSecondary)
        return CardBox(padding: 20) {
            VStack(alignment: .leading, spacing: 10) {
                SectionTitle(title: "本地时间", trailing: info)
                ViewThatFits(in: .horizontal) {
                    HStack(alignment: .firstTextBaseline, spacing: 14) {
                        time
                        date
                    }.fixedSize()
                    VStack(alignment: .leading, spacing: 6) {
                        time
                        date
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func cityCard(_ city: ToolsWorldCity, now: Date) -> some View {
        if let zone = TimeZone(identifier: city.tz) {
            let palette = env.theme.palette
            let local = zone.identifier == TimeZone.current.identifier
            let difference = ToolsWorldTimeEngine.dayDiff(now, target: zone)
            CardBox(padding: 14) {
                VStack(alignment: .leading, spacing: 8) {
                    HStack(spacing: 4) {
                        Text(city.name)
                            .font(.system(size: 14, weight: .medium))
                            .foregroundStyle(palette.text)
                            .lineLimit(1)
                            .minimumScaleFactor(0.82)
                        Spacer(minLength: 0)
                        Text(ToolsWorldTimeEngine.offsetLabel(for: zone, at: now))
                            .font(.system(size: 11))
                            .padding(.horizontal, 6)
                            .padding(.vertical, 1)
                            .background(palette.backgroundSecondary, in: Capsule())
                            .fixedSize()
                    }

                    Text(ToolsWorldTimeEngine.timeString(now, timeZone: zone))
                        .font(.system(size: 24, weight: .semibold).monospacedDigit())
                        .foregroundStyle(palette.text)

                    let date = Text(ToolsWorldTimeEngine.dateString(now, timeZone: zone))
                        .font(.system(size: 12))
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: 6) {
                            date
                            Spacer(minLength: 0)
                            dayBadge(difference, palette: palette)
                        }
                        .fixedSize(horizontal: true, vertical: false)
                        VStack(alignment: .leading, spacing: 4) {
                            date
                            dayBadge(difference, palette: palette)
                        }
                    }
                    HStack(spacing: 4) {
                        Text(city.tz).lineLimit(1).minimumScaleFactor(0.8)
                        if local {
                            Spacer(minLength: 0)
                            Text("本机").fontWeight(.semibold).foregroundStyle(palette.accent)
                        }
                    }
                    .font(.system(size: 11))
                }
                .foregroundStyle(palette.textSecondary)
                .accessibilityElement(children: .combine)
            }
            .overlay(RoundedRectangle(cornerRadius: palette.isWarm ? 16 : 20, style: .continuous)
                .strokeBorder(local ? palette.accent : .clear, lineWidth: 1))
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
                .font(.system(size: 11, weight: .medium))
                .foregroundStyle(diff > 0 ? palette.accent : palette.warning)
                .padding(.horizontal, 5)
                .padding(.vertical, 1.5)
                .background(palette.brand.opacity(diff > 0 ? 0.14 : 0.08), in: Capsule())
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
        formatter("yyyy-MM-dd EEEE", zone: timeZone).string(from: date)
    }

    // 每秒只格式化可见城市。时区和格式一经缓存便不再修改。
    private static let formatters: NSCache<NSString, DateFormatter> = {
        let cache = NSCache<NSString, DateFormatter>()
        cache.countLimit = 96
        return cache
    }()

    private static func formatter(_ format: String, zone: TimeZone) -> DateFormatter {
        let key = "\(zone.identifier)|\(format)" as NSString
        if let existing = formatters.object(forKey: key) { return existing }
        let f = DateFormatter()
        f.locale = Locale(identifier: "zh_CN")
        f.calendar = Calendar(identifier: .gregorian)
        f.timeZone = zone
        f.dateFormat = format
        formatters.setObject(f, forKey: key)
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
    static func dayDiff(_ date: Date, target: TimeZone, local: TimeZone = .current) -> Int {
        dayNumber(date, zone: target) - dayNumber(date, zone: local)
    }

    private static func dayNumber(_ date: Date, zone: TimeZone) -> Int {
        // 按当前时刻的 UTC 偏移跨越当地零点，避免用相差的小时数推算日期。
        let instant = date.timeIntervalSince1970 + Double(zone.secondsFromGMT(for: date))
        return Int(floor(instant / 86_400))
    }
}
