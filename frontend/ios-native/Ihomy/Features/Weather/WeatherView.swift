import SwiftUI
import Observation

// MARK: - 天气详情页(对应 Web views/weather/Weather.vue)

struct WeatherView: View {
    @Environment(AppEnvironment.self) private var env

    @State private var detail: WeatherDetail?
    @State private var astro: WeatherSunInfo?
    @State private var loading = true
    @State private var errorText: String?
    @State private var todayLabel = WeatherFormat.todayISO()
    @State private var lastLoadAt = Date()
    @State private var bgStore = WeatherBackgroundStore()
    @State private var loadedScope = ""
    @State private var revision = 0
    @State private var locationRevision = 0

    @AppStorage("ihomy:hourly-view") private var hourlyView = "chart"
    @AppStorage("ihomy:hourly-range") private var hourlyRange = "24h"
    @State private var openDate = ""
    @State private var airDetailOpen = false
    @State private var activeWarn: WeatherWarningItem?
    @State private var activeIndex: WeatherIndex?
    @State private var showBgSettings = false
    @State private var focus: WeatherMapFocus?

    private var isMobile: Bool { env.layout.isMobileLayout }
    private var columns: [GridItem] {
        if isMobile { return [GridItem(.flexible(), spacing: 12)] }
        return [GridItem(.adaptive(minimum: 320), spacing: 12)]
    }

    private var sortedWarnings: [WeatherWarningItem] {
        (detail?.warning ?? []).sorted {
            (WeatherColors.warnLevelOrder.firstIndex(of: $0.level ?? "") ?? -1) >
            (WeatherColors.warnLevelOrder.firstIndex(of: $1.level ?? "") ?? -1)
        }
    }

    private var todayHigh: Int? { detail?.daily?.first?.tempMax }
    private var todayLow: Int? { detail?.daily?.first?.tempMin }

    private var hourly72: [WeatherHour] { detail?.hourly72 ?? [] }
    private var effRange: String { hourlyRange == "72h" && !hourly72.isEmpty ? "72h" : "24h" }
    private var hourPoints: [WeatherHour] { effRange == "72h" ? hourly72 : (detail?.hourly ?? []) }

    private var minutelySummary: String {
        (detail?.minutely?.summary ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            ZStack(alignment: .top) {
                if bgStore.config().enabled, !bgStore.imageURL.isEmpty {
                    WeatherBgImageView(urlString: bgStore.imageURL)
                        .frame(maxWidth: .infinity)
                        .frame(height: 300)
                        .clipped()
                        .opacity(palette.isWarmDusk ? 0.3 : 0.22)
                        .overlay(
                            LinearGradient(
                                colors: [.clear, palette.background.opacity(0.85), palette.background],
                                startPoint: .top, endPoint: .bottom
                            )
                        )
                        .allowsHitTesting(false)
                }
                VStack(alignment: .leading, spacing: 14) {
                    if let errorText {
                        ErrorBanner(message: errorText) { Task { await load(background: false) } }
                    }
                    if loading && detail == nil && astro == nil {
                        LoadingBlock()
                    } else {
                        nowZone(palette: palette)
                        nextZone(palette: palette)
                        envZone(palette: palette)
                        if detail == nil && !loading {
                            if let astro {
                                WeatherTerminatorMapView(astro: astro, focus: $focus)
                            }
                            EmptyStateView(icon: "cloud.slash", title: "天气数据暂不可用(未配置凭证或服务异常)")
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 12)
                .padding(.bottom, 32)
                .frame(maxWidth: 1120)
                .frame(maxWidth: .infinity)
            }
        }
        .ihomyPageBackground(palette)
        .navigationTitle("天气")
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { await load(background: false) }
        .onReceive(NotificationCenter.default.publisher(for: .ihomyWeatherLocationChanged)) { event in
            if event.object as? String == env.session.familyScopeKey {
                locationRevision += 1
                loadedScope = ""
            }
        }
        .task(id: "\(env.session.familyScopeKey):\(locationRevision)") {
            if loadedScope != env.session.familyScopeKey {
                loadedScope = env.session.familyScopeKey
                detail = nil
                astro = nil
                bgStore = WeatherBackgroundStore()
                showBgSettings = false
                activeWarn = nil
                activeIndex = nil
                focus = nil
                openDate = ""
                airDetailOpen = false
            }
            await load(background: false)
            await tick()
        }
        .sheet(item: $activeWarn) { warn in
            warningSheet(warn, palette: palette)
        }
        .sheet(item: $activeIndex) { ix in
            indexSheet(ix, palette: palette)
        }
        .sheet(isPresented: $showBgSettings) {
            WeatherBackgroundSheet(store: bgStore, detail: detail, onChanged: {
                Task { await bgStore.load(env: env, detail: detail) }
            })
        }
    }

    // MARK: 定时刷新(30 分钟 + 跨零点)

    private func tick() async {
        while !Task.isCancelled {
            try? await Task.sleep(nanoseconds: 60_000_000_000)
            if Task.isCancelled { return }
            let today = WeatherFormat.todayISO()
            if today != todayLabel {
                todayLabel = today
                await load(background: true)
            } else if Date().timeIntervalSince(lastLoadAt) > 30 * 60 {
                await load(background: true)
            }
        }
    }

    private func load(background: Bool) async {
        revision += 1
        let request = revision
        let generation = env.session.sessionGeneration
        let scope = env.session.familyScopeKey
        if !background { loading = true }
        errorText = nil
        defer { if revision == request { loading = false } }
        async let weather = fetchDetail()
        async let sun = fetchAstro()
        let (newDetail, newAstro) = await (weather, sun)
        guard !Task.isCancelled, revision == request, generation == env.session.sessionGeneration,
              scope == env.session.familyScopeKey else { return }
        if let newDetail {
            detail = newDetail
        } else if !background, detail != nil {
            errorText = "天气数据刷新失败，已显示上次结果"
        }
        if let newAstro { astro = newAstro }
        lastLoadAt = Date()
        loading = false
        todayLabel = WeatherFormat.todayISO()
        await bgStore.load(env: env, detail: detail)
    }

    private func fetchDetail() async -> WeatherDetail? {
        if env.session.isLoggedIn {
            return try? await env.api.get("/public/weather/detail")
        }
        return try? await env.http.get("/public/weather/detail")
    }

    private func fetchAstro() async -> WeatherSunInfo? {
        if env.session.isLoggedIn {
            return try? await env.api.get("/public/sun-info")
        }
        return try? await env.http.get("/public/sun-info")
    }

    // MARK: L1 现在

    @ViewBuilder
    private func nowZone(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .firstTextBaseline) {
                Text("现在")
                    .font(.system(size: 12))
                    .tracking(0.5)
                    .foregroundStyle(palette.textTertiary)
                Spacer()
                if env.session.isLoggedIn {
                    Button("天气窗背景设置") { showBgSettings = true }
                        .font(.system(size: 13))
                        .foregroundStyle(palette.brand)
                        .buttonStyle(.plain)
                }
            }
            CardBox(padding: 20) {
                VStack(alignment: .leading, spacing: 14) {
                    HStack(alignment: .top, spacing: 16) {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("\(detail?.now?.city ?? "—") · \(todayLabel)")
                                .font(.system(size: 14, weight: palette.isWarm ? .semibold : .regular))
                                .foregroundStyle(palette.textSecondary)
                            HStack(alignment: .center, spacing: 10) {
                                HStack(spacing: 10) {
                                    WeatherGlyph(code: detail?.now?.iconCode ?? "100", size: isMobile ? 44 : 56)
                                        .foregroundStyle(palette.text)
                                    HStack(alignment: .top, spacing: 0) {
                                        Text(detail?.now?.temp.map { String($0) } ?? "—")
                                            .font(.system(size: isMobile ? 44 : 56, weight: .semibold))
                                            .foregroundStyle(palette.text)
                                        Text("°")
                                            .font(.system(size: isMobile ? 22 : 26, weight: .medium))
                                            .foregroundStyle(palette.textSecondary)
                                            .padding(.top, 6)
                                    }
                                }
                                VStack(alignment: .leading, spacing: 2) {
                                    HStack(spacing: 10) {
                                        Text("↑ \(todayHigh.map { String($0) } ?? "—")°")
                                            .foregroundStyle(WeatherColors.hiColor)
                                        Text("↓ \(todayLow.map { String($0) } ?? "—")°")
                                            .foregroundStyle(WeatherColors.loColor)
                                    }
                                    .font(.system(size: 14, weight: .semibold))
                                    Text(detail?.now?.text ?? "")
                                        .font(.system(size: 14))
                                        .foregroundStyle(palette.textSecondary)
                                }
                            }
                        }
                        Spacer(minLength: 4)
                        if !sortedWarnings.isEmpty {
                            warningsView(palette: palette)
                        }
                    }
                    metricsView(palette: palette)
                }
            }
        }
    }

    @ViewBuilder
    private func warningsView(palette: ThemePalette) -> some View {
        if sortedWarnings.count == 1, let w = sortedWarnings.first {
            let color = WeatherColors.warnLevelColor(w.level)
            Button {
                activeWarn = w
            } label: {
                HStack(alignment: .top, spacing: 8) {
                    Image(systemName: "exclamationmark.triangle.fill")
                        .foregroundStyle(color)
                        .font(.system(size: 18))
                    VStack(alignment: .leading, spacing: 2) {
                        Text("\(w.typeName ?? "") \(w.level ?? "")预警")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(color)
                        Text("\(WeatherFormat.dateTime(w.startTime)) ~ \(WeatherFormat.dateTime(w.endTime))")
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textSecondary)
                        Text(w.text ?? "")
                            .font(.system(size: 11))
                            .foregroundStyle(palette.text)
                            .multilineTextAlignment(.leading)
                            .lineLimit(4)
                    }
                }
                .padding(.vertical, 8)
                .padding(.leading, 10)
                .padding(.trailing, 10)
                .frame(maxWidth: isMobile ? 190 : 280, alignment: .leading)
                .background(color.opacity(0.08), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(Rectangle().fill(color).frame(width: 3), alignment: .leading)
            }
            .buttonStyle(.plain)
        } else {
            HStack(spacing: 6) {
                ForEach(sortedWarnings) { w in
                    Button {
                        activeWarn = w
                    } label: {
                        Image(systemName: "exclamationmark.triangle.fill")
                            .foregroundStyle(WeatherColors.warnLevelColor(w.level))
                            .font(.system(size: 22))
                            .padding(4)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("\(w.typeName ?? "") \(w.level ?? "")预警 · 查看预警详情")
                }
            }
        }
    }

    private func metricsView(palette: ThemePalette) -> some View {
        let metrics: [(String, String)] = [
            ("体感温度", "\(WeatherFormat.number(detail?.nowFull?.feelsLike))°"),
            ("湿度", "\(detail?.nowFull?.humidity.map { String($0) } ?? "—")%"),
            ("风向风力", "\(detail?.nowFull?.windDir ?? "—") \(detail?.nowFull?.windScale ?? "—")级"),
            ("风速", "\(WeatherFormat.number(detail?.nowFull?.windSpeed)) km/h"),
            ("降水量", "\(WeatherFormat.number(detail?.nowFull?.precip)) mm"),
            ("气压", "\(WeatherFormat.number(detail?.nowFull?.pressure)) hPa"),
            ("能见度", "\(WeatherFormat.number(detail?.nowFull?.vis)) km"),
            ("云量", "\(detail?.nowFull?.cloud.map { String($0) } ?? "—")%"),
            ("露点温度", "\(WeatherFormat.number(detail?.nowFull?.dew))°"),
        ]
        let cols = isMobile ? [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)]
            : [GridItem(.adaptive(minimum: 150), spacing: 10)]
        return LazyVGrid(columns: cols, alignment: .leading, spacing: 10) {
            ForEach(metrics, id: \.0) { item in
                VStack(alignment: .leading, spacing: 4) {
                    Text(item.0)
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textSecondary)
                    Text(item.1)
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .background(palette.cardSecondary.opacity(palette.isWarm ? 0.8 : 0.6), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
        }
    }

    // MARK: L2 未来

    @ViewBuilder
    private func nextZone(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("未来")
                .font(.system(size: 12))
                .tracking(0.5)
                .foregroundStyle(palette.textTertiary)
            if !hourPoints.isEmpty {
                hourlyCard(palette: palette)
            }
            if let daily = detail?.daily, !daily.isEmpty {
                dailyCard(daily, palette: palette)
            }
        }
    }

    @ViewBuilder
    private func hourlyCard(palette: ThemePalette) -> some View {
        CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .center) {
                    Text("逐小时预报")
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                    Spacer()
                    HStack(spacing: 6) {
                        segment([("24h", "24H"), ("72h", "72H")], selected: effRange == "24h" ? "24h" : "72h") { key in
                            hourlyRange = key
                        }
                        segment([("chart", "折线"), ("cards", "卡片")], selected: hourlyView == "cards" ? "cards" : "chart") { key in
                            hourlyView = key
                        }
                    }
                }
                if !minutelySummary.isEmpty {
                    Text("💧 \(minutelySummary)")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.text)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.brand.opacity(0.09), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
                if hourlyView == "cards" {
                    hourlyCards(palette: palette)
                } else {
                    WeatherHourlyChartView(points: hourPoints, is72h: effRange == "72h")
                }
            }
        }
    }

    private func segment(_ options: [(String, String)], selected: String, onPick: @escaping (String) -> Void) -> some View {
        let palette = env.theme.palette
        return HStack(spacing: 2) {
            ForEach(options, id: \.0) { key, title in
                Button {
                    onPick(key)
                } label: {
                    Group {
                        switch key {
                        case "chart": Image(systemName: "chart.xyaxis.line")
                        case "cards": Image(systemName: "square.grid.2x2")
                        default: Text(title).fixedSize()
                        }
                    }
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(selected == key ? palette.brand : palette.textSecondary)
                    .frame(minWidth: 16, minHeight: 18)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(selected == key ? palette.card : Color.clear, in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text(title))
                .accessibilityAddTraits(selected == key ? .isSelected : [])
            }
        }
        .padding(2)
        .background(palette.backgroundSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
    }

    private func hourlyCards(palette: ThemePalette) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(Array(hourPoints.enumerated()), id: \.offset) { index, h in
                    let dayStart = effRange == "72h" && (index == 0 || String(h.fxTime.prefix(10)) != String(hourPoints[index - 1].fxTime.prefix(10)))
                    if dayStart {
                        Text(WeatherFormat.md(h.fxTime))
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(palette.textSecondary)
                            .padding(.horizontal, 6)
                    }
                    VStack(spacing: 4) {
                        Text(WeatherFormat.hour(h.fxTime))
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(palette.textSecondary)
                        WeatherGlyph(code: h.icon, size: 20)
                            .foregroundStyle(palette.text)
                        Text("\(h.temp ?? 0)°")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(palette.text)
                        Text(h.text ?? "")
                            .font(.system(size: 10))
                            .foregroundStyle(palette.textSecondary)
                            .lineLimit(1)
                        if let pop = h.pop, pop > 0 {
                            Text("💧 \(pop)%")
                                .font(.system(size: 10))
                                .foregroundStyle(palette.textSecondary)
                        }
                        Text("\(h.windDir ?? "") \(h.windScale ?? "")级")
                            .font(.system(size: 10))
                            .foregroundStyle(palette.textTertiary)
                            .lineLimit(1)
                    }
                    .frame(width: 76)
                    .padding(.vertical, 10)
                    .padding(.horizontal, 4)
                    .background(palette.cardSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
            }
        }
    }

    @ViewBuilder
    private func dailyCard(_ daily: [WeatherDaily], palette: ThemePalette) -> some View {
        let allMin = daily.compactMap { $0.tempMin }.min() ?? 0
        let allMax = daily.compactMap { $0.tempMax }.max() ?? 1
        let range = max(Double(allMax - allMin), 1)
        CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 2) {
                Text("10 天预报")
                    .font(.system(size: 12.5, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .padding(.bottom, 8)
                ForEach(daily) { row in
                    let isOpen = openDate == row.fxDate
                    VStack(spacing: 0) {
                        Button {
                            openDate = isOpen ? "" : row.fxDate
                        } label: {
                            HStack(spacing: isMobile ? 4 : 10) {
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(WeatherFormat.md(row.fxDate))
                                        .font(.system(size: 13, weight: .semibold))
                                        .foregroundStyle(palette.text)
                                    Text(WeatherFormat.weekday(row.fxDate))
                                        .font(.system(size: 10))
                                        .foregroundStyle(palette.textTertiary)
                                }
                                .frame(width: isMobile ? 42 : 52, alignment: .leading)

                                HStack(spacing: 6) {
                                    WeatherGlyph(code: row.iconDay, size: 18)
                                        .foregroundStyle(palette.text)
                                    Text(row.textDay ?? "")
                                        .font(.system(size: 12))
                                        .foregroundStyle(palette.text)
                                        .lineLimit(1)
                                    if !isMobile {
                                        WeatherGlyph(code: row.iconNight, size: 15)
                                            .foregroundStyle(palette.textSecondary)
                                            .padding(.leading, 4)
                                        Text(row.textNight ?? "")
                                            .font(.system(size: 11))
                                            .foregroundStyle(palette.textSecondary)
                                            .lineLimit(1)
                                    }
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)

                                HStack(spacing: isMobile ? 4 : 8) {
                                    Text("\(row.tempMin.map { String($0) } ?? "—")°")
                                        .font(.system(size: 12, weight: .medium))
                                        .foregroundStyle(WeatherColors.loColor)
                                        .frame(minWidth: isMobile ? 24 : 30, alignment: .trailing)
                                    GeometryReader { geo in
                                        let lo = Double(row.tempMin ?? allMin)
                                        let hi = Double(row.tempMax ?? allMax)
                                        let trackW = geo.size.width
                                        let left = CGFloat((lo - Double(allMin)) / range) * trackW
                                        let width = max(CGFloat((hi - lo) / range) * trackW, 4)
                                        let avgLeft = CGFloat(((lo + hi) / 2 - Double(allMin)) / range) * trackW
                                        ZStack(alignment: .leading) {
                                            Capsule().fill(palette.backgroundSecondary.opacity(0.85))
                                                .frame(height: 5)
                                            Capsule()
                                                .fill(LinearGradient(colors: [WeatherColors.tempColor(lo), WeatherColors.tempColor(hi)], startPoint: .leading, endPoint: .trailing))
                                                .frame(width: width, height: 5)
                                                .offset(x: left)
                                            Circle()
                                                .fill(palette.card)
                                                .frame(width: 7, height: 7)
                                                .overlay(Circle().strokeBorder(palette.border, lineWidth: 1))
                                                .offset(x: max(0, min(trackW - 7, avgLeft - 3.5)))
                                        }
                                        .frame(height: 10)
                                    }
                                    .frame(width: isMobile ? (env.layout.size.width <= 400 ? 64 : 76) : 150, height: 10)
                                    Text("\(row.tempMax.map { String($0) } ?? "—")°")
                                        .font(.system(size: 12, weight: .medium))
                                        .foregroundStyle(WeatherColors.hiColor)
                                        .frame(minWidth: isMobile ? 24 : 30, alignment: .leading)
                                }
                                Image(systemName: "chevron.right")
                                    .font(.system(size: 10, weight: .semibold))
                                    .foregroundStyle(palette.textTertiary)
                                    .rotationEffect(.degrees(isOpen ? 90 : 0))
                            }
                            .padding(.vertical, 9)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)

                        if isOpen {
                            LazyVGrid(columns: [GridItem(.adaptive(minimum: 140), spacing: 8)], alignment: .leading, spacing: 8) {
                                detailCell("夜间天气", "\(row.textNight ?? "—")", palette: palette)
                                detailCell("降水概率", "\(row.pop.map { String($0) } ?? "—")%", palette: palette)
                                detailCell("降水量", "\(WeatherFormat.number(row.precip)) mm", palette: palette)
                                detailCell("湿度", "\(row.humidity.map { String($0) } ?? "—")%", palette: palette)
                                detailCell("风向风力", "\(row.windDirDay ?? "") \(row.windScaleDay ?? "")级", palette: palette)
                                detailCell("紫外线", row.uvIndex ?? "—", palette: palette)
                                detailCell("日出 / 日落", "☀ \(WeatherFormat.hour(row.sunrise)) / 🌙 \(WeatherFormat.hour(row.sunset))", palette: palette)
                            }
                            .padding(.bottom, 10)
                        }
                    }
                    if row.id != daily.last?.id {
                        Divider().overlay(palette.border.opacity(0.6))
                    }
                }
            }
        }
    }

    private func detailCell(_ label: String, _ value: String, palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(label)
                .font(.system(size: 10))
                .foregroundStyle(palette.textTertiary)
            Text(value)
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(palette.text)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(palette.cardSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
    }

    // MARK: L3 空气与天空

    @ViewBuilder
    private func envZone(palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("空气与天空")
                .font(.system(size: 12))
                .tracking(0.5)
                .foregroundStyle(palette.textTertiary)
            if let air = detail?.air {
                airCard(air, palette: palette)
            }
            if let astro {
                WeatherTerminatorMapView(astro: astro, focus: $focus)
            }
            if let indices = detail?.indices, !indices.isEmpty {
                indicesCard(indices, palette: palette)
            }
        }
    }

    @ViewBuilder
    private func airCard(_ air: WeatherAir, palette: ThemePalette) -> some View {
        CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text("空气质量")
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                    Spacer()
                    Button(airDetailOpen ? "收起空气质量详情" : "展开空气质量详情") {
                        airDetailOpen.toggle()
                    }
                    .font(.system(size: 12))
                    .foregroundStyle(palette.brand)
                    .buttonStyle(.plain)
                }
                let level = Int(air.level ?? "2") ?? 2
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(air.aqi ?? "—")
                        .font(.system(size: 26, weight: .bold))
                        .foregroundStyle(WeatherColors.aqiColor(level))
                    Text(air.category ?? "")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                    if let primary = air.primary, !primary.isEmpty {
                        Text("首要污染物: \(primary)")
                            .font(.system(size: 11))
                            .foregroundStyle(palette.textSecondary)
                    }
                    Text("PM2.5 \(air.pm2p5 ?? "—")")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textSecondary)
                }
                if let advice = air.adviceGeneral, !advice.isEmpty {
                    adviceRow("健康提示", advice, palette: palette)
                }
                if airDetailOpen {
                    let items: [(String, String?)] = [("PM10", air.pm10), ("NO₂", air.no2), ("SO₂", air.so2), ("O₃", air.o3), ("CO", air.co)]
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 90), spacing: 8)], alignment: .leading, spacing: 8) {
                        ForEach(items, id: \.0) { item in
                            HStack(spacing: 4) {
                                Text(item.0).foregroundStyle(palette.textSecondary)
                                Text(item.1 ?? "—").foregroundStyle(palette.text)
                            }
                            .font(.system(size: 12))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 5)
                            .background(palette.cardSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                        }
                    }
                    if let advice = air.adviceSensitive, !advice.isEmpty {
                        adviceRow("敏感人群", advice, palette: palette)
                    }
                    if let points = detail?.airHourly, points.count >= 2 {
                        WeatherAirChartView(points: points)
                    }
                    if let days = detail?.airDaily, !days.isEmpty {
                        VStack(alignment: .leading, spacing: 6) {
                            Text("未来 3 天")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(palette.text)
                            ForEach(days) { d in
                                let color = WeatherColors.aqiColor(d.levelValue)
                                HStack(spacing: 8) {
                                    Text(WeatherFormat.md(d.fxDate))
                                        .font(.system(size: 12, weight: .semibold))
                                        .foregroundStyle(palette.text)
                                        .frame(width: 44, alignment: .leading)
                                    Text("\(d.aqiValue)")
                                        .font(.system(size: 13, weight: .bold))
                                        .foregroundStyle(color)
                                    Text(d.category ?? "")
                                        .font(.system(size: 11))
                                        .foregroundStyle(color)
                                        .padding(.horizontal, 7)
                                        .padding(.vertical, 2)
                                        .background(color.opacity(0.14), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                                    if let p = d.primary, !p.isEmpty {
                                        Text(p)
                                            .font(.system(size: 11))
                                            .foregroundStyle(palette.textSecondary)
                                    }
                                    Spacer()
                                }
                                .padding(.vertical, 5)
                                .padding(.leading, 10)
                                .background(palette.cardSecondary.opacity(0.5), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                                .overlay(Rectangle().fill(color).frame(width: 3), alignment: .leading)
                            }
                        }
                        .padding(.top, 4)
                    }
                }
            }
        }
    }

    private func adviceRow(_ label: String, _ text: String, palette: ThemePalette) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 6) {
            Text(label)
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(palette.brand)
            Text(text)
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.cardSecondary.opacity(0.5), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }

    @ViewBuilder
    private func indicesCard(_ indices: [WeatherIndex], palette: ThemePalette) -> some View {
        CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 10) {
                Text("生活指数")
                    .font(.system(size: 12.5, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                LazyVGrid(columns: [GridItem(.adaptive(minimum: isMobile ? 150 : 260), spacing: 10)], alignment: .leading, spacing: 10) {
                    ForEach(indices) { ix in
                        Button {
                            activeIndex = ix
                        } label: {
                            HStack(spacing: 6) {
                                Image(systemName: indexSymbol(ix.name))
                                    .font(.system(size: 14))
                                    .foregroundStyle(palette.brand)
                                    .frame(width: 18)
                                    .accessibilityHidden(true)
                                Text(ix.name ?? "")
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundStyle(palette.text)
                                Spacer(minLength: 0)
                                Text(ix.category ?? "")
                                    .font(.system(size: 11, weight: .medium))
                                    .foregroundStyle(indexToneColor(ix.category, palette: palette))
                                    .layoutPriority(1)
                            }
                            .multilineTextAlignment(.leading)
                            .padding(.horizontal, 8)
                            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                            .background(palette.cardSecondary.opacity(0.5), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private func indexSymbol(_ name: String?) -> String {
        switch name {
        case "运动指数": return "figure.run"
        case "洗车指数": return "car"
        case "穿衣指数": return "tshirt"
        case "钓鱼指数": return "fish"
        case "紫外线指数": return "sun.max"
        case "旅游指数": return "suitcase"
        case "过敏指数": return "leaf"
        case "舒适度指数": return "face.smiling"
        case "感冒指数": return "cross.case"
        case "空气污染扩散条件指数": return "wind"
        case "空调开启指数": return "fan"
        case "太阳镜指数": return "sunglasses"
        case "化妆指数": return "paintbrush"
        case "晾晒指数": return "sun.haze"
        case "交通指数": return "tram"
        case "防晒指数": return "beach.umbrella"
        default: return "gauge.medium"
        }
    }

    private func indexToneColor(_ category: String?, palette: ThemePalette) -> Color {
        switch WeatherColors.indexCatTone(category) {
        case "good": return palette.green
        case "fair": return Color(hex: 0x9A8A3A)
        case "poor": return Color(hex: 0xCC7A3A)
        case "bad": return palette.danger
        default: return palette.brand
        }
    }

    // MARK: 弹窗

    private func warningSheet(_ warn: WeatherWarningItem, palette: ThemePalette) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 8) {
                    Image(systemName: "exclamationmark.triangle.fill")
                        .foregroundStyle(WeatherColors.warnLevelColor(warn.level))
                        .font(.system(size: 22))
                    Text("\(warn.typeName ?? "") \(warn.level ?? "")预警")
                        .font(.system(size: 17, weight: .semibold))
                        .foregroundStyle(WeatherColors.warnLevelColor(warn.level))
                }
                Text("\(WeatherFormat.dateTime(warn.startTime)) ~ \(WeatherFormat.dateTime(warn.endTime))")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
                if let sender = warn.senderName, !sender.isEmpty {
                    Text("发布: \(sender)")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textSecondary)
                }
                Text(warn.text ?? "")
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .fixedSize(horizontal: false, vertical: true)
                if let guide = warn.instruction, !guide.isEmpty {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("防御指南")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(palette.textSecondary)
                        Text(guide)
                            .font(.system(size: 13))
                            .foregroundStyle(palette.text)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(palette.cardSecondary.opacity(0.6), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
            }
            .padding(18)
        }
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .presentationBackground {
            Group {
                if palette.isWarm {
                    WarmStudioPaperBackground(palette: palette)
                } else {
                    palette.background
                }
            }
        }
    }

    private func indexSheet(_ ix: WeatherIndex, palette: ThemePalette) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                Text(ix.name ?? "")
                    .font(.system(size: 17, weight: .semibold))
                    .foregroundStyle(palette.text)
                Text(ix.category ?? "")
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(indexToneColor(ix.category, palette: palette))
                Text(ix.text ?? "")
                    .font(.system(size: 14))
                    .foregroundStyle(palette.text)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .padding(18)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .presentationBackground {
            Group {
                if palette.isWarm {
                    WarmStudioPaperBackground(palette: palette)
                } else {
                    palette.background
                }
            }
        }
    }
}

// MARK: - 天气窗背景设置(对应 Web /tools/ai-playground#weather-background + WeatherSettings 地区偏好)

private struct WeatherBackgroundSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let store: WeatherBackgroundStore
    let detail: WeatherDetail?
    var onChanged: () -> Void

    @State private var config = WeatherBgConfig()
    @State private var loaded = false
    @State private var keyword = ""
    @State private var locations: [WeatherLocationItem] = []
    @State private var searching = false
    @State private var savingLocation = false
    @State private var initialGeneration: Int?
    @State private var locationError: String?

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    CardBox(padding: 16) {
                        VStack(alignment: .leading, spacing: 12) {
                            Text("天气背景 AI 生成")
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundStyle(palette.text)
                            Text("为这台设备的天气窗选择风格。保存后，下次加载天气背景时会复用相同设置的图片，或使用家庭图片模型生成新图。")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                                .fixedSize(horizontal: false, vertical: true)
                            Toggle("启用 AI 背景", isOn: $config.enabled)
                                .font(.system(size: 13))
                                .foregroundStyle(palette.text)
                                .tint(palette.brand)

                            fieldLabel("画面风格", palette: palette)
                            IhomyChoiceField("画面风格", selection: $config.style,
                                             options: WeatherAiStyles.styleIds.map { ($0, WeatherAiStyles.styleTitles[$0] ?? $0) })
                            .tint(palette.brand)

                            fieldLabel("取景主题", palette: palette)
                            IhomyChoiceField("取景主题", selection: $config.sceneTheme,
                                             options: WeatherAiStyles.sceneThemeIds.map { ($0, WeatherAiStyles.sceneThemeTitles[$0] ?? $0) })
                            .tint(palette.brand)

                            if config.sceneTheme == "custom" {
                                fieldLabel("自定义场景", palette: palette)
                                TextField("例如「从高架栈桥俯看机械港口」。留空时自动轮换取景。", text: $config.scene, axis: .vertical)
                                    .font(.system(size: 13))
                                    .lineLimit(2...4)
                                    .ihomyField(palette: palette)
                            }

                            HStack {
                                fieldLabel("图片尺寸", palette: palette)
                                Spacer()
                                IhomyChoiceField("图片尺寸", selection: $config.size,
                                                 options: WeatherAiStyles.sizes.map { ($0, $0) })
                                .tint(palette.brand)
                            }
                            HStack {
                                fieldLabel("图组保鲜（天）", palette: palette)
                                Spacer()
                                Stepper("\(config.refreshDays)", value: $config.refreshDays, in: 1...90)
                                    .font(.system(size: 13))
                                    .foregroundStyle(palette.text)
                            }
                            Toggle("水印", isOn: $config.watermark)
                                .font(.system(size: 13))
                                .foregroundStyle(palette.text)
                                .tint(palette.brand)

                            HStack(spacing: 10) {
                                Button("保存配置") {
                                    store.save(config: config)
                                    env.showMobileToast("已保存", style: .success)
                                    onChanged()
                                }
                                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))

                                Button {
                                    store.save(config: config)
                                    Task {
                                        guard initialGeneration == env.session.sessionGeneration else { return }
                                        await store.load(env: env, detail: detail, force: true)
                                    }
                                } label: {
                                    if store.generating {
                                        ProgressView().tint(palette.brandText)
                                    } else {
                                        Text("立即生成背景")
                                    }
                                }
                                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                                .disabled(store.generating || !config.enabled || !env.session.isLoggedIn || detail == nil)
                            }
                            if !env.session.isLoggedIn {
                                Text("登录后才能使用家庭图片模型生成天气背景。")
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.textSecondary)
                            }
                            if let err = store.errorText, !err.isEmpty {
                                Text(err)
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.danger)
                            }
                            if !store.imageURL.isEmpty {
                                HStack(spacing: 8) {
                                    WeatherBgImageView(urlString: store.imageURL)
                                        .frame(width: 64, height: 64)
                                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text("当前背景").font(.system(size: 12, weight: .semibold)).foregroundStyle(palette.text)
                                        Text(detail?.now?.city.map { "\($0) · \(detail?.now?.text ?? "")" } ?? "等待天气数据")
                                            .font(.system(size: 11))
                                            .foregroundStyle(palette.textSecondary)
                                    }
                                    Spacer()
                                }
                            }
                        }
                    }

                    if env.session.isOwner || env.session.user?.permissions?.contains("family:manage") == true {
                        CardBox(padding: 16) {
                            VStack(alignment: .leading, spacing: 10) {
                                Text("家庭天气位置")
                                    .font(.system(size: 14, weight: .semibold))
                                    .foregroundStyle(palette.text)
                                Text("留空按访问 IP 自动定位；选择城市后家庭成员都会优先看这里的天气。")
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.textSecondary)
                                    .fixedSize(horizontal: false, vertical: true)
                                HStack(spacing: 8) {
                                    TextField("搜索城市，如「济南」", text: $keyword)
                                        .font(.system(size: 13))
                                        .ihomyField(palette: palette)
                                        .onSubmit { Task { await searchLocations() } }
                                    Button("搜索") { Task { await searchLocations() } }
                                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                                        .disabled(searching || keyword.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                                }
                                if let locationError {
                                    Text(locationError).font(.system(size: 12)).foregroundStyle(palette.danger)
                                }
                                if !locations.isEmpty {
                                    VStack(spacing: 6) {
                                        ForEach(locations) { loc in
                                            Button {
                                                Task { await saveLocation(loc) }
                                            } label: {
                                                HStack {
                                                    VStack(alignment: .leading, spacing: 2) {
                                                        Text(loc.name ?? "")
                                                            .font(.system(size: 13, weight: .semibold))
                                                            .foregroundStyle(palette.text)
                                                        Text([loc.adm1, loc.adm2].compactMap { $0 }.joined(separator: " · "))
                                                            .font(.system(size: 11))
                                                            .foregroundStyle(palette.textSecondary)
                                                    }
                                                    Spacer()
                                                    if savingLocation {
                                                        ProgressView().tint(palette.brand)
                                                    } else {
                                                        Image(systemName: "location.fill")
                                                            .foregroundStyle(palette.brand)
                                                    }
                                                }
                                                .padding(.horizontal, 10)
                                                .padding(.vertical, 8)
                                                .background(palette.cardSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                            }
                                            .buttonStyle(.plain)
                                        }
                                    }
                                }
                                Button("恢复自动定位（清除家庭位置）") {
                                    Task { await saveLocation(nil) }
                                }
                                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                            }
                        }
                    }
                }
                .padding(16)
                .frame(maxWidth: 720)
                .frame(maxWidth: .infinity)
            }
            .background(
                palette.isWarm
                    ? AnyView(WarmStudioPaperBackground(palette: palette).ignoresSafeArea())
                    : AnyView(palette.background.ignoresSafeArea())
            )
            .navigationTitle("天气窗背景设置")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }.foregroundStyle(palette.brand)
                }
            }
        }
        .onAppear {
            if !loaded {
                config = store.config()
                initialGeneration = env.session.sessionGeneration
                loaded = true
            }
        }
    }

    private func fieldLabel(_ text: String, palette: ThemePalette) -> some View {
        Text(text)
            .font(.system(size: 12, weight: .semibold))
            .foregroundStyle(palette.textSecondary)
    }

    private func searchLocations() async {
        let q = keyword.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { locations = []; return }
        searching = true
        locationError = nil
        defer { searching = false }
        do {
            let result: [WeatherLocationItem]
            if env.session.isLoggedIn {
                result = try await env.api.get("/public/weather/locations", query: [URLQueryItem(name: "keyword", value: q)])
            } else {
                result = try await env.http.get("/public/weather/locations", query: [URLQueryItem(name: "keyword", value: q)])
            }
            locations = result
            if result.isEmpty { locationError = "没有找到匹配的城市" }
        } catch {
            locations = []
            locationError = apiMessage(error)
        }
    }

    private func saveLocation(_ loc: WeatherLocationItem?) async {
        guard !savingLocation, initialGeneration == env.session.sessionGeneration else { return }
        savingLocation = true
        locationError = nil
        defer { savingLocation = false }
        let request: SettingsWeatherRegionRequest
        if let loc {
            guard let lat = loc.lat, let lng = loc.lng else {
                locationError = "该城市缺少坐标，请换一个城市"
                return
            }
            request = SettingsWeatherRegionRequest(weatherCity: loc.name, weatherLat: lat, weatherLng: lng)
        } else {
            request = SettingsWeatherRegionRequest(weatherCity: nil, weatherLat: nil, weatherLng: nil)
        }
        do {
            try await env.api.putVoid("/family", body: request)
            guard initialGeneration == env.session.sessionGeneration else { return }
            env.showMobileToast(loc == nil ? "已恢复自动定位" : "天气位置已保存", style: .success)
            locations = []
            keyword = ""
            dismiss()
            NotificationCenter.default.post(name: .ihomyWeatherLocationChanged, object: env.session.familyScopeKey)
        } catch {
            locationError = apiMessage(error)
        }
    }
}
