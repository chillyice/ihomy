import SwiftUI
import UIKit

// MARK: - 通用展示组件

/// 卡片容器:统一圆角、内边距、描边与主题色底,替代 Web 端 `.card`。
struct CardBox<Content: View>: View {
    @Environment(AppEnvironment.self) private var env
    var padding: CGFloat = 16
    var cornerRadius: CGFloat = 20
    @ViewBuilder var content: () -> Content

    var body: some View {
        let palette = env.theme.palette
        let radius = palette.isWarm ? 16 : cornerRadius
        let shape = RoundedRectangle(cornerRadius: radius, style: .continuous)
        let base = VStack(alignment: .leading, spacing: 0) {
            content()
        }
        .padding(padding)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: shape)
        .overlay(shape.strokeBorder(palette.border, lineWidth: 1))
        if palette.isWarm {
            base.warmShadow(palette)
        } else {
            base
        }
    }
}

struct SectionTitle: View {
    @Environment(AppEnvironment.self) private var env
    let title: String
    var trailing: String?

    var body: some View {
        HStack(alignment: .firstTextBaseline) {
            Text(title)
                .font(.headline.weight(.semibold))
                .foregroundStyle(env.theme.palette.text)
            Spacer(minLength: 8)
            if let trailing {
                Text(trailing)
                    .font(.footnote)
                    .foregroundStyle(env.theme.palette.textTertiary)
            }
        }
    }
}

struct TagChip: View {
    @Environment(AppEnvironment.self) private var env
    let text: String
    var tint: Color?
    var wash: Color?

    var body: some View {
        let palette = env.theme.palette
        let color = tint ?? palette.brand
        let shape: AnyShape = palette.isWarm
            ? AnyShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
            : AnyShape(Capsule())
        Text(text)
            .font(.caption.weight(.medium))
            .foregroundStyle(color)
            .padding(.horizontal, palette.isWarm ? 8 : 9)
            .padding(.vertical, palette.isWarm ? 2 : 4)
            .background((wash ?? color.opacity(0.12)), in: shape)
    }
}

struct EmptyStateView: View {
    @Environment(AppEnvironment.self) private var env
    let icon: String
    let title: String
    var message: String?

    var body: some View {
        let palette = env.theme.palette
        VStack(spacing: 10) {
            Image(systemName: icon)
                .font(.system(size: 32, weight: .regular))
                .foregroundStyle(palette.textTertiary)
            Text(title)
                .font(.subheadline.weight(.medium))
                .foregroundStyle(palette.textSecondary)
            if let message, !message.isEmpty {
                Text(message)
                    .font(.footnote)
                    .foregroundStyle(palette.textTertiary)
                    .multilineTextAlignment(.center)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 36)
        .padding(.horizontal, 20)
    }
}

struct ErrorBanner: View {
    @Environment(AppEnvironment.self) private var env
    let message: String
    var retry: (() -> Void)?

    var body: some View {
        let palette = env.theme.palette
        HStack(alignment: .center, spacing: 10) {
            Image(systemName: "exclamationmark.triangle")
                .foregroundStyle(palette.danger)
            Text(message)
                .font(.footnote)
                .foregroundStyle(palette.textSecondary)
                .frame(maxWidth: .infinity, alignment: .leading)
            if let retry {
                Button("重试", action: retry)
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(palette.brand)
            }
        }
        .padding(12)
        .background(palette.danger.opacity(0.08), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }
}

struct LoadingBlock: View {
    @Environment(AppEnvironment.self) private var env

    var body: some View {
        VStack(spacing: 10) {
            ProgressView()
                .tint(env.theme.palette.brand)
            Text("加载中…")
                .font(.footnote)
                .foregroundStyle(env.theme.palette.textTertiary)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 32)
    }
}

struct StatTile: View {
    @Environment(AppEnvironment.self) private var env
    let label: String
    let value: String
    var tint: Color?

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 4) {
            Text(label)
                .font(.caption)
                .foregroundStyle(palette.textTertiary)
            Text(value)
                .font(.title3.weight(.semibold))
                .foregroundStyle(tint ?? palette.text)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(palette.backgroundSecondary.opacity(0.55), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }
}

// MARK: - 工具函数

func apiMessage(_ error: Error) -> String {
    if let apiError = error as? APIError {
        return apiError.errorDescription ?? "请求失败"
    }
    return error.localizedDescription
}

enum IhomyFormat {
    static let weekdayNames = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"]

    static func todayISO() -> String {
        IhomyDate.string(Date())
    }

    static func iso(offsetDays: Int, from date: Date = Date()) -> String {
        let target = Calendar.current.date(byAdding: .day, value: offsetDays, to: date) ?? date
        return IhomyDate.string(target)
    }

    static func monthKey(_ date: Date = Date()) -> String {
        let components = Calendar.current.dateComponents([.year, .month], from: date)
        return String(format: "%04d-%02d", components.year ?? 2026, components.month ?? 1)
    }

    /// "2026-12-25" → "12月25日 周五"(今天/明天/昨天带前缀)
    static func dayTitle(_ iso: String, relative: Bool = true) -> String {
        guard let date = IhomyDate.date(String(iso.prefix(10))) else { return iso }
        let month = Calendar.current.component(.month, from: date)
        let day = Calendar.current.component(.day, from: date)
        let weekday = Calendar.current.component(.weekday, from: date)
        let name = weekdayNames.indices.contains(weekday - 1) ? weekdayNames[weekday - 1] : ""
        let base = "\(month)月\(day)日 \(name)"
        guard relative else { return base }
        let diff = IhomyDate.daysBetween(from: Date(), to: date)
        switch diff {
        case 0: return "今天 · \(base)"
        case 1: return "明天 · \(base)"
        case -1: return "昨天 · \(base)"
        default: return base
        }
    }

    /// "09:30:00" / "09:30" → "09:30"
    static func clock(_ raw: String?) -> String {
        guard let raw, !raw.isEmpty else { return "" }
        return String(raw.prefix(5))
    }

    /// "2026-12-25T09:30:00" 或 "2026-12-25 09:30:00" → "12月25日 09:30"
    static func dateTime(_ raw: String?) -> String {
        guard let raw, !raw.isEmpty else { return "" }
        let normalized = raw.replacingOccurrences(of: "T", with: " ")
        let head = String(normalized.prefix(10))
        let tail = normalized.count >= 16 ? String(normalized.dropFirst(11).prefix(5)) : ""
        let day = dayTitle(head, relative: false)
        return tail.isEmpty ? day : "\(day) \(tail)"
    }

    static func money(_ value: Double) -> String {
        let formatter = NumberFormatter()
        formatter.numberStyle = .decimal
        formatter.minimumFractionDigits = 2
        formatter.maximumFractionDigits = 2
        return formatter.string(from: NSNumber(value: value)) ?? String(format: "%.2f", value)
    }
}

/// 把任意可选数字(Int / Double / NSNumber)安全转成 Double,用于后端 BigDecimal 字段。
func doubleValue(_ any: Any?) -> Double {
    switch any {
    case let value as Double: return value
    case let value as Int: return Double(value)
    case let value as Int64: return Double(value)
    case let value as NSNumber: return value.doubleValue
    default: return 0
    }
}

extension View {
    /// 页面统一背景与内容边距。
    func ihomyPageBackground(_ palette: ThemePalette) -> some View {
        modifier(IhomyPageBackgroundModifier(palette: palette))
    }

    func ihomyCardList(padding: CGFloat = 16) -> some View {
        self
            .padding(.horizontal, padding)
            .padding(.top, 12)
            .padding(.bottom, 28)
            .frame(maxWidth: 760)
            .frame(maxWidth: .infinity)
    }
}

/// 页面底色:暖居手机子页对应 Web `.mobile-sub-content`(studio 纸底:bg + 纸纹 + 全幅 wash + 椭圆晕染),
/// 桌面暖居沿用 `home-paper-ground` 88% 纸雾,非暖居为纯 `background`。
private struct IhomyPageBackgroundModifier: ViewModifier {
    @Environment(AppEnvironment.self) private var env
    let palette: ThemePalette

    func body(content: Content) -> some View {
        content
            .background {
                if palette.isWarm {
                    if env.layout.isMobileLayout {
                        WarmStudioPaperBackground(palette: palette)
                            .ignoresSafeArea()
                    } else {
                        WarmPaperBackground(palette: palette)
                    }
                } else {
                    palette.background.ignoresSafeArea()
                }
            }
    }
}

/// 日期 / 时间选择器共用的转换:Date ↔ "yyyy-MM-dd" / "HH:mm"。
extension Date {
    var isoDay: String { IhomyDate.string(self) }
    var clockText: String {
        let components = Calendar.current.dateComponents([.hour, .minute], from: self)
        return String(format: "%02d:%02d", components.hour ?? 0, components.minute ?? 0)
    }
    static func fromClock(_ text: String) -> Date {
        let parts = text.split(separator: ":").compactMap { Int($0) }
        var components = Calendar.current.dateComponents([.year, .month, .day], from: Date())
        components.hour = parts.count > 0 ? parts[0] : 9
        components.minute = parts.count > 1 ? parts[1] : 0
        return Calendar.current.date(from: components) ?? Date()
    }
}
