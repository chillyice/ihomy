import SwiftUI
import AVFoundation
import UIKit
import Observation

// 本文件按 Web 组件逐段翻译:
// - WeatherWindow.vue / PhotoCarousel.vue / FeedCards.vue / AnniCards.vue
// - FinanceTrend.vue + BookTrendChart.vue (compact)
// - WarmHome.vue 中的列表/寻物/每日/入口/紧凑图标分支
// 尺寸、字号、间距、文案与兜底均取自对应 SFC 的 template/style。

private func warmInkSoft(_ palette: ThemePalette) -> Color {
    palette.text.opacity(0.86)
}

private func clampValue(_ value: CGFloat, _ lower: CGFloat, _ upper: CGFloat) -> CGFloat {
    min(max(value, lower), upper)
}

private func warmTemperatureNumber(_ value: Double) -> String {
    if value == value.rounded() { return String(format: "%.0f", value) }
    return String(format: "%.1f", value)
}

private struct WarmValueText: View {
    @Environment(AppEnvironment.self) private var env
    let text: String
    var done: Bool = false

    var body: some View {
        Text(text)
            .font(.system(size: 13, weight: .semibold))
            .foregroundStyle(done ? env.theme.palette.textTertiary : env.theme.palette.brand)
            .strikethrough(done)
            .lineLimit(1)
    }
}

private struct WarmMutedText: View {
    @Environment(AppEnvironment.self) private var env
    let text: String
    var maxWidthFraction: CGFloat? = 0.45

    var body: some View {
        if !text.isEmpty {
            Text(text)
                .font(.system(size: 11.5))
                .foregroundStyle(env.theme.palette.textTertiary)
                .lineLimit(1)
                .truncationMode(.tail)
        }
    }
}

// MARK: - 天气活窗(WeatherWindow.vue)

enum WarmMorningWeather {
    static let scenes: Set<String> = ["clear", "cloud", "overcast", "rain", "snow", "fog", "thunder"]

    static func resolve(_ weather: WarmWeather?) -> String {
        let icon = weather?.iconCode ?? weather?.nowFull?.icon ?? ""
        if icon == "104" { return "overcast" }
        if icon == "150" { return "clear" }
        if icon == "302" || icon == "303" || icon == "304" { return "thunder" }
        let condition = (weather?.condition ?? "").lowercased()
        return scenes.contains(condition) ? condition : "clear"
    }

    static func assetName(_ weather: WarmWeather?, night: Bool) -> String {
        let condition = resolve(weather)
        let cap = condition.prefix(1).uppercased() + condition.dropFirst()
        return "Morning\(cap)\(night ? "Night" : "Day")"
    }
}

struct WarmWeatherWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let weather: WarmWeather?
    let detail: WarmWeatherDetail?
    let night: Bool
    let span: Int
    let row: Int
    let stacked: Bool

    private var current: WarmWeather? { weather ?? detail?.now }
    private var today: WarmWeatherDaily? { detail?.daily?.first }
    private var forecast: [WarmWeatherDaily] { Array((detail?.daily ?? []).dropFirst().prefix(3)) }

    var body: some View {
        GeometryReader { geo in
            let palette = env.theme.palette
            let width = max(geo.size.width, 1)
            let short = row <= 2
            let strip = row == 1
            let gap = short ? 4.0 : Double(clampValue(width * 0.02, 8, 16))
            let paddingInline = clampValue(width * 0.02, 4, 16)
            let readingGap = short ? 3.0 : Double(clampValue(width * 0.016, 5, 14))
            let conditionSize = clampValue(width * 0.028, 12, 17)
            let temperatureSize = short ? clampValue(width * 0.06, 26, 42) : clampValue(width * 0.12, 34, 86)
            let narrow = width <= 310

            Group {
                if strip {
                    HStack(spacing: gap) {
                        headerBar(palette: palette, strip: true, width: width)
                        observation(
                            palette: palette,
                            width: width,
                            strip: true,
                            short: short,
                            paddingInline: paddingInline,
                            readingGap: readingGap,
                            conditionSize: conditionSize,
                            temperatureSize: 24
                        )
                    }
                    .frame(width: width, height: geo.size.height)
                } else {
                    VStack(alignment: .leading, spacing: gap) {
                        headerBar(palette: palette, strip: false, width: width)
                        observation(
                            palette: palette,
                            width: width,
                            strip: false,
                            short: short,
                            paddingInline: paddingInline,
                            readingGap: readingGap,
                            conditionSize: conditionSize,
                            temperatureSize: temperatureSize
                        )
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: stacked ? 135 : nil, maxHeight: .infinity)
                        if span == 12, !metrics.isEmpty {
                            metricsBar(palette: palette, width: width, short: short)
                        }
                        if span >= 6, !forecast.isEmpty {
                            forecastBar(palette: palette, width: width, short: short, narrow: narrow)
                        }
                    }
                    .frame(width: width, height: geo.size.height, alignment: .topLeading)
                }
            }
            .font(.system(size: 13))
            .monospacedDigit()
        }
    }

    private func headerBar(palette: ThemePalette, strip: Bool, width: CGFloat) -> some View {
        HStack(spacing: 8) {
            Text(current?.city?.isEmpty == false ? current!.city! : "天气活窗")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(warmInkSoft(palette))
                .lineLimit(1)
            if !strip {
                Spacer(minLength: 4)
                Text("↗")
                    .font(.system(size: 17))
                    .foregroundStyle(warmInkSoft(palette))
            }
        }
        .frame(maxWidth: strip ? width * 0.24 : .infinity, alignment: .leading)
    }

    private func observation(
        palette: ThemePalette,
        width: CGFloat,
        strip: Bool,
        short: Bool,
        paddingInline: CGFloat,
        readingGap: CGFloat,
        conditionSize: CGFloat,
        temperatureSize: CGFloat
    ) -> some View {
        ZStack(alignment: .leading) {
            landscape(palette: palette, width: width)
            if strip {
                reading(
                    palette: palette,
                    short: short,
                    readingGap: readingGap,
                    conditionSize: conditionSize,
                    temperatureSize: temperatureSize,
                    includeRange: false,
                    wideShortLayout: false
                )
            } else if short {
                GeometryReader { geo in
                    let wide = geo.size.width >= 470
                    reading(
                        palette: palette,
                        short: true,
                        readingGap: readingGap,
                        conditionSize: conditionSize,
                        temperatureSize: temperatureSize,
                        includeRange: true,
                        wideShortLayout: wide
                    )
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
                }
            } else {
                reading(
                    palette: palette,
                    short: false,
                    readingGap: readingGap,
                    conditionSize: conditionSize,
                    temperatureSize: temperatureSize,
                    includeRange: true,
                    wideShortLayout: false
                )
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
            }
        }
        .padding(.horizontal, paddingInline)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .clipped()
        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
    }

    @ViewBuilder
    private func reading(
        palette: ThemePalette,
        short: Bool,
        readingGap: CGFloat,
        conditionSize: CGFloat,
        temperatureSize: CGFloat,
        includeRange: Bool,
        wideShortLayout: Bool
    ) -> some View {
        if wideShortLayout {
            HStack(alignment: .center, spacing: 12) {
                temperatureView(palette: palette, size: temperatureSize)
                VStack(alignment: .leading, spacing: readingGap) {
                    conditionView(palette: palette, size: conditionSize)
                    if includeRange { rangeView(palette: palette, size: 13) }
                }
            }
        } else {
            VStack(alignment: .leading, spacing: readingGap) {
                conditionView(palette: palette, size: conditionSize)
                temperatureView(palette: palette, size: temperatureSize)
                if includeRange { rangeView(palette: palette, size: 13) }
            }
        }
    }

    @ViewBuilder
    private func conditionView(palette: ThemePalette, size: CGFloat) -> some View {
        if let text = current?.text, !text.isEmpty {
            HStack(alignment: .firstTextBaseline, spacing: 2) {
                if current?.iconCode?.isEmpty == false {
                    Image(systemName: current?.symbol ?? "cloud.sun.fill")
                        .font(.system(size: size * 0.9))
                        .foregroundStyle(palette.brand)
                }
                Text(text)
                    .font(.system(size: size, weight: .semibold))
                    .foregroundStyle(warmInkSoft(palette))
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    @ViewBuilder
    private func temperatureView(palette: ThemePalette, size: CGFloat) -> some View {
        if let temp = current?.temp {
            HStack(alignment: .top, spacing: 0) {
                Text(warmTemperatureNumber(temp))
                    .font(.system(size: size, weight: .medium))
                    .foregroundStyle(palette.text)
                    .tracking(-size * 0.07)
                    .lineLimit(1)
                Text("°C")
                    .font(.system(size: size * 0.32))
                    .foregroundStyle(palette.text)
                    .padding(.top, size * 0.2)
                    .padding(.leading, size * 0.15)
            }
        } else {
            Text("天气暂不可用")
                .font(.system(size: 13))
                .foregroundStyle(warmInkSoft(palette))
        }
    }

    @ViewBuilder
    private func rangeView(palette: ThemePalette, size: CGFloat) -> some View {
        if today?.tempMax != nil || today?.tempMin != nil {
            HStack(spacing: 10) {
                if let maxTemp = today?.tempMax {
                    Text("↑ \(maxTemp)°")
                }
                if let minTemp = today?.tempMin {
                    Text("↓ \(minTemp)°")
                }
            }
            .font(.system(size: size))
            .foregroundStyle(warmInkSoft(palette))
        }
    }

    private func landscape(palette: ThemePalette, width: CGFloat) -> some View {
        ZStack {
            LinearGradient(
                colors: [palette.card, palette.blob5],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
            if current != nil {
                Image(WarmMorningWeather.assetName(current, night: night))
                    .resizable()
                    .scaledToFill()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .clipped()
            }
        }
        .mask(
            LinearGradient(
                stops: [
                    .init(color: .clear, location: 0.12),
                    .init(color: .black.opacity(0.08), location: 0.32),
                    .init(color: .black, location: 0.70)
                ],
                startPoint: .leading,
                endPoint: .trailing
            )
        )
    }

    private struct WarmWeatherMetric: Identifiable {
        let label: String
        let value: String
        var id: String { label }
    }

    private var metrics: [WarmWeatherMetric] {
        let now = detail?.nowFull
        let pm = detail?.air?.pm2p5
        var windParts: [String] = []
        if let dir = now?.windDir, !dir.isEmpty { windParts.append(dir) }
        if let scale = now?.windScale, !scale.isEmpty { windParts.append("\(scale) 级") }
        let wind = windParts.joined(separator: " ")
        var out: [WarmWeatherMetric] = []
        if let humidity = now?.humidity { out.append(.init(label: "湿度", value: "\(humidity)%")) }
        if !wind.isEmpty { out.append(.init(label: "风向风力", value: wind)) }
        if let pm, !pm.isEmpty { out.append(.init(label: "PM2.5", value: pm)) }
        return out
    }

    private func metricsBar(palette: ThemePalette, width: CGFloat, short: Bool) -> some View {
        let edge = palette.line
        let inset = clampValue(width * 0.02, 5, 16)
        let wideShort = short && width >= 470
        return VStack(spacing: 0) {
            Rectangle().fill(edge).frame(height: 1)
            HStack(spacing: 0) {
                ForEach(Array(metrics.enumerated()), id: \.element.id) { pair in
                    let metric = pair.element
                    let isFirst = pair.offset == 0
                    Group {
                        if short && !wideShort {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(metric.label).font(.system(size: 11)).foregroundStyle(warmInkSoft(palette))
                                Text(metric.value).font(.system(size: 13, weight: .semibold)).foregroundStyle(palette.text)
                            }
                        } else {
                            HStack(alignment: .firstTextBaseline, spacing: 6) {
                                Text(metric.label).font(.system(size: 11)).foregroundStyle(warmInkSoft(palette))
                                Text(metric.value).font(.system(size: 13, weight: .semibold)).foregroundStyle(palette.text)
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.leading, isFirst ? 0 : inset)
                    .padding(.trailing, isFirst ? inset : 0)
                    .overlay(alignment: .leading) {
                        if !isFirst {
                            Rectangle().fill(edge).frame(width: 1)
                        }
                    }
                }
            }
            .padding(.top, short ? 3 : 8)
        }
    }

    private func forecastBar(palette: ThemePalette, width: CGFloat, short: Bool, narrow: Bool) -> some View {
        let edge = palette.line
        let inset = clampValue(width * 0.02, 5, 16)
        let wideShort = short && width >= 470
        return VStack(spacing: 0) {
            Rectangle().fill(edge).frame(height: 1)
            HStack(spacing: 0) {
                ForEach(Array(forecast.enumerated()), id: \.offset) { pair in
                    let day = pair.element
                    let isFirst = pair.offset == 0
                    Group {
                        if short && !wideShort {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(warmMonthDay(day.fxDate))
                                    .font(.system(size: 11))
                                    .foregroundStyle(warmInkSoft(palette))
                                outlook(day, palette: palette, narrow: narrow)
                            }
                        } else {
                            HStack(alignment: .firstTextBaseline, spacing: 6) {
                                Text(warmMonthDay(day.fxDate))
                                    .font(.system(size: 11))
                                    .foregroundStyle(warmInkSoft(palette))
                                outlook(day, palette: palette, narrow: narrow)
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.leading, isFirst ? 0 : inset)
                    .padding(.trailing, isFirst ? inset : 0)
                    .overlay(alignment: .leading) {
                        if !isFirst {
                            Rectangle().fill(edge).frame(width: 1)
                        }
                    }
                }
            }
            .padding(.top, short ? 3 : 8)
        }
    }

    private func outlook(_ day: WarmWeatherDaily, palette: ThemePalette, narrow: Bool) -> some View {
        HStack(spacing: narrow ? 2 : 5) {
            if day.iconDay?.isEmpty == false {
                Image(systemName: warmWeatherSymbol(iconCode: day.iconDay, text: day.textDay))
                    .font(.system(size: narrow ? 11 : 13))
                    .foregroundStyle(warmInkSoft(palette))
            }
            Text("\(day.tempMin.map { String($0) } ?? "—")° / \(day.tempMax.map { String($0) } ?? "—")°")
                .font(.system(size: narrow ? 11 : 13, weight: .semibold))
                .foregroundStyle(palette.text)
                .lineLimit(1)
        }
    }
}

private func warmWeatherSymbol(iconCode: String?, text: String?) -> String {
    let value = (text ?? "") + (iconCode ?? "")
    if value.contains("雷") { return "cloud.bolt.rain.fill" }
    if value.contains("雪") { return "cloud.snow.fill" }
    if value.contains("雨") { return "cloud.rain.fill" }
    if value.contains("雾") || value.contains("霾") { return "cloud.fog.fill" }
    if value.contains("阴") { return "cloud.fill" }
    if value.contains("云") { return "cloud.sun.fill" }
    if value.contains("晴") { return "sun.max.fill" }
    return "cloud.sun.fill"
}

// MARK: - 照片(PhotoCarousel.vue: 叠放 / 精选大图 / 轮播)

struct WarmPhotosWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.scenePhase) private var scenePhase
    let photos: [PhotoItem]
    let variant: WarmPhotoVariant
    let editMode: Bool
    let stacked: Bool
    let onOpenAlbum: () -> Void

    @State private var index = 0
    @State private var direction = 1
    @State private var pan: CGFloat = 0
    @State private var dragging = false
    @State private var suppressClick = false
    @State private var hoveredPrint: Int?
    @State private var focused = false

    private var slides: [PhotoItem] {
        variant == .carousel ? Array(photos.prefix(30)) : photos
    }

    private var current: PhotoItem? {
        guard !slides.isEmpty else { return nil }
        return slides[min(max(index, 0), slides.count - 1)]
    }

    private var frameSize: Int {
        variant == .stack ? min(slides.count, 4) : 1
    }

    private var active: Bool {
        !editMode && !reduceMotion && scenePhase == .active && !focused && !dragging
    }

    private var variantKey: String {
        switch variant {
        case .stack: return "stack"
        case .featured: return "featured"
        case .carousel: return "carousel"
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "照片", chip: 2) {
                WarmMoreLink(title: "相册 →") {
                    if !editMode { onOpenAlbum() }
                }
            }
            if let current {
                photoSurface(current)
                    .frame(maxWidth: .infinity, maxHeight: stacked ? nil : .infinity)
                    .frame(height: stacked ? (variant == .stack ? 170 : 180) : nil)
            } else {
                WarmEmptyText(text: "去相册添加家庭照片", onTap: {
                    if !editMode { onOpenAlbum() }
                })
            }
        }
        .onChange(of: slides.count) { _, newValue in
            if index >= newValue { index = 0 }
        }
        .task(id: "\(active)-\(variantKey)-\(slides.count)") {
            await autoplayLoop()
        }
    }

    private func photoSurface(_ current: PhotoItem) -> some View {
        let palette = env.theme.palette
        return GeometryReader { geo in
            let width = geo.size.width
            let height = geo.size.height
            ZStack(alignment: .bottom) {
                Color.clear
                    .frame(width: width, height: height)
                    .background(palette.line)
                    .contentShape(Rectangle())
                    .onTapGesture { activate() }
                    .simultaneousGesture(swipeGesture(width: width))
                frameView(current, offset: 0, width: width, height: height)
                    .id(current.id)
                    .transition(
                        .asymmetric(
                            insertion: .move(edge: direction > 0 ? .trailing : .leading),
                            removal: .move(edge: direction > 0 ? .leading : .trailing)
                        )
                    )
                    .offset(x: reduceMotion ? 0 : pan)
                    .allowsHitTesting(false)
                if dragging && slides.count > 1 && !reduceMotion {
                    let peekOffset = pan < 0 ? 1 : -1
                    let peekIndex = (index + peekOffset + slides.count) % max(slides.count, 1)
                    if slides.indices.contains(peekIndex) {
                        frameView(slides[peekIndex], offset: peekOffset, width: width, height: height)
                            .offset(x: (peekOffset > 0 ? width : -width) + pan)
                            .allowsHitTesting(false)
                    }
                }
                metaBar(current)
                if slides.count > 1 && !editMode {
                    overlayNav(palette: palette)
                }
            }
            .frame(width: width, height: height)
            .clipped()
            .clipShape(RoundedRectangle(cornerRadius: variant == .featured ? 10 : 12, style: .continuous))
            .animation(reduceMotion ? nil : .timingCurve(0.22, 1, 0.36, 1, duration: 0.45), value: index)
            .animation(reduceMotion ? nil : .easeOut(duration: 0.18), value: pan)
        }
        .frame(minHeight: variant == .featured ? 180 : 0)
    }

    private func frameView(_ current: PhotoItem, offset: Int, width: CGFloat, height: CGFloat) -> some View {
        let count = slides.count
        let frameIndex = (index + offset + count * 4) % max(count, 1)
        return ZStack {
            if variant == .stack {
                ForEach(0..<frameSize, id: \.self) { i in
                    let photo = slides[(frameIndex + i) % max(count, 1)]
                    let spread = Double(i) - Double(frameSize - 1) / 2
                    RemoteImage(path: photo.url, contentMode: .fill, thumbnail: false)
                        .frame(width: width * 0.72, height: height * 0.76)
                        .clipped()
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .shadow(color: .black.opacity(0.16), radius: 15, x: 0, y: 7)
                        .scaleEffect(hoveredPrint == i ? 1.1 : 1)
                        .rotationEffect(.degrees(spread * 5))
                        .offset(x: CGFloat(spread) * 12, y: CGFloat(abs(spread)) * 8)
                        .zIndex(Double(i == hoveredPrint ? 15 : 10 - i))
                        .animation(.easeInOut(duration: 0.3), value: hoveredPrint)
                        .onHover { hovering in
                            if hovering {
                                hoveredPrint = i
                            } else if hoveredPrint == i {
                                hoveredPrint = nil
                            }
                        }
                }
            } else {
                RemoteImage(path: current.url, contentMode: .fill, thumbnail: false)
                    .frame(width: width, height: height)
                    .clipped()
            }
        }
        .frame(width: width, height: height)
        .clipped()
    }

    private func metaBar(_ current: PhotoItem) -> some View {
        HStack(spacing: 10) {
            Text(caption(current))
                .font(.system(size: variant == .featured ? 15 : 12.5, weight: .semibold))
                .foregroundStyle(.white)
                .lineLimit(variant == .featured ? nil : 1)
                .multilineTextAlignment(.leading)
                .frame(maxWidth: .infinity, alignment: .leading)
            Text("\(min(index + 1, max(slides.count, 1))) / \(slides.count)")
                .font(.system(size: 11))
                .foregroundStyle(.white.opacity(0.85))
                .monospacedDigit()
        }
        .padding(.horizontal, variant == .featured ? 16 : 14)
        .padding(.top, variant == .featured ? 48 : 28)
        .padding(.bottom, variant == .featured ? 14 : 10)
        .background(
            LinearGradient(colors: [.clear, .black.opacity(0.62)], startPoint: .top, endPoint: .bottom)
        )
        .allowsHitTesting(false)
    }

    @ViewBuilder
    private func overlayNav(palette: ThemePalette) -> some View {
        HStack {
            navButton(back: true)
                .padding(.leading, 8)
            Spacer()
            navButton(back: false)
                .padding(.trailing, 8)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .overlay(alignment: .bottom) {
            if variant == .carousel && slides.count <= 12 {
                HStack(spacing: 5) {
                    ForEach(slides.indices, id: \.self) { dot in
                        Button {
                            go(dot)
                        } label: {
                            Circle()
                                .fill(dot == index ? Color.white : Color.white.opacity(0.45))
                                .frame(width: 6, height: 6)
                                .scaleEffect(dot == index ? 1.25 : 1)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("\(dot + 1)")
                    }
                }
                .padding(.bottom, 38)
            }
        }
    }

    private func navButton(back: Bool) -> some View {
        Button {
            if back { prev() } else { next() }
        } label: {
            Image(systemName: back ? "chevron.left" : "chevron.right")
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 28, height: 28)
                .background(Color.black.opacity(0.35), in: Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(back ? "上一张" : "下一张")
    }

    private func caption(_ photo: PhotoItem) -> String {
        if let description = photo.description, !description.isEmpty { return description }
        let date = WarmDate.photoText(photo.takenAt ?? photo.createdAt)
        return date.isEmpty ? "家庭照片" : date
    }

    private func swipeGesture(width: CGFloat) -> some Gesture {
        DragGesture(minimumDistance: 0)
            .onChanged { value in
                guard !editMode, slides.count > 1 else { return }
                if !dragging {
                    suppressClick = false
                    dragging = true
                }
                let dx = value.translation.width
                let dy = value.translation.height
                if abs(dx) <= abs(dy) && abs(dx) < 8 { return }
                guard abs(dx) > abs(dy) else {
                    suppressClick = true
                    dragging = false
                    pan = 0
                    return
                }
                suppressClick = true
                let clamped = max(-width, min(dx, width))
                if !reduceMotion { pan = clamped }
            }
            .onEnded { value in
                guard dragging else { return }
                let dx = value.translation.width
                dragging = false
                let threshold = min(42, width / 4)
                let advance = !editMode && abs(dx) >= threshold && abs(dx) > abs(value.translation.height)
                if advance {
                    suppressClick = true
                    pan = 0
                    if dx < 0 { next() } else { prev() }
                } else {
                    withAnimation(reduceMotion ? nil : .easeOut(duration: 0.18)) {
                        pan = 0
                    }
                }
            }
    }

    private func activate() {
        guard !editMode else { return }
        if suppressClick {
            suppressClick = false
            return
        }
        if variant == .carousel {
            onOpenAlbum()
        } else {
            next()
        }
    }

    private func next() {
        let count = slides.count
        guard count > 1 else { return }
        direction = 1
        if reduceMotion {
            index = (index + 1) % count
        } else {
            withAnimation(.timingCurve(0.22, 1, 0.36, 1, duration: 0.45)) {
                index = (index + 1) % count
            }
        }
    }

    private func prev() {
        let count = slides.count
        guard count > 1 else { return }
        direction = -1
        if reduceMotion {
            index = (index - 1 + count) % count
        } else {
            withAnimation(.timingCurve(0.22, 1, 0.36, 1, duration: 0.45)) {
                index = (index - 1 + count) % count
            }
        }
    }

    private func go(_ target: Int) {
        guard slides.indices.contains(target), target != index else { return }
        direction = target > index ? 1 : -1
        if reduceMotion {
            index = target
        } else {
            withAnimation(.timingCurve(0.22, 1, 0.36, 1, duration: 0.45)) {
                index = target
            }
        }
    }

    @MainActor
    private func autoplayLoop() async {
        guard active, slides.count > 1 else { return }
        let interval: UInt64 = variant == .carousel ? 4_000_000_000 : 5_000_000_000
        while !Task.isCancelled {
            try? await Task.sleep(nanoseconds: interval)
            if Task.isCancelled { return }
            guard active else { return }
            next()
        }
    }
}

// MARK: - 家人动态(列表 + 横向卡片)

struct WarmFeedListWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let items: [FeedItem]
    let onOpen: (NativeRoute) -> Void

    var body: some View {
        let palette = env.theme.palette
        let rows = Array(items.prefix(warmFeedLimit(row: widget.row, featured: widget.featured)))
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "家人动态", chip: widget.chip) { EmptyView() }
            if rows.isEmpty {
                WarmEmptyText(text: "暂无动态")
            } else if widget.featured {
                ScrollView(.vertical, showsIndicators: false) {
                    listRows(rows, palette: palette)
                }
            } else {
                listRows(rows, palette: palette)
            }
        }
    }

    private func listRows(_ rows: [FeedItem], palette: ThemePalette) -> some View {
        VStack(spacing: 0) {
            ForEach(Array(rows.enumerated()), id: \.offset) { pair in
                WarmListRowView(verticalPadding: widget.featured ? 7 : 9, showsDivider: pair.offset < rows.count - 1) {
                    WarmCardChip(emoji: WarmFeed.icon(pair.element.type), chip: WarmFeed.chip(pair.element.type))
                    if widget.featured {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(WarmFeed.summary(pair.element))
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(palette.text)
                                .fixedSize(horizontal: false, vertical: true)
                                .multilineTextAlignment(.leading)
                            Text(author(pair.element))
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                                .lineLimit(1)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                    } else {
                        WarmValueText(text: author(pair.element))
                        Spacer(minLength: 0)
                        WarmMutedText(text: WarmFeed.summary(pair.element))
                    }
                }
                .contentShape(Rectangle())
                .onTapGesture {
                    if let route = WarmFeed.route(pair.element) { onOpen(route) }
                }
            }
        }
    }

    private func author(_ item: FeedItem) -> String {
        if let name = item.authorName, !name.isEmpty { return name }
        return "家人"
    }
}

struct WarmFeedCardsWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let items: [FeedItem]
    let editMode: Bool
    let stacked: Bool
    let onOpen: (NativeRoute) -> Void

    var body: some View {
        let palette = env.theme.palette
        let list = Array(items.prefix(12))
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "家人动态", chip: widget.chip) { EmptyView() }
            if list.isEmpty {
                WarmEmptyText(text: "暂无动态")
            } else {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(alignment: .top, spacing: 10) {
                        ForEach(Array(list.enumerated()), id: \.offset) { pair in
                            feedCard(pair.element, index: pair.offset, palette: palette)
                        }
                    }
                    .padding(.bottom, 2)
                }
                .frame(height: stacked ? 146 : nil)
                .frame(maxHeight: stacked ? nil : .infinity)
                .mask(
                    LinearGradient(
                        stops: [
                            .init(color: .clear, location: 0),
                            .init(color: .black, location: 0.035),
                            .init(color: .black, location: 0.92),
                            .init(color: .clear, location: 1)
                        ],
                        startPoint: .leading,
                        endPoint: .trailing
                    )
                )
            }
        }
    }

    private func feedCard(_ item: FeedItem, index: Int, palette: ThemePalette) -> some View {
        let chip = WarmFeed.chip(item.type)
        let chipColor = warmChipColor(chip, palette: palette)
        let author = item.authorName?.isEmpty == false ? item.authorName! : "家人"
        return Button {
            if let route = WarmFeed.route(item) { onOpen(route) }
        } label: {
            VStack(alignment: .leading, spacing: 0) {
                ZStack(alignment: .topLeading) {
                    if let cover = WarmFeed.cover(item) {
                        RemoteImage(path: cover, contentMode: .fill, thumbnail: true)
                            .frame(width: 168, height: 78)
                            .clipped()
                            .overlay(
                                LinearGradient(
                                    colors: [.clear, .black.opacity(0.35)],
                                    startPoint: UnitPoint(x: 0.5, y: 0.55),
                                    endPoint: .bottom
                                )
                            )
                    } else {
                        ZStack {
                            palette.cardSecondary.opacity(0.78)
                            chipColor.opacity(0.22)
                            Text(WarmFeed.icon(item.type))
                                .font(.system(size: 26))
                        }
                        .frame(width: 168, height: 78)
                    }
                    if !WarmFeed.typeLabel(item.type).isEmpty {
                        Text(WarmFeed.typeLabel(item.type))
                            .font(.system(size: 10.5, weight: .semibold))
                            .foregroundStyle(.white)
                            .padding(.vertical, 2)
                            .padding(.horizontal, 8)
                            .background(
                                Capsule()
                                    .fill(chipColor.opacity(0.78))
                                    .overlay(Capsule().fill(Color.black.opacity(0.22)))
                            )
                            .padding(8)
                    }
                }
                .frame(width: 168, height: 78)
                .clipped()
                VStack(alignment: .leading, spacing: 2) {
                    Text(WarmFeed.summary(item))
                        .font(.system(size: 12.5, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                        .lineSpacing(2)
                    Text(author)
                        .font(.system(size: 11))
                        .foregroundStyle(palette.textSecondary)
                        .lineLimit(1)
                }
                .padding(.top, 8)
                .padding(.horizontal, 10)
                .padding(.bottom, 9)
                Spacer(minLength: 0)
            }
            .frame(width: 168, height: stacked ? 146 : 200, alignment: .topLeading)
            .background(palette.cardSecondary)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(editMode)
    }
}

// MARK: - 纪念日(默认倒计时 + 横滑卡片)

struct WarmAnniWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let events: [WarmUpcomingEvent]

    var body: some View {
        let palette = env.theme.palette
        let limit = warmAnniLimit(row: widget.row)
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "纪念日", chip: widget.chip) { EmptyView() }
            if let first = events.first {
                Text(first.label)
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(palette.brand)
                    .lineLimit(1)
                    .padding(.bottom, 4)
                if let shared = first.sharedFrom {
                    WarmSharedPill(text: sharedText(shared))
                }
                HStack(spacing: 0) {
                    Text("\(first.date) · ")
                        .font(.system(size: 11.5))
                        .foregroundStyle(palette.textTertiary)
                    Text("还有 \(first.days) 天")
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundStyle(palette.accent)
                }
                meter(days: first.days, palette: palette)
                    .padding(.top, 8)
                if limit > 1, events.count > 1 {
                    let rest = Array(events.dropFirst().prefix(limit - 1))
                    VStack(spacing: 0) {
                        ForEach(Array(rest.enumerated()), id: \.offset) { pair in
                            WarmListRowView(showsDivider: pair.offset < rest.count - 1) {
                                WarmCardChip(emoji: "🎂", chip: widget.chip)
                                WarmValueText(text: pair.element.label)
                                if let shared = pair.element.sharedFrom {
                                    WarmSharedPill(text: sharedText(shared))
                                }
                                Spacer(minLength: 0)
                                WarmMutedText(text: "\(pair.element.days) 天")
                            }
                        }
                    }
                    .padding(.top, 8)
                }
            } else {
                WarmEmptyText(text: "暂无纪念日")
            }
        }
    }

    private func meter(days: Int, palette: ThemePalette) -> some View {
        let pct = CGFloat(min(100, max(0, days)))
        return GeometryReader { geo in
            ZStack(alignment: .leading) {
                RoundedRectangle(cornerRadius: 6, style: .continuous)
                    .fill(palette.line)
                RoundedRectangle(cornerRadius: 6, style: .continuous)
                    .fill(palette.accent)
                    .frame(width: geo.size.width * pct / 100)
            }
        }
        .frame(height: 10)
        .clipped()
    }

    private func sharedText(_ shared: SharedFromInfo) -> String {
        let name = (shared.alias?.isEmpty == false ? shared.alias : shared.familyName) ?? ""
        return "来自 \(name)"
    }
}

struct WarmAnniCardsWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let events: [WarmUpcomingEvent]
    let editMode: Bool
    let onOpen: (NativeRoute) -> Void

    var body: some View {
        let list = Array(events.prefix(20))
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "纪念日", chip: widget.chip) {
                Button {
                    if !editMode { onOpen(.anniversary) }
                } label: {
                    Text("纪念日 →")
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundStyle(env.theme.palette.textTertiary)
                }
                .buttonStyle(.plain)
            }
            if list.isEmpty {
                WarmEmptyText(text: "暂无纪念日")
            } else {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(alignment: .top, spacing: 10) {
                        ForEach(Array(list.enumerated()), id: \.offset) { pair in
                            anniCard(pair.element, palette: env.theme.palette)
                        }
                    }
                    .padding(.vertical, 2)
                }
                .mask(
                    LinearGradient(
                        stops: [
                            .init(color: .clear, location: 0),
                            .init(color: .black, location: 0.04),
                            .init(color: .black, location: 0.93),
                            .init(color: .clear, location: 1)
                        ],
                        startPoint: .leading,
                        endPoint: .trailing
                    )
                )
            }
        }
    }

    private func anniCard(_ event: WarmUpcomingEvent, palette: ThemePalette) -> some View {
        let chipColor = warmChipColor(widget.chip, palette: palette)
        let ratio = CGFloat(min(100, max(0, event.days))) / 100
        return Button {
            if !editMode { onOpen(.anniversary) }
        } label: {
            VStack(alignment: .leading, spacing: 1) {
                Text("\(event.days)")
                    .font(.system(size: 30, weight: .bold))
                    .foregroundStyle(chipColor)
                    .monospacedDigit()
                    .lineLimit(1)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Text("天")
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textSecondary)
                Text(event.label)
                    .font(.system(size: 12.5, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                    .padding(.top, 6)
                Text(event.date)
                    .font(.system(size: 11))
                    .foregroundStyle(palette.textSecondary)
                    .monospacedDigit()
                    .lineLimit(1)
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Capsule().fill(palette.line)
                        Capsule()
                            .fill(chipColor)
                            .frame(width: geo.size.width * ratio)
                    }
                }
                .frame(height: 4)
                .padding(.top, 6)
            }
            .padding(.top, 10)
            .padding(.horizontal, 12)
            .padding(.bottom, 11)
            .frame(width: 150, alignment: .leading)
            .background(palette.cardSecondary)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .strokeBorder(palette.border, lineWidth: 1)
            )
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(editMode)
    }
}

// MARK: - 本月收支(概览 + 半年趋势)

struct WarmFinanceWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let summary: WarmBookSummary?
    let holding: (count: Int, principal: Double)
    let onOpen: (NativeRoute) -> Void

    var body: some View {
        let palette = env.theme.palette
        let income = summary?.income ?? 0
        let expense = summary?.expense ?? 0
        let total = income + expense
        let pct = total > 0 ? income / total * 100 : 0
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "本月收支", chip: widget.chip) {
                if let month = summary?.month, !month.isEmpty {
                    Text(month)
                        .font(.system(size: 11.5))
                        .foregroundStyle(palette.textTertiary)
                        .lineLimit(1)
                }
            }
            HStack(alignment: .lastTextBaseline, spacing: 8) {
                Text("¥ \(warmMoney(summary?.balance ?? 0))")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(palette.brand)
                    .monospacedDigit()
                Spacer(minLength: 0)
                Text("\(summary?.count ?? 0) 笔")
                    .font(.system(size: 11.5))
                    .foregroundStyle(palette.textTertiary)
            }
            .padding(.bottom, 4)
            HStack(spacing: 14) {
                Text("+\(warmMoney(income))")
                    .foregroundStyle(palette.green)
                    .monospacedDigit()
                Text("-\(warmMoney(expense))")
                    .foregroundStyle(palette.accent)
                    .monospacedDigit()
            }
            .font(.system(size: 12.5))
            .padding(.top, 10)
            if total > 0 {
                GeometryReader { geo in
                    HStack(spacing: 0) {
                        Rectangle()
                            .fill(palette.green)
                            .frame(width: geo.size.width * CGFloat(pct) / 100)
                        Rectangle()
                            .fill(palette.accent)
                    }
                }
                .frame(height: 8)
                .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                .background(palette.line, in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                .padding(.top, 12)
            } else {
                WarmEmptyText(text: "本月还没有记账", verticalPadding: 8)
            }
            if holding.count > 0 {
                Button {
                    onOpen(.book)
                } label: {
                    HStack(alignment: .lastTextBaseline, spacing: 8) {
                        Text("理财 \(holding.count) 笔")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.text)
                            .opacity(0.55)
                        Spacer(minLength: 0)
                        Text("¥ \(warmMoney(holding.principal))")
                            .font(.system(size: 12, weight: .bold))
                            .foregroundStyle(palette.text)
                            .monospacedDigit()
                    }
                    .padding(.vertical, 5)
                    .padding(.horizontal, 10)
                    .frame(maxWidth: .infinity)
                    .background(Color(hex: 0xA08C6E).opacity(0.1), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .padding(.top, 8)
            }
        }
    }
}

struct WarmFinanceTrendWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let rows: [WarmTrendRow]
    let stacked: Bool

    var body: some View {
        let palette = env.theme.palette
        let income = rows.reduce(0) { $0 + $1.income }
        let expense = rows.reduce(0) { $0 + $1.expense }
        VStack(alignment: .leading, spacing: 4) {
            WarmCardTitleRow(title: "本月收支", chip: widget.chip) {
                Text("半年趋势")
                    .font(.system(size: 11.5))
                    .foregroundStyle(palette.textTertiary)
            }
            WarmBookTrendCompact(rows: rows, stacked: stacked)
                .frame(maxWidth: .infinity, maxHeight: stacked ? nil : .infinity)
            HStack(spacing: 12) {
                Spacer(minLength: 0)
                Text("+\(warmYuan(income))")
                    .foregroundStyle(palette.green)
                    .monospacedDigit()
                Text("-\(warmYuan(expense))")
                    .foregroundStyle(palette.accent)
                    .monospacedDigit()
            }
            .font(.system(size: 12, weight: .semibold))
        }
    }
}

/// BookTrendChart.vue compact 档。
struct WarmBookTrendCompact: View {
    @Environment(AppEnvironment.self) private var env
    let rows: [WarmTrendRow]
    let stacked: Bool

    var body: some View {
        let palette = env.theme.palette
        let incomeColor = palette.isWarmDusk ? Color(hex: 0x86D162) : Color(hex: 0x4A7538)
        let expenseColor = palette.isWarmDusk ? Color(hex: 0xF78989) : Color(hex: 0xB5433B)
        let maxValue = rows.reduce(0.0) { max($0, max($1.income, $1.expense)) }
        if rows.isEmpty || maxValue <= 0 {
            WarmEmptyText(text: "还没有数据，记一笔后这里就有趋势了")
        } else {
            GeometryReader { geo in
                let labelHeight: CGFloat = 14
                let barArea = max(12, min(96, geo.size.height - labelHeight - 8))
                VStack(spacing: 4) {
                    HStack(alignment: .bottom, spacing: 6) {
                        ForEach(rows) { row in
                            VStack(spacing: 4) {
                                HStack(alignment: .bottom, spacing: 3) {
                                    bar(value: row.income, maxValue: maxValue, area: barArea, color: incomeColor)
                                    bar(value: row.expense, maxValue: maxValue, area: barArea, color: expenseColor)
                                }
                                .frame(maxWidth: .infinity)
                                .frame(height: barArea, alignment: .bottom)
                                Text(row.label)
                                    .font(.system(size: 10.5))
                                    .foregroundStyle(palette.textSecondary)
                                    .monospacedDigit()
                                    .lineLimit(1)
                            }
                            .frame(maxWidth: .infinity)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .bottom)
                    Rectangle()
                        .fill(palette.border)
                        .frame(height: 1)
                }
                .frame(width: geo.size.width, height: geo.size.height, alignment: .bottom)
            }
            .frame(height: stacked ? 128 : nil)
            .padding(.top, 4)
        }
    }

    private func bar(value: Double, maxValue: Double, area: CGFloat, color: Color) -> some View {
        let height: CGFloat = value > 0 && maxValue > 0
            ? max(2, area * CGFloat(value / maxValue))
            : 0
        return UnevenRoundedRectangle(
            topLeadingRadius: 3,
            bottomLeadingRadius: 0,
            bottomTrailingRadius: 0,
            topTrailingRadius: 3,
            style: .continuous
        )
        .fill(color)
        .frame(maxWidth: 12)
        .frame(height: height, alignment: .bottom)
    }
}

// MARK: - 寻物(搜索 + 语音 + 户型图预览)

private struct WarmTranscribeResponse: Decodable {
    let text: String?
}

private struct WarmAiFindResponse: Decodable {
    let matches: [ItemRow]?
}

/// iOS 没有 Web MediaRecorder + 转 wav 的链路,用 AVAudioRecorder 直接录 16k/16bit 单声道 WAV。
@MainActor
@Observable
final class WarmVoiceRecorder {
    var recording: Bool = false
    private var recorder: AVAudioRecorder?
    private var url: URL?

    func start() async throws {
        let granted: Bool = await withCheckedContinuation { continuation in
            AVAudioSession.sharedInstance().requestRecordPermission { ok in
                continuation.resume(returning: ok)
            }
        }
        guard granted else {
            throw NSError(domain: "ihomy.voice", code: 1, userInfo: [NSLocalizedDescriptionKey: "麦克风不可用"])
        }
        let session = AVAudioSession.sharedInstance()
        try session.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker])
        try session.setActive(true)
        let target = FileManager.default.temporaryDirectory
            .appendingPathComponent("ihomy-voice-\(UUID().uuidString).wav")
        let settings: [String: Any] = [
            AVFormatIDKey: Int(kAudioFormatLinearPCM),
            AVSampleRateKey: 16000.0,
            AVNumberOfChannelsKey: 1,
            AVLinearPCMBitDepthKey: 16,
            AVLinearPCMIsFloatKey: false,
            AVLinearPCMIsBigEndianKey: false
        ]
        let next = try AVAudioRecorder(url: target, settings: settings)
        next.prepareToRecord()
        next.record()
        recorder = next
        url = target
        recording = true
    }

    func stop() -> Data? {
        guard let recorder else { return nil }
        recorder.stop()
        let target = url
        self.recorder = nil
        url = nil
        recording = false
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
        guard let target else { return nil }
        let data = try? Data(contentsOf: target)
        try? FileManager.default.removeItem(at: target)
        return data
    }
}

struct WarmItemWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let items: [ItemRow]
    let house: WarmItemHouse?
    let floorPlan: WarmFloorPlanPayload?
    let imgTransform: (x: Double, y: Double, k: Double)?
    let imgSize: (w: Double, h: Double)?
    let uiImage: UIImage?
    let editMode: Bool
    let stacked: Bool
    let onOpen: (NativeRoute) -> Void
    let onToast: (String) -> Void

    @State private var keyword = ""
    @State private var searched = false
    @State private var searching = false
    @State private var results: [ItemRow] = []
    @State private var queryRevision = 0
    @State private var submitted = ""
    @State private var voice = WarmVoiceRecorder()
    @State private var voiceProcessing = false
    @State private var voiceTimer: Task<Void, Never>?
    @State private var pulse = false
    @FocusState private var inputFocused: Bool

    private var showFloorPlan: Bool {
        guard widget.row >= 3 else { return false }
        guard let chosen = results.first else { return true }
        return chosen.canLocate && floorPlan?.items?.contains(where: { $0.id == chosen.id }) == true
    }

    private var hitIds: Set<Int64> { Set(results.prefix(1).map { $0.id }) }
    private var hitRoomIds: Set<Int64> { Set(results.prefix(1).compactMap { $0.roomId }) }

    private func openItem(_ item: ItemRow) {
        if !editMode { onOpen(.itemAction(search: true, map: item.canLocate, itemId: item.id)) }
    }

    private var floorView: WarmFloorPlanView? {
        WarmFloorPlanView.build(floorPlan, imgTransform: imgTransform, imageSize: imgSize)
    }

    var body: some View {
        let palette = env.theme.palette
        let limit = widget.row >= 3 ? 5 : warmItemLimit(row: widget.row)
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "寻物", chip: widget.chip) {
                if let name = house?.name, !name.isEmpty {
                    Text(name)
                        .font(.system(size: 11.5))
                        .foregroundStyle(palette.textTertiary)
                        .lineLimit(1)
                }
                Button {
                    if !editMode { onOpen(.item) }
                } label: {
                    Text("管理 →")
                        .font(.system(size: 11.5, weight: .semibold))
                        .foregroundStyle(palette.textTertiary)
                }
                .buttonStyle(.plain)
            }
            HStack(spacing: 8) {
                TextField(
                    "",
                    text: $keyword,
                    prompt: Text(searching ? "✨ AI 语义找物中…" : "搜索物品 / 位置 / 俗称…")
                        .foregroundStyle(palette.textTertiary)
                )
                .font(.system(size: 13))
                .foregroundStyle(palette.text)
                .textFieldStyle(.plain)
                .focused($inputFocused)
                .padding(.vertical, 8)
                .padding(.horizontal, 12)
                .background(palette.line, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .strokeBorder(inputFocused ? palette.brand : palette.border, lineWidth: 1)
                )
                .onSubmit {
                    Task { await searchItems() }
                }
                .onChange(of: keyword) { _, value in
                    if value.trimmingCharacters(in: .whitespacesAndNewlines) != submitted {
                        cancelSearch()
                    }
                }
                Button {
                    toggleVoice()
                } label: {
                    Text("🎤")
                        .font(.system(size: 14))
                        .frame(minWidth: 20)
                        .padding(.vertical, 6)
                        .padding(.horizontal, 12)
                        .foregroundStyle(voice.recording ? Color(hex: 0xFFF7F0) : palette.textSecondary)
                        .background(
                            voice.recording ? palette.accent : Color.clear,
                            in: RoundedRectangle(cornerRadius: 9, style: .continuous)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 9, style: .continuous)
                                .strokeBorder(voice.recording ? palette.accent : palette.border, lineWidth: 1)
                        )
                        .shadow(color: palette.accent.opacity(voice.recording ? (pulse ? 0.4 : 0) : 0), radius: 6)
                }
                .buttonStyle(.plain)
                .disabled(voiceProcessing)
                .accessibilityLabel("语音找物")
            }
            .padding(.bottom, 12)
            if showFloorPlan {
                planArea(palette: palette)
                    .frame(maxWidth: .infinity)
                    .frame(height: stacked ? 200 : nil)
                    .frame(maxHeight: stacked ? nil : .infinity)
            } else {
                listArea(palette: palette, limit: limit)
            }
        }
        .onChange(of: voice.recording) { _, recording in
            if recording {
                withAnimation(.easeInOut(duration: 0.6).repeatForever(autoreverses: true)) {
                    pulse = true
                }
            } else {
                withAnimation(.easeOut(duration: 0.2)) { pulse = false }
            }
        }
        .onChange(of: env.session.sessionGeneration) { _,_ in clearSearch() }
        .onDisappear {
            cancelSearch()
            voiceTimer?.cancel()
            if voice.recording { _ = voice.stop() }
        }
    }

    @ViewBuilder
    private func planArea(palette: ThemePalette) -> some View {
        GeometryReader { geo in
            ZStack(alignment: .topLeading) {
                ZStack {
                    LinearGradient(
                        colors: [palette.background, palette.cardSecondary],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                    if let view = floorView {
                        WarmFloorPlanCanvas(
                            plan: view,
                            uiImage: uiImage,
                            hitRoomIds: hitRoomIds,
                            hitItemIds: hitIds,
                            palette: palette
                        )
                    } else {
                        WarmEmptyText(text: "去登记户型图与物品", onTap: {
                            if !editMode { onOpen(.item) }
                        })
                    }
                }
                .frame(width: geo.size.width, height: geo.size.height)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .strokeBorder(palette.line, lineWidth: 1)
                )
                .contentShape(Rectangle())
                .onTapGesture {
                    if !editMode { onOpen(.item) }
                }
                if !results.isEmpty {
                    ScrollView(.vertical, showsIndicators: false) {
                        VStack(spacing: 0) {
                            ForEach(Array(results.prefix(5).enumerated()), id: \.element.id) { pair in
                                resultRow(
                                    pair.element,
                                    palette: palette,
                                    showsDivider: pair.offset < min(5, results.count) - 1
                                )
                                .onTapGesture {
                                    openItem(pair.element)
                                }
                            }
                        }
                    }
                    .padding(.vertical, 6)
                    .padding(.horizontal, 10)
                    .frame(width: geo.size.width * 0.46, alignment: .leading)
                    .frame(maxHeight: min(geo.size.height * 0.6, max(0, geo.size.height - 20)))
                    .background(palette.card)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .strokeBorder(palette.border, lineWidth: 1)
                    )
                    .shadow(color: WarmPaper.shadow(palette), radius: 14, x: 0, y: 10)
                    .padding(.top, 10)
                    .padding(.trailing, 10)
                    .frame(width: geo.size.width, height: geo.size.height, alignment: .topTrailing)
                } else if searched && !searching {
                    Text("没找到，换个说法试试")
                        .font(.system(size: 12))
                        .foregroundStyle(palette.textTertiary)
                        .lineLimit(1)
                        .padding(.vertical, 6)
                        .padding(.horizontal, 12)
                        .background(palette.card, in: Capsule())
                        .shadow(color: WarmPaper.shadow(palette), radius: 14, x: 0, y: 10)
                        .fixedSize()
                        .padding(.bottom, 14)
                        .frame(width: geo.size.width, height: geo.size.height, alignment: .bottom)
                }
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
    }

    @ViewBuilder
    private func listArea(palette: ThemePalette, limit: Int) -> some View {
        if !results.isEmpty {
            let rows = Array(results.prefix(limit))
            VStack(spacing: 0) {
                ForEach(Array(rows.enumerated()), id: \.element.id) { pair in
                    resultRow(pair.element, palette: palette, showsDivider: pair.offset < rows.count - 1)
                        .onTapGesture {
                            openItem(pair.element)
                        }
                }
            }
        } else if searched && !searching {
            WarmEmptyText(text: "未找到相关物品")
        } else if !items.isEmpty {
            let rows = Array(items.prefix(limit))
            VStack(spacing: 0) {
                ForEach(Array(rows.enumerated()), id: \.element.id) { pair in
                    WarmListRowView(showsDivider: pair.offset < rows.count - 1) {
                        WarmCardChip(emoji: "📦", chip: widget.chip)
                        WarmValueText(text: pair.element.name ?? "")
                        Spacer(minLength: 0)
                        WarmTag(text: pair.element.roomName ?? pair.element.houseName ?? "—")
                    }
                    .contentShape(Rectangle())
                    .onTapGesture {
                        openItem(pair.element)
                    }
                }
            }
        } else {
            WarmEmptyText(text: "尚未登记物品 · 去添加", onTap: {
                if !editMode { onOpen(.item) }
            })
        }
    }

    private func resultRow(_ item: ItemRow, palette: ThemePalette, showsDivider: Bool) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                WarmCardChip(emoji: "📦", chip: widget.chip)
                WarmValueText(text: item.name ?? "")
                Spacer(minLength: 0)
                Text(item.searchPath)
                    .font(.system(size: 11.5))
                    .foregroundStyle(palette.textTertiary)
                    .lineLimit(1)
                    .truncationMode(.tail)
            }
            .padding(.vertical, 7)
            if showsDivider {
                Rectangle().fill(palette.line).frame(height: 1)
            }
        }
        .contentShape(Rectangle())
    }

    private func cancelSearch() {
        queryRevision += 1
        submitted = ""
        results = []
        searched = false
        searching = false
    }

    private func clearSearch() {
        keyword = ""
        cancelSearch()
    }

    @MainActor
    private func searchItems() async {
        let kw = keyword.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !kw.isEmpty else { clearSearch(); return }
        cancelSearch()
        submitted = kw
        searching = true
        let request = queryRevision
        let account = env.session.sessionGeneration
        defer { if request == queryRevision { searching = false } }
        do {
            var list: [ItemRow] = try await env.api.get(
                "/item/list", query: [URLQueryItem(name: "keyword", value: kw)]
            )
            guard request == queryRevision, account == env.session.sessionGeneration, !Task.isCancelled else { return }
            if list.isEmpty {
                let response: WarmAiFindResponse = try await env.api.post("/item/ai/find", body: ["query": kw])
                guard request == queryRevision, account == env.session.sessionGeneration, !Task.isCancelled else { return }
                list = response.matches ?? []
            }
            results = list.orderedItems(query: kw)
            searched = true
        } catch {
            if request == queryRevision && account == env.session.sessionGeneration && !Task.isCancelled {
                onToast("寻物失败，请重试")
            }
        }
    }

    private func toggleVoice() {
        if voice.recording {
            Task { await finishVoice() }
            return
        }
        if voiceProcessing { return }
        Task {
            do {
                try await voice.start()
                voiceTimer?.cancel()
                voiceTimer = Task {
                    try? await Task.sleep(nanoseconds: 10_000_000_000)
                    if !Task.isCancelled, voice.recording {
                        await finishVoice()
                    }
                }
            } catch {
                onToast("麦克风不可用")
            }
        }
    }

    @MainActor
    private func finishVoice() async {
        voiceTimer?.cancel()
        guard voice.recording else { return }
        let account = env.session.sessionGeneration
        let attempt = queryRevision
        voiceProcessing = true
        defer { voiceProcessing = false }
        guard let data = voice.stop(), !data.isEmpty else { return }
        do {
            let response: WarmTranscribeResponse = try await env.api.upload(
                "/ai/transcribe",
                fields: [:],
                files: [MultipartFile(field: "file", filename: "voice.wav", mimeType: "audio/wav", data: data)]
            )
            let text = (response.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            guard !text.isEmpty else {
                onToast("未识别到语音")
                return
            }
            guard account == env.session.sessionGeneration, attempt == queryRevision else { return }
            keyword = text
            await searchItems()
        } catch {
            // 与 Web 一致:识别失败静默
        }
    }

}

/// SVG 户型图翻译:preserveAspectRatio xMidYMid meet + 自适应 viewBox。
struct WarmFloorPlanCanvas: View {
    let plan: WarmFloorPlanView
    let uiImage: UIImage?
    let hitRoomIds: Set<Int64>
    let hitItemIds: Set<Int64>
    let palette: ThemePalette

    var body: some View {
        GeometryReader { geo in
            let vb = plan.viewBox
            let scale = min(geo.size.width / max(vb.width, 1), geo.size.height / max(vb.height, 1))
            let offsetX = (geo.size.width - vb.width * scale) / 2
            let offsetY = (geo.size.height - vb.height * scale) / 2
            ZStack(alignment: .topLeading) {
                if let uiImage, let t = plan.imgTransform {
                    let w = CGFloat(uiImage.size.width * uiImage.scale) * scale * CGFloat(t.k)
                    let h = CGFloat(uiImage.size.height * uiImage.scale) * scale * CGFloat(t.k)
                    let origin = mapPoint(x: t.x, y: t.y, vb: vb, scale: scale, offsetX: offsetX, offsetY: offsetY)
                    Image(uiImage: uiImage)
                        .resizable()
                        .frame(width: w, height: h)
                        .position(x: origin.x + w / 2, y: origin.y + h / 2)
                        .opacity(0.5)
                }
                Canvas { context, _ in
                    for room in plan.rooms {
                        var path = Path()
                        for (idx, pt) in room.points.enumerated() {
                            let p = mapPoint(x: pt.x, y: pt.y, vb: vb, scale: scale, offsetX: offsetX, offsetY: offsetY)
                            if idx == 0 { path.move(to: p) } else { path.addLine(to: p) }
                        }
                        path.closeSubpath()
                        let hit = hitRoomIds.contains(room.id)
                        context.fill(path, with: .color(palette.brand.opacity(hit ? 0.22 : 0.1)))
                        context.stroke(
                            path,
                            with: .color(hit ? palette.brand : palette.brand.opacity(0.5)),
                            style: StrokeStyle(lineWidth: 1.6 * scale, lineJoin: .round)
                        )
                        let c = mapPoint(x: room.cx, y: room.cy, vb: vb, scale: scale, offsetX: offsetX, offsetY: offsetY)
                        context.draw(
                            Text(room.name)
                                .font(.system(size: 12 * scale))
                                .foregroundStyle(palette.textSecondary),
                            at: c,
                            anchor: .center
                        )
                    }
                    for furn in plan.furnitures {
                        let origin = mapPoint(x: furn.x, y: furn.y, vb: vb, scale: scale, offsetX: offsetX, offsetY: offsetY)
                        let rect = CGRect(
                            x: origin.x,
                            y: origin.y,
                            width: CGFloat(furn.w) * scale,
                            height: CGFloat(furn.h) * scale
                        )
                        let path = Path(roundedRect: rect, cornerRadius: 2 * scale)
                        context.fill(path, with: .color(palette.brand.opacity(0.2)))
                        context.stroke(path, with: .color(palette.brand.opacity(0.45)), lineWidth: 1.2 * scale)
                        if furn.w > 26 && furn.h > 16 {
                            context.draw(
                                Text(furn.name)
                                    .font(.system(size: 10 * scale))
                                    .foregroundStyle(palette.textTertiary),
                                at: CGPoint(x: rect.midX, y: rect.midY),
                                anchor: .center
                            )
                        }
                    }
                    for item in plan.items {
                        let c = mapPoint(x: item.ax, y: item.ay, vb: vb, scale: scale, offsetX: offsetX, offsetY: offsetY)
                        let hit = hitItemIds.contains(item.id)
                        let dot = Path(ellipseIn: CGRect(
                            x: c.x - 5 * scale,
                            y: c.y - 5 * scale,
                            width: 10 * scale,
                            height: 10 * scale
                        ))
                        context.fill(dot, with: .color(hit ? palette.accent : palette.brand))
                        context.stroke(dot, with: .color(palette.card), lineWidth: 1.5 * scale)
                        let labelPoint = mapPoint(
                            x: item.ax,
                            y: item.ay - 9,
                            vb: vb,
                            scale: scale,
                            offsetX: offsetX,
                            offsetY: offsetY
                        )
                        context.draw(
                            Text(item.name)
                                .font(.system(size: 10 * scale))
                                .foregroundStyle(palette.textSecondary),
                            at: labelPoint,
                            anchor: .center
                        )
                    }
                }
            }
        }
    }

    private func mapPoint(
        x: Double,
        y: Double,
        vb: CGRect,
        scale: CGFloat,
        offsetX: CGFloat,
        offsetY: CGFloat
    ) -> CGPoint {
        CGPoint(
            x: offsetX + (CGFloat(x) - vb.minX) * scale,
            y: offsetY + (CGFloat(y) - vb.minY) * scale
        )
    }
}

// MARK: - 悬赏任务 / 愿望单 / 今日

struct WarmTaskWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let tasks: [TaskItem]
    let onOpen: (NativeRoute) -> Void

    private var rows: [TaskItem] {
        Array(tasks.filter { $0.status != "CANCELLED" }.prefix(warmTaskLimit(row: widget.row)))
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "悬赏任务", chip: widget.chip) { EmptyView() }
            if rows.isEmpty {
                WarmEmptyText(text: "暂无任务")
            } else {
                VStack(spacing: 0) {
                    ForEach(Array(rows.enumerated()), id: \.offset) { pair in
                        WarmListRowView(showsDivider: pair.offset < rows.count - 1) {
                            WarmCardChip(emoji: taskIcon(pair.element.rewardType), chip: widget.chip)
                            WarmValueText(text: pair.element.title)
                            Spacer(minLength: 0)
                            WarmTag(text: pair.element.statusLabel, style: taskTagStyle(pair.element.status))
                        }
                        .contentShape(Rectangle())
                        .onTapGesture { onOpen(.task) }
                    }
                }
            }
        }
    }

    private func taskIcon(_ type: String?) -> String {
        switch type {
        case "POINTS": return "🎁"
        case "ITEM": return "📦"
        default: return "⭕"
        }
    }

    private func taskTagStyle(_ status: String?) -> WarmTagStyle {
        switch status {
        case "IN_PROGRESS": return .brand
        case "REVIEW": return .accent
        case "DONE": return .green
        default: return .normal
        }
    }
}

struct WarmWishWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let wishes: [WishItem]
    let onOpen: (NativeRoute) -> Void

    var body: some View {
        let rows = Array(wishes.prefix(warmWishLimit(row: widget.row)))
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "愿望单", chip: widget.chip) { EmptyView() }
            if rows.isEmpty {
                WarmEmptyText(text: "暂无愿望")
            } else {
                VStack(spacing: 0) {
                    ForEach(Array(rows.enumerated()), id: \.offset) { pair in
                        let achieved = pair.element.status == "ACHIEVED"
                        WarmListRowView(showsDivider: pair.offset < rows.count - 1) {
                            WarmCardChip(emoji: "⭐", chip: widget.chip)
                            WarmValueText(text: pair.element.title, done: achieved)
                            Spacer(minLength: 0)
                            if achieved {
                                WarmTag(text: "已实现", style: .green)
                            }
                        }
                        .contentShape(Rectangle())
                        .onTapGesture { onOpen(.wish) }
                    }
                }
            }
        }
    }
}

struct WarmReminderWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let today: PlanTodayResponse?
    let onOpen: (NativeRoute) -> Void

    var body: some View {
        let palette = env.theme.palette
        let rows = Array(WarmAgenda.build(today).prefix(warmReminderLimit(row: widget.row, featured: widget.featured)))
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: "今日", chip: widget.chip) { EmptyView() }
            if rows.isEmpty {
                WarmEmptyText(text: "今日没有安排")
            } else if widget.featured {
                ScrollView(.vertical, showsIndicators: false) {
                    listRows(rows, palette: palette)
                }
            } else {
                listRows(rows, palette: palette)
            }
        }
    }

    private func listRows(_ rows: [WarmAgendaItem], palette: ThemePalette) -> some View {
        VStack(spacing: 0) {
            ForEach(Array(rows.enumerated()), id: \.offset) { pair in
                WarmListRowView(verticalPadding: widget.featured ? 7 : 9, showsDivider: pair.offset < rows.count - 1) {
                    WarmCardChip(emoji: pair.element.icon, chip: widget.chip)
                    WarmValueText(text: pair.element.title)
                    Spacer(minLength: 0)
                    WarmMutedText(text: pair.element.meta)
                }
                .contentShape(Rectangle())
                .onTapGesture { onOpen(.plan) }
            }
        }
    }
}

// MARK: - 每日一图 / 每日知识 / 快捷入口 / 紧凑图标

struct WarmDailyWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let prefs: WarmDailyPrefs
    let image: WarmDailyImage?
    let knowledge: String?
    let stacked: Bool
    let editMode: Bool
    let onReload: () -> Void

    var body: some View {
        let palette = env.theme.palette
        let title = prefs.imageOn ? "每日一图" : "每日知识"
        let hasImage = image?.url?.isEmpty == false
        let hasKnowledge = knowledge?.isEmpty == false
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: title, chip: 2) {
                if prefs.knowledgeOn {
                    Button {
                        if !editMode { onReload() }
                    } label: {
                        Text("↻")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(palette.textTertiary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("换一条")
                }
            }
            VStack(alignment: .leading, spacing: 8) {
                if let image, let url = image.url, !url.isEmpty {
                    dailyPic(url: url, copyright: image.copyright)
                        .frame(maxWidth: .infinity)
                        .frame(height: stacked ? 160 : nil)
                        .frame(minHeight: stacked ? nil : 72, maxHeight: stacked ? nil : .infinity)
                }
                if let knowledge, !knowledge.isEmpty {
                    Text(knowledge)
                        .font(.system(size: 11.5))
                        .foregroundStyle(palette.textSecondary)
                        .lineSpacing(3)
                        .lineLimit(3)
                        .multilineTextAlignment(.leading)
                        .fixedSize(horizontal: false, vertical: true)
                }
                if !hasImage && !hasKnowledge {
                    WarmEmptyText(text: (prefs.imageOn || prefs.knowledgeOn) ? "加载中…" : "去设置开启每日内容")
                }
                Spacer(minLength: 0)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        }
    }

    private func dailyPic(url: String, copyright: String?) -> some View {
        RemoteImage(path: url, contentMode: .fill, thumbnail: false)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .clipped()
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            .background(env.theme.palette.line, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(alignment: .bottomLeading) {
                if let copyright, !copyright.isEmpty {
                    Text(copyright)
                        .font(.system(size: 10.5))
                        .foregroundStyle(.white)
                        .lineLimit(1)
                        .padding(.vertical, 6)
                        .padding(.horizontal, 9)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(
                            LinearGradient(
                                colors: [.clear, .black.opacity(0.55)],
                                startPoint: .top,
                                endPoint: .bottom
                            )
                        )
                }
            }
    }
}

struct WarmLinkWidgetView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget
    let code: String
    let onOpen: (NativeRoute) -> Void

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 0) {
            WarmCardTitleRow(title: widget.label, chip: widget.chip) { EmptyView() }
            Button {
                if let meta = WarmLinkMeta.meta(for: code) { onOpen(meta.route) }
            } label: {
                HStack(spacing: 10) {
                    Text(widget.icon)
                        .font(.system(size: 20))
                        .frame(width: 42, height: 42)
                        .background(
                            palette.blob3.opacity(warmChipAlpha(palette)),
                            in: RoundedRectangle(cornerRadius: 12, style: .continuous)
                        )
                    Text("打开\(widget.label)")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.text)
                        .lineLimit(1)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Text("→")
                        .font(.system(size: 16))
                        .foregroundStyle(palette.textTertiary)
                }
                .padding(.top, 10)
                .padding(.horizontal, 4)
                .padding(.bottom, 4)
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
    }
}

/// span ≤ 2 的紧凑图标档:1 列纯图标,2 列图标 + 最简名称。
struct WarmTileContentView: View {
    @Environment(AppEnvironment.self) private var env
    let widget: WarmResolvedWidget

    var body: some View {
        let palette = env.theme.palette
        VStack(spacing: 3) {
            Text(widget.icon)
                .font(.system(size: 24))
                .lineLimit(1)
            if widget.span >= 2 {
                Text(widget.label)
                    .font(.system(size: 10.5, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .lineLimit(1)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}
