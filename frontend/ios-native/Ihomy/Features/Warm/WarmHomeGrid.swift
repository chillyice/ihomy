import SwiftUI

// MARK: - 暖居首页网格排版与插入落点
// 逐条翻译 Web `WarmHome.vue` 的 12 列 CSS Grid + `utils/dragInsert.js` 的 `pickInsertIndex`:
// - 桌面:12 列、自动行高 80、gap 16,按布局顺序做稀疏自动放置(`grid-auto-flow: row`);
// - 宽度 ≤ 880 时由视图改为单列纵排,这里只保留拖拽/缩放所需的纯函数。

enum WarmGridMetrics {
    static let columns = 12
    static let gap: CGFloat = 16
    static let rowHeight: CGFloat = 80
    static let rowStride: CGFloat = 96
    static let allowedSpans: [Int] = [1, 2, 4, 6, 8, 12]
    static let allowedRows: [Int] = [1, 2, 3, 4, 6]

    static func columnWidth(_ gridWidth: CGFloat) -> CGFloat {
        max(0, (gridWidth - CGFloat(columns - 1) * gap) / CGFloat(columns))
    }
}

struct WarmGridPlacement: Identifiable {
    let id: String
    let col: Int
    let row: Int
    let span: Int
    let rowSpan: Int
    let rect: CGRect
}

struct WarmGridLayoutResult {
    let placements: [WarmGridPlacement]
    let height: CGFloat

    var byId: [String: WarmGridPlacement] {
        Dictionary(uniqueKeysWithValues: placements.map { ($0.id, $0) })
    }
}

enum WarmGridLayout {
    /// CSS Grid 稀疏自动放置:按顺序把每个条目放进最早的合法位置,游标只向后移动。
    static func compute(entries: [WarmGridEntry], width: CGFloat) -> WarmGridLayoutResult {
        let colW = WarmGridMetrics.columnWidth(width)
        let gap = WarmGridMetrics.gap
        let rowH = WarmGridMetrics.rowHeight
        let stride = WarmGridMetrics.rowStride
        var occupied = Set<Int>()
        var placements: [WarmGridPlacement] = []
        var cursorRow = 0
        var cursorCol = 0
        var maxRowEnd = 0

        for entry in entries {
            let span = min(max(entry.span, 1), WarmGridMetrics.columns)
            let rowSpan = max(entry.row, 1)
            var placedRow = cursorRow
            var placedCol = cursorCol
            var found = false

            while !found {
                if placedCol + span > WarmGridMetrics.columns {
                    placedRow += 1
                    placedCol = 0
                    continue
                }
                var fits = true
                for r in placedRow..<(placedRow + rowSpan) {
                    let base = r * WarmGridMetrics.columns
                    for c in placedCol..<(placedCol + span) {
                        if occupied.contains(base + c) {
                            fits = false
                            break
                        }
                    }
                    if !fits { break }
                }
                if fits {
                    found = true
                } else {
                    placedCol += 1
                }
            }

            for r in placedRow..<(placedRow + rowSpan) {
                let base = r * WarmGridMetrics.columns
                for c in placedCol..<(placedCol + span) {
                    occupied.insert(base + c)
                }
            }

            let rect = CGRect(
                x: CGFloat(placedCol) * (colW + gap),
                y: CGFloat(placedRow) * stride,
                width: CGFloat(span) * colW + CGFloat(span - 1) * gap,
                height: CGFloat(rowSpan) * rowH + CGFloat(rowSpan - 1) * gap
            )
            placements.append(WarmGridPlacement(
                id: entry.id,
                col: placedCol,
                row: placedRow,
                span: span,
                rowSpan: rowSpan,
                rect: rect
            ))

            if placedRow + rowSpan > maxRowEnd {
                maxRowEnd = placedRow + rowSpan
            }
            if placedCol + span >= WarmGridMetrics.columns {
                cursorRow = placedRow + 1
                cursorCol = 0
            } else {
                cursorRow = placedRow
                cursorCol = placedCol + span
            }
        }

        let height = maxRowEnd > 0 ? CGFloat(maxRowEnd) * stride - gap : 0
        return WarmGridLayoutResult(placements: placements, height: height)
    }
}

// MARK: - 拖拽插入落点(对应 `utils/dragInsert.js`)

struct WarmInsertBox: Identifiable {
    let id: String
    let left: CGFloat
    let top: CGFloat
    let right: CGFloat
    let bottom: CGFloat
}

extension WarmInsertBox {
    init(id: String, rect: CGRect) {
        self.id = id
        self.left = rect.minX
        self.top = rect.minY
        self.right = rect.maxX
        self.bottom = rect.maxY
    }
}

enum WarmDragInsert {
    static func distanceToBox(_ box: WarmInsertBox, x: CGFloat, y: CGFloat) -> CGFloat {
        let dx = max(max(box.left - x, 0), x - box.right)
        let dy = max(max(box.top - y, 0), y - box.bottom)
        return dx * dx + dy * dy
    }

    /// 与 Web `pickInsertIndex` 逐行一致:最近卡片 + 中线前后决定 index,±4 回滞避免边界抖动。
    static func pickInsertIndex(
        boxes: [WarmInsertBox],
        others: [WarmWidgetLayout],
        x: CGFloat,
        y: CGFloat,
        current: Int?,
        sourceId: String,
        gridRect: CGRect?
    ) -> Int {
        if boxes.isEmpty { return 0 }
        if let gridRect, y < gridRect.minY { return 0 }
        if let gridRect, y > gridRect.maxY { return others.count }

        var target: WarmInsertBox = boxes[0]
        var minDistance = CGFloat.infinity
        for box in boxes {
            let distance = distanceToBox(box, x: x, y: y)
            if distance < minDistance || (distance == minDistance && box.id == sourceId) {
                minDistance = distance
                target = box
            }
        }

        if target.id == sourceId { return current ?? others.count }
        guard let index = others.firstIndex(where: { $0.id == target.id }) else {
            return current ?? others.count
        }
        let spansRow: Bool
        if let gridRect {
            spansRow = target.left <= gridRect.minX + 1 && target.right >= gridRect.maxX - 1
        } else {
            spansRow = false
        }
        let vertical = spansRow || y < target.top || y > target.bottom
        let offset = vertical
            ? y - (target.top + target.bottom) / 2
            : x - (target.left + target.right) / 2
        if abs(offset) <= 4 && (current == index || current == index + 1) {
            return current ?? others.count
        }
        return offset < 0 ? index : index + 1
    }

    /// 缩放列宽吸附:严格 `<` 取升序档位中距离最近的一档。
    static func nearestSpan(targetWidth: CGFloat, colW: CGFloat) -> Int {
        var best = WarmGridMetrics.allowedSpans[0]
        var bestDistance = CGFloat.infinity
        for span in WarmGridMetrics.allowedSpans {
            let width = CGFloat(span) * colW + CGFloat(span - 1) * WarmGridMetrics.gap
            let distance = abs(width - targetWidth)
            if distance < bestDistance {
                bestDistance = distance
                best = span
            }
        }
        return best
    }

    /// 缩放行高吸附:80pt 基准行 + 16pt gap。
    static func nearestRow(targetHeight: CGFloat) -> Int {
        var best = WarmGridMetrics.allowedRows[0]
        var bestDistance = CGFloat.infinity
        for row in WarmGridMetrics.allowedRows {
            let height = CGFloat(row) * WarmGridMetrics.rowHeight + CGFloat(row - 1) * WarmGridMetrics.gap
            let distance = abs(height - targetHeight)
            if distance < bestDistance {
                bestDistance = distance
                best = row
            }
        }
        return best
    }
}

// MARK: - 渲染条目(真卡 / 拖入占位 / 排序槽位)

struct WarmGridEntry: Identifiable, Equatable {
    enum Kind: Equatable {
        case widget(WarmResolvedWidget)
        case slot(sourceId: String)
        case dropPreview(label: String, icon: String, hint: String)
    }

    let id: String
    let span: Int
    let row: Int
    let kind: Kind
    /// 排序时源卡片被抽出悬浮在网格之上,槽位沿用源条目(与 Web 把 source 推到最后一致)。
    let floatingSource: WarmResolvedWidget?
    /// 拖入占位的样式归属(用于数据可见性判定;Web 里是 `__preview__`,不命中任何隐藏规则)。
    let previewLabel: String?
    let previewIcon: String?
    let previewHint: String?
    let previewBase: String?

    init(resolved: WarmResolvedWidget) {
        id = resolved.id
        span = resolved.span
        row = resolved.row
        kind = .widget(resolved)
        floatingSource = nil
        previewLabel = nil
        previewIcon = nil
        previewHint = nil
        previewBase = nil
    }

    static func slot(source: WarmResolvedWidget) -> WarmGridEntry {
        WarmGridEntry(
            id: "__slot__",
            span: source.span,
            row: source.row,
            kind: .slot(sourceId: source.id),
            floatingSource: source
        )
    }

    static func dropPreview(id: String, label: String, icon: String, hint: String, span: Int, row: Int) -> WarmGridEntry {
        WarmGridEntry(
            id: id,
            span: span,
            row: row,
            kind: .dropPreview(label: label, icon: icon, hint: hint),
            floatingSource: nil
        )
    }

    private init(
        id: String,
        span: Int,
        row: Int,
        kind: Kind,
        floatingSource: WarmResolvedWidget?
    ) {
        self.id = id
        self.span = span
        self.row = row
        self.kind = kind
        self.floatingSource = floatingSource
        switch kind {
        case .widget(let resolved):
            previewLabel = resolved.label
            previewIcon = resolved.icon
            previewHint = nil
            previewBase = resolved.base
        case .slot:
            previewLabel = nil
            previewIcon = nil
            previewHint = nil
            previewBase = nil
        case .dropPreview(let label, let icon, let hint):
            previewLabel = label
            previewIcon = icon
            previewHint = hint
            previewBase = id
        }
    }

    var resolvedWidget: WarmResolvedWidget? {
        if case .widget(let resolved) = kind { return resolved }
        return nil
    }

    var isPreview: Bool {
        switch kind {
        case .widget: return false
        case .slot, .dropPreview: return true
        }
    }

    var isCompact: Bool { span <= 2 }

    var baseOf: String {
        switch kind {
        case .widget(let resolved): return resolved.base
        case .slot: return "__slot__"
        case .dropPreview: return id
        }
    }

    var moduleCode: String? {
        switch kind {
        case .widget(let resolved): return resolved.moduleCode
        default: return nil
        }
    }

    var isLinkCard: Bool {
        if case .widget(let resolved) = kind { return resolved.isLinkCard }
        return false
    }

    var dataKey: String {
        if case .widget(let resolved) = kind { return resolved.dataKey }
        return ""
    }

    var tileRoute: NativeRoute? {
        if case .widget(let resolved) = kind { return resolved.tileRoute }
        return nil
    }

    var cardRoute: NativeRoute? {
        if case .widget(let resolved) = kind { return resolved.cardRoute }
        return nil
    }
}

// MARK: - 手势状态

struct WarmReorderPreview: Equatable {
    let id: String
    var index: Int
    let width: CGFloat
    let height: CGFloat
    /// 当前指针位置(网格命名坐标系)。
    var pointer: CGPoint
    /// 按下点相对卡片左上角的偏移,悬浮卡片保持抓到哪就跟着哪。
    let grabOffset: CGPoint
}

struct WarmResizeState: Equatable {
    let id: String
    let startLocation: CGPoint
    let startWidth: CGFloat
    let startHeight: CGFloat
    let colW: CGFloat
    var currentSpan: Int
    var currentRow: Int
}

struct WarmDropPreview: Equatable {
    let code: String
    let label: String
    let icon: String
    let index: Int
}

// MARK: - 网格测量偏好

struct WarmGridFramePreferenceKey: PreferenceKey {
    static let defaultValue: [String: CGRect] = [:]

    static func reduce(value: inout [String: CGRect], nextValue: () -> [String: CGRect]) {
        value.merge(nextValue(), uniquingKeysWith: { _, new in new })
    }
}

struct WarmGridSizePreferenceKey: PreferenceKey {
    static let defaultValue: CGSize = .zero

    static func reduce(value: inout CGSize, nextValue: () -> CGSize) {
        value = nextValue()
    }
}
