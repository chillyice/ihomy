import Foundation
import SwiftUI
import ImageIO
import UniformTypeIdentifiers

/// 与 Web AvatarCropper 的正方形选区一致。坐标始终相对于方向校正后的像素，
/// 只有显示和拖拽距离需要换算，旋转设备或调整分屏大小不会改变最终取景。
struct ProfileAvatarSelection: Equatable, Sendable {
    let imageSize: CGSize
    private(set) var percent = 100
    private(set) var rect: CGRect

    init(width: Int, height: Int) {
        let w = CGFloat(max(1, width))
        let h = CGFloat(max(1, height))
        let side = min(w, h)
        imageSize = CGSize(width: w, height: h)
        rect = CGRect(x: (w - side) / 2, y: (h - side) / 2, width: side, height: side)
    }

    /// 奇偶边长不同时保留半像素中心，只在最终取样时对齐到像素边界。
    var sourceRect: CGRect {
        CGRect(x: rect.minX.rounded(), y: rect.minY.rounded(), width: rect.width, height: rect.height)
    }

    mutating func resize(to value: Double) {
        guard value.isFinite else { return }
        percent = Int((min(100, max(20, value)) / 5).rounded()) * 5
        let side = max(1, (min(imageSize.width, imageSize.height) * CGFloat(percent) / 100).rounded())
        place(x: rect.midX - side / 2, y: rect.midY - side / 2, side: side)
    }

    private mutating func place(x: CGFloat, y: CGFloat, side: CGFloat) {
        guard x.isFinite, y.isFinite else { return }
        rect = CGRect(x: min(imageSize.width - side, max(0, x)),
                      y: min(imageSize.height - side, max(0, y)),
                      width: side, height: side)
    }

    func displayScale(in available: CGSize) -> CGFloat {
        guard available.width.isFinite, available.height.isFinite,
              available.width > 0, available.height > 0 else { return 0 }
        return min(1, min(460, available.width) / imageSize.width, min(360, available.height) / imageSize.height)
    }

    func moved(by distance: CGSize, scale: CGFloat) -> Self {
        guard scale.isFinite, scale > 0 else { return self }
        var result = self
        result.place(x: rect.minX + distance.width / scale, y: rect.minY + distance.height / scale, side: rect.width)
        return result
    }
}

/// 只解码一次，预览和导出使用完全相同的方向与像素，不把原图元数据带入头像。
enum ProfileAvatarImage {
    static let outputSide = 256

    enum Failure: LocalizedError {
        case invalid, tooLarge, export

        var errorDescription: String? {
            switch self {
            case .invalid: return "无法读取这张照片，请重新选择。"
            case .tooLarge: return "照片过大，请缩小后重试。支持 48 MB 以内、最多 6400 万像素，长边不超过 65536 像素。"
            case .export: return "头像生成失败，请重试或重新选择照片。"
            }
        }
    }

    static func thumbnailLimit(width: Int, height: Int) throws -> Int {
        let short = min(width, height)
        let long = max(width, height)
        guard short > 0 else { throw Failure.invalid }
        guard long <= 65_536, long <= 64_000_000 / short else { throw Failure.tooLarge }
        // 20% 的最小选区尽量保留 256px。全景图再限制长边，避免按原始分辨率展开。
        let target = (outputSide * 5 * long + short - 1) / short
        return min(long, target, 3072)
    }

    static func decode(_ data: Data) throws -> CGImage {
        guard data.count <= 48 * 1024 * 1024 else { throw Failure.tooLarge }
        let options = [kCGImageSourceShouldCache: false] as CFDictionary
        guard !data.isEmpty,
              let source = CGImageSourceCreateWithData(data as CFData, options),
              CGImageSourceGetCount(source) > 0,
              let properties = CGImageSourceCopyPropertiesAtIndex(source, 0, options) as? [CFString: Any],
              let width = properties[kCGImagePropertyPixelWidth] as? NSNumber,
              let height = properties[kCGImagePropertyPixelHeight] as? NSNumber else { throw Failure.invalid }
        let limit = try thumbnailLimit(width: width.intValue, height: height.intValue)
        let thumbnail: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceThumbnailMaxPixelSize: limit
        ]
        guard let image = CGImageSourceCreateThumbnailAtIndex(source, 0, thumbnail as CFDictionary),
              image.width > 0, image.height > 0 else { throw Failure.invalid }
        return image
    }

    static func png(_ image: CGImage, selection: ProfileAvatarSelection) throws -> Data {
        guard selection.imageSize == CGSize(width: CGFloat(image.width), height: CGFloat(image.height)),
              let cropped = image.cropping(to: selection.sourceRect),
              let colorSpace = CGColorSpace(name: CGColorSpace.sRGB),
              let context = CGContext(data: nil, width: outputSide, height: outputSide, bitsPerComponent: 8,
                                      bytesPerRow: outputSide * 4, space: colorSpace,
                                      bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
        else { throw Failure.export }
        let bounds = CGRect(x: 0, y: 0, width: CGFloat(outputSide), height: CGFloat(outputSide))
        context.clear(bounds)
        context.interpolationQuality = .high
        context.draw(cropped, in: bounds)
        let bytes = NSMutableData()
        guard let result = context.makeImage(),
              let destination = CGImageDestinationCreateWithData(bytes as CFMutableData, UTType.png.identifier as CFString, 1, nil)
        else { throw Failure.export }
        CGImageDestinationAddImage(destination, result, nil)
        guard CGImageDestinationFinalize(destination) else { throw Failure.export }
        return bytes as Data
    }
}

struct ProfileAvatarCropper: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.verticalSizeClass) private var verticalSizeClass
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    private let data: Data
    private let onCancel: () -> Void
    private let onConfirm: (Data) -> Void

    @State private var image: CGImage?
    @State private var selection = ProfileAvatarSelection(width: 1, height: 1)
    @State private var errorText: String?
    @State private var exporting = false
    @State private var finished = false

    init(data: Data, onCancel: @escaping () -> Void, onConfirm: @escaping (Data) -> Void) {
        self.data = data
        self.onCancel = onCancel
        self.onConfirm = onConfirm
    }

    var body: some View {
        let palette = env.theme.palette
        NavigationStack {
            VStack(spacing: 12) {
                if let image {
                    ProfileAvatarViewport(image: image, selection: $selection)
                        .frame(maxWidth: 460, maxHeight: 360)
                        .disabled(exporting)
                    if verticalSizeClass != .compact && !dynamicTypeSize.isAccessibilitySize {
                        Text("拖动选择框取景，滑动下方滑块调整大小。")
                            .font(.subheadline)
                            .foregroundStyle(palette.textSecondary)
                    }
                    zoomControls(palette: palette)
                        .disabled(exporting)
                } else if errorText == nil {
                    ProgressView("正在读取照片…")
                }
                if let errorText {
                    Text(errorText)
                        .font(.subheadline)
                        .foregroundStyle(palette.danger)
                        .multilineTextAlignment(.center)
                }
            }
            .padding(.horizontal, 20)
            .padding(.vertical, verticalSizeClass == .compact ? 8 : 20)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .foregroundStyle(palette.text)
            .ihomyPageBackground(palette)
            .navigationTitle("裁剪头像")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消", role: .cancel, action: cancel)
                }
                ToolbarItem(placement: .confirmationAction) {
                    if exporting {
                        ProgressView().accessibilityLabel("正在生成头像")
                    } else {
                        Button("确定") { exporting = true }
                            .disabled(image == nil || finished)
                    }
                }
            }
        }
        .tint(palette.brand)
        .interactiveDismissDisabled()
        .accessibilityAction(.escape, cancel)
        .task { await prepare() }
        .task(id: exporting) { if exporting { await confirm() } }
    }

    private func zoomControls(palette: ThemePalette) -> some View {
        HStack(spacing: 10) {
            if !dynamicTypeSize.isAccessibilitySize {
                Text("选择框").accessibilityHidden(true)
            }
            Slider(value: Binding(get: { Double(selection.percent) }, set: { selection.resize(to: $0) }),
                   in: 20...100, step: 5)
                .accessibilityLabel("选择框大小")
                .accessibilityIdentifier("profile-avatar-size")
                .accessibilityValue("\(selection.percent)%")
            Text("\(selection.percent)%")
                .monospacedDigit()
                .accessibilityHidden(true)
                .fixedSize()
        }
        .font(.subheadline)
        .foregroundStyle(palette.textSecondary)
        .frame(maxWidth: 460, minHeight: 44)
    }

    private func cancel() {
        guard !finished else { return }
        finished = true
        onCancel()
    }

    @MainActor
    private func prepare() async {
        guard image == nil, !finished else { return }
        let input = data
        do {
            let decoded = try await Task.detached(priority: .userInitiated) {
                try ProfileAvatarImage.decode(input)
            }.value
            guard !Task.isCancelled, !finished else { return }
            selection = ProfileAvatarSelection(width: decoded.width, height: decoded.height)
            image = decoded
        } catch {
            if !Task.isCancelled && !finished { errorText = error.localizedDescription }
        }
    }

    @MainActor
    private func confirm() async {
        guard let image, !finished else { return }
        let crop = selection
        errorText = nil
        do {
            let result = try await Task.detached(priority: .userInitiated) {
                try ProfileAvatarImage.png(image, selection: crop)
            }.value
            guard !Task.isCancelled, !finished else { return }
            finished = true
            onConfirm(result)
        } catch {
            guard !Task.isCancelled, !finished else { return }
            errorText = error.localizedDescription
            exporting = false
        }
    }
}

private struct ProfileAvatarViewport: View {
    let image: CGImage
    @Binding var selection: ProfileAvatarSelection
    @GestureState private var translation = CGSize.zero

    var body: some View {
        GeometryReader { proxy in
            let scale = selection.displayScale(in: proxy.size)
            let size = CGSize(width: selection.imageSize.width * scale, height: selection.imageSize.height * scale)
            let current = selection.moved(by: translation, scale: scale)
            let box = current.rect.applying(CGAffineTransform(scaleX: scale, y: scale))
            ZStack(alignment: .topLeading) {
                Image(decorative: image, scale: 1, orientation: .up)
                    .resizable()
                    .frame(width: size.width, height: size.height)
                overlay(size: size, box: box)
                    .allowsHitTesting(false)
                Color.clear
                    .frame(width: max(44, box.width), height: max(44, box.height))
                    .contentShape(Rectangle())
                    .gesture(drag(scale: scale))
                    .position(x: box.midX, y: box.midY)
            }
            .frame(width: size.width, height: size.height)
            .coordinateSpace(name: "profile-avatar-image")
            .position(x: proxy.size.width / 2, y: proxy.size.height / 2)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("头像取景位置")
        .accessibilityIdentifier("profile-avatar-frame")
        .accessibilityValue(position)
        .accessibilityHint("使用向左、向右、向上或向下移动操作调整取景。")
        .accessibilityAction(named: Text("向左移动")) { move(x: -1, y: 0) }
        .accessibilityAction(named: Text("向右移动")) { move(x: 1, y: 0) }
        .accessibilityAction(named: Text("向上移动")) { move(x: 0, y: -1) }
        .accessibilityAction(named: Text("向下移动")) { move(x: 0, y: 1) }
    }

    private var position: String {
        let x = Int((selection.rect.midX / selection.imageSize.width * 100).rounded())
        let y = Int((selection.rect.midY / selection.imageSize.height * 100).rounded())
        return "中心距左侧 \(x)%，距顶部 \(y)%"
    }

    private func move(x: CGFloat, y: CGFloat) {
        let dx = max(1, (selection.imageSize.width - selection.rect.width) / 20)
        let dy = max(1, (selection.imageSize.height - selection.rect.height) / 20)
        selection = selection.moved(by: CGSize(width: x * dx, height: y * dy), scale: 1)
    }

    private func drag(scale: CGFloat) -> some Gesture {
        DragGesture(minimumDistance: 0, coordinateSpace: .named("profile-avatar-image"))
            .updating($translation) { value, offset, _ in offset = value.translation }
            .onEnded { value in selection = selection.moved(by: value.translation, scale: scale) }
    }

    private func overlay(size: CGSize, box: CGRect) -> some View {
        Canvas { context, _ in
            var mask = Path(CGRect(origin: .zero, size: size))
            mask.addRect(box)
            context.fill(mask, with: .color(.black.opacity(0.5)), style: FillStyle(eoFill: true))
            var grid = Path()
            for step in 1...2 {
                let x = box.minX + box.width * CGFloat(step) / 3
                let y = box.minY + box.height * CGFloat(step) / 3
                grid.move(to: CGPoint(x: x, y: box.minY))
                grid.addLine(to: CGPoint(x: x, y: box.maxY))
                grid.move(to: CGPoint(x: box.minX, y: y))
                grid.addLine(to: CGPoint(x: box.maxX, y: y))
            }
            context.stroke(grid, with: .color(.white.opacity(0.3)), lineWidth: 1)
            let inset = min(1, box.width / 4)
            context.stroke(Path(box.insetBy(dx: inset, dy: inset)), with: .color(.white), lineWidth: inset * 2)
        }
        .frame(width: size.width, height: size.height)
    }
}
