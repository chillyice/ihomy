import SwiftUI
import UIKit

// MARK: - 画布辅助类型

struct ItemCanvasBoundary {
    let roomId: Int64
    let kind: String // vertex | edge
    let edgeIdx: Int
    let point: CGPoint
}

private enum ItemCanvasHit {
    case roomVertex(Int64, Int)
    case roomEdge(Int64, Int)
    case furnCorner(Int64, Int)
    case item(Int64)
    case furniture(Int64)
    case room(Int64)
}

private enum ItemCanvasPrompt {
    case renameRoom(Int64, String)
    case renameFurniture(Int64, String)
    case edgeLength(Int64, Int, String)
    case calibrate(CGFloat)
}

private enum ItemCanvasResizeMode {
    case move
    case resize(Int)
}

private enum ItemCanvasDrag {
    case none
    case pan(startOffset: CGPoint)
    case roomMove(roomId: Int64, startWorld: CGPoint, originals: [Int64: [CGPoint]])
    case vertex(roomId: Int64, startWorld: CGPoint, originals: [Int64: [CGPoint]])
    case furniture(id: Int64, startWorld: CGPoint, original: CGRect, roomId: Int64?, mode: ItemCanvasResizeMode)
    case item(id: Int64, startWorld: CGPoint, anchor: CGPoint)
    case image(startWorld: CGPoint, original: ItemImgTransform)
    case imageScale(corner: Int, startRect: CGRect, original: ItemImgTransform)
    case drawRect(startWorld: CGPoint)
}

/// 户型图画布:视图(蜡笔描边/房间面积/家具/物品高亮)与编辑(绘制/拖拽/裁剪/粘合/标定/尺子/底图调整)。
struct ItemFloorPlanCanvas: View {
    @Environment(AppEnvironment.self) private var env
    let store: ItemStore
    var onCreateRoomGeometry: ([CGPoint]) -> Void
    var onEditFurnitureItems: (Int64) -> Void
    var onToast: (String) -> Void = { _ in }

    @State private var viewScale: CGFloat = 1
    @State private var viewOffset: CGPoint = .zero
    @State private var minimapOrigin: CGPoint?
    @State private var minimapFolded = false
    @GestureState private var minimapDrag: CGSize = .zero
    @State private var dragMode: ItemCanvasDrag = .none
    @State private var panMoved = false
    @State private var dragPolys: [Int64: [CGPoint]] = [:]
    @State private var dragFurnId: Int64?
    @State private var dragFurnRect: CGRect?
    @State private var dragItemId: Int64?
    @State private var dragItemPoint: CGPoint?
    @State private var dragImg: ItemImgTransform?
    @State private var drawRectWorld: CGRect?
    @State private var polyPoints: [CGPoint] = []
    @State private var polyHover: CGPoint?
    @State private var cutFirst: ItemCanvasBoundary?
    @State private var cutHover: ItemCanvasBoundary?
    @State private var glueFirstRoom: Int64?
    @State private var glueHoverRoom: Int64?
    @State private var rulerFirst: CGPoint?
    @State private var rulerHover: CGPoint?
    @State private var measureFirst: CGPoint?
    @State private var measureHover: CGPoint?
    @State private var calibratePx: CGFloat = 0
    @State private var prompt: ItemCanvasPrompt?
    @State private var promptText = ""
    @State private var showPrompt = false
    @State private var lastTapTime = Date.distantPast
    @State private var lastTapPoint = CGPoint.zero
    @State private var pulse = false
    @State private var magStart: (scale: CGFloat, offset: CGPoint)?

    private var palette: ThemePalette { env.theme.palette }

    // Web 户型纸张在两种明暗模式下都保留暖底，按钮和小地图跟随主题。
    private let canvasBackground = Color(hex: 0xF6EFE4)

    // 同层新增房间或家具后保留手动缩放，只在切换楼层或底图就绪时重新适配。
    private var fitKey: String {
        "\(store.currentHouseId ?? 0)|\(store.currentFloor)|\(store.fitToken)|\(store.floorImage != nil)"
    }

    var body: some View {
        GeometryReader { geo in
            ZStack(alignment: .topLeading) {
                Canvas { context, size in
                    drawCanvas(&context, size: size)
                }
                .contentShape(Rectangle())
                .gesture(
                    DragGesture(minimumDistance: 0, coordinateSpace: .local)
                        .onChanged { value in handleDragChanged(value, size: geo.size) }
                        .onEnded { value in handleDragEnded(value, size: geo.size) }
                )
                .simultaneousGesture(
                    MagnifyGesture()
                        .onChanged { value in handleMagnifyChanged(value, size: geo.size) }
                        .onEnded { _ in magStart = nil }
                )

                zoomControls(size: geo.size)
                    .padding(10)
                minimap(size: geo.size)
            }
            .clipped()
            .onAppear {
                if !pulse {
                    withAnimation(.easeInOut(duration: 1.0).repeatForever(autoreverses: true)) { pulse = true }
                }
            }
            // 首帧直接用 GeometryReader 的尺寸，不回读本次回调中刚写入的 @State。
            .onChange(of: geo.size, initial: true) { _, size in
                restoreViewport(in: size)
            }
            .onChange(of: fitKey) { _, _ in
                restoreViewport(in: geo.size)
            }
            .onChange(of: store.focusToken) { _, _ in
                if let id = store.focusedItemId { focusItem(id, in: geo.size) }
            }
            .onChange(of: store.polyFinishToken) { _, _ in finishPoly() }
            .onChange(of: store.editMode) { _, editing in
                if !editing {
                    clearDrafts()
                    store.pendingPresetType = nil
                    store.pendingLibraryFurnitureId = nil
                }
            }
            .alert(promptTitle, isPresented: $showPrompt) {
                TextField("", text: $promptText)
                    .keyboardType(promptIsNumeric ? .decimalPad : .default)
                Button("取消", role: .cancel) { prompt = nil }
                Button("确定") { confirmPrompt() }
            } message: {
                Text(promptMessage)
            }
        }
    }

    // MARK: - 坐标与几何快照

    private func toWorld(_ screen: CGPoint, size: CGSize) -> CGPoint {
        ItemGeometry.world(screen, scale: viewScale, offset: viewOffset)
    }

    private func toScreen(_ world: CGPoint) -> CGPoint {
        ItemGeometry.screen(world, scale: viewScale, offset: viewOffset)
    }

    private var currentImg: ItemImgTransform { dragImg ?? store.floorImg }

    private var imageWorldRect: CGRect? {
        guard let img = store.floorImage, img.size.width > 0, img.size.height > 0 else { return nil }
        let t = currentImg
        let k = max(0.05, CGFloat(t.k))
        return CGRect(x: t.x, y: t.y, width: Double(img.size.width * k), height: Double(img.size.height * k))
    }

    private var baseRoomPolys: [Int64: [CGPoint]] {
        var out: [Int64: [CGPoint]] = [:]
        for r in store.floorPlan?.safeRooms ?? [] {
            let pts = ItemGeometry.parse(r.geometry).map(ItemGeometry.toCG)
            if pts.count >= 1 { out[r.id] = pts }
        }
        for (id, pts) in dragPolys { out[id] = pts }
        return out
    }

    private var furnitureRects: [Int64: CGRect] {
        var out: [Int64: CGRect] = [:]
        for f in store.floorPlan?.safeFurnitures ?? [] {
            if f.id == dragFurnId, let rect = dragFurnRect {
                out[f.id] = rect
                continue
            }
            guard let x = f.x, let y = f.y, let w = f.w, let h = f.h else { continue }
            out[f.id] = CGRect(x: x, y: y, width: w, height: h)
        }
        return out
    }

    private func itemAnchor(_ id: Int64) -> CGPoint? {
        guard let it = store.floorPlan?.safeItems.first(where: { $0.id == id }) else { return nil }
        return anchor(for: it)
    }

    private func anchor(for it: ItemFloorItem) -> CGPoint? {
        guard store.floorDesigned else { return nil }
        if it.id == dragItemId, let p = dragItemPoint, it.furnitureId != nil || it.roomId != nil {
            return p
        }
        let rects = furnitureRects
        let polys = baseRoomPolys
        if let fid = it.furnitureId, let rect = rects[fid] {
            return CGPoint(
                x: rect.minX + CGFloat(it.relX ?? 0.5) * rect.width,
                y: rect.minY + CGFloat(it.relY ?? 0.5) * rect.height
            )
        }
        if let rid = it.roomId, let poly = polys[rid], poly.count >= 3 {
            let b = ItemGeometry.polyBBox(poly)
            return CGPoint(
                x: b.minX + CGFloat(it.relX ?? 0.5) * b.width,
                y: b.minY + CGFloat(it.relY ?? 0.5) * b.height
            )
        }
        if let rid = it.roomId, let f = store.floorPlan?.safeFurnitures.first(where: { $0.roomId == rid && $0.hasGeometry }) {
            let rect = CGRect(x: f.x ?? 0, y: f.y ?? 0, width: f.w ?? 0, height: f.h ?? 0)
            return CGPoint(x: rect.midX, y: rect.midY)
        }
        return nil
    }

    private func viewportWorldRect(size: CGSize) -> CGRect {
        let tl = toWorld(.zero, size: size)
        let br = toWorld(CGPoint(x: size.width, y: size.height), size: size)
        return CGRect(x: tl.x, y: tl.y, width: br.x - tl.x, height: br.y - tl.y)
    }

    private func contentBounds() -> CGRect? {
        var rect: CGRect?
        func merge(_ r: CGRect) {
            rect = rect.map { $0.union(r) } ?? r
        }
        for (_, pts) in baseRoomPolys where pts.count >= 3 {
            merge(ItemGeometry.polyBBox(pts))
        }
        for (_, r) in furnitureRects { merge(r) }
        if let ir = imageWorldRect { merge(ir) }
        return rect
    }

    private func restoreViewport(in size: CGSize) {
        if let id = store.focusedItemId, itemAnchor(id) != nil {
            focusItem(id, in: size)
        } else {
            fitToContent(in: size)
        }
    }

    private func fitToContent(in viewSize: CGSize) {
        guard viewSize.width > 0, viewSize.height > 0 else { return }
        guard let bounds = contentBounds(), bounds.width > 1, bounds.height > 1 else {
            withAnimation(.easeInOut(duration: 0.2)) {
                viewScale = 1
                viewOffset = .zero
            }
            return
        }
        let fitted = ItemGeometry.fitTransform(content: bounds, viewSize: viewSize)
        withAnimation(.easeInOut(duration: 0.22)) {
            viewScale = fitted.scale
            viewOffset = fitted.offset
        }
    }

    private func focusItem(_ id: Int64, in viewSize: CGSize) {
        guard let anchor = itemAnchor(id), viewSize.width > 0 else { return }
        let targetScale = max(viewScale, 1.6)
        withAnimation(.easeInOut(duration: 0.28)) {
            viewScale = targetScale
            viewOffset = CGPoint(
                x: viewSize.width / 2 - anchor.x * targetScale,
                y: viewSize.height / 2 - anchor.y * targetScale
            )
        }
    }

    // MARK: - 手势

    private func handleDragChanged(_ value: DragGesture.Value, size: CGSize) {
        let startWorld = toWorld(value.startLocation, size: size)
        let curWorld = toWorld(value.location, size: size)
        if case .none = dragMode {
            panMoved = false
            beginDrag(at: startWorld, startLocation: value.startLocation, size: size)
        }
        switch dragMode {
        case .none:
            break
        case .pan(let startOffset):
            if hypot(value.translation.width, value.translation.height) > 4 { panMoved = true }
            viewOffset = CGPoint(x: startOffset.x + value.translation.width, y: startOffset.y + value.translation.height)
            if store.editMode {
                switch store.tool {
                case .drawPoly: polyHover = curWorld
                case .cut: cutHover = detectBoundary(at: curWorld, cutId: cutFirst?.roomId)
                case .glue: glueHoverRoom = hitTestRoomBody(at: curWorld)
                case .calibrate: if measureFirst != nil { measureHover = curWorld }
                case .ruler: if rulerFirst != nil { rulerHover = curWorld }
                default: break
                }
            }
        case .roomMove(let roomId, let start, let originals):
            panMoved = true
            let delta = CGPoint(x: curWorld.x - start.x, y: curWorld.y - start.y)
            let base = originals[roomId] ?? []
            let movingSet = base.map { CGPoint(x: $0.x + delta.x, y: $0.y + delta.y) }
            var next: [Int64: [CGPoint]] = [:]
            for (rid, pts) in originals {
                if rid == roomId {
                    next[rid] = movingSet
                } else {
                    next[rid] = pts.map { p in
                        if let idx = base.firstIndex(where: { ItemGeometry.sameCG($0, p, eps: 1.0) }) {
                            return CGPoint(x: base[idx].x + delta.x, y: base[idx].y + delta.y)
                        }
                        return p
                    }
                }
            }
            dragPolys = next
        case .vertex(_, let start, let originals):
            panMoved = true
            let delta = CGPoint(x: curWorld.x - start.x, y: curWorld.y - start.y)
            var next: [Int64: [CGPoint]] = [:]
            for (rid, pts) in originals {
                next[rid] = pts.map { p in
                    ItemGeometry.sameCG(p, start, eps: 1.0) ? CGPoint(x: p.x + delta.x, y: p.y + delta.y) : p
                }
            }
            dragPolys = next
        case .furniture(let id, let start, let original, _, let mode):
            panMoved = true
            dragFurnId = id
            let delta = CGPoint(x: curWorld.x - start.x, y: curWorld.y - start.y)
            switch mode {
            case .move:
                dragFurnRect = original.offsetBy(dx: delta.x, dy: delta.y)
            case .resize(let corner):
                let anchor: CGPoint
                switch corner {
                case 0: anchor = CGPoint(x: original.maxX, y: original.maxY)
                case 1: anchor = CGPoint(x: original.minX, y: original.maxY)
                case 2: anchor = CGPoint(x: original.minX, y: original.minY)
                default: anchor = CGPoint(x: original.maxX, y: original.minY)
                }
                let p = curWorld
                let minX = min(anchor.x, p.x), maxX = max(anchor.x, p.x)
                let minY = min(anchor.y, p.y), maxY = max(anchor.y, p.y)
                dragFurnRect = CGRect(x: minX, y: minY, width: max(20, maxX - minX), height: max(20, maxY - minY))
            }
        case .item(let id, let start, let anchor):
            panMoved = true
            dragItemId = id
            let delta = CGPoint(x: curWorld.x - start.x, y: curWorld.y - start.y)
            dragItemPoint = CGPoint(x: anchor.x + delta.x, y: anchor.y + delta.y)
        case .image(let start, let original):
            panMoved = true
            let delta = CGPoint(x: curWorld.x - start.x, y: curWorld.y - start.y)
            dragImg = ItemImgTransform(
                x: original.x + Double(delta.x),
                y: original.y + Double(delta.y),
                k: original.k
            )
        case .imageScale(let corner, let startRect, let original):
            panMoved = true
            let p = curWorld
            let anchor: CGPoint
            switch corner {
            case 0: anchor = CGPoint(x: startRect.maxX, y: startRect.maxY)
            case 1: anchor = CGPoint(x: startRect.minX, y: startRect.maxY)
            case 2: anchor = CGPoint(x: startRect.minX, y: startRect.minY)
            default: anchor = CGPoint(x: startRect.maxX, y: startRect.minY)
            }
            let origW = startRect.width / max(CGFloat(original.k), 0.001)
            let origH = startRect.height / max(CGFloat(original.k), 0.001)
            let dx = abs(p.x - anchor.x), dy = abs(p.y - anchor.y)
            var k = max(dx / max(origW, 1), dy / max(origH, 1))
            k = max(0.05, min(12, k))
            let w = origW * k, h = origH * k
            var nx = anchor.x, ny = anchor.y
            switch corner {
            case 0: nx = anchor.x - w; ny = anchor.y - h
            case 1: nx = anchor.x; ny = anchor.y - h
            case 2: nx = anchor.x; ny = anchor.y
            default: nx = anchor.x - w; ny = anchor.y
            }
            dragImg = ItemImgTransform(x: Double(nx), y: Double(ny), k: Double(k))
        case .drawRect(let start):
            panMoved = true
            drawRectWorld = normalizedRect(start, curWorld)
        }
    }

    private func handleDragEnded(_ value: DragGesture.Value, size: CGSize) {
        let startWorld = toWorld(value.startLocation, size: size)
        let curWorld = toWorld(value.location, size: size)
        let moved = panMoved || hypot(value.translation.width, value.translation.height) > 5
        if !moved {
            // 轻点:先清掉拖拽建立但尚未提交的临时状态,再按点击处理
            dragPolys = [:]
            dragFurnId = nil
            dragFurnRect = nil
            dragItemId = nil
            dragItemPoint = nil
            dragImg = nil
            drawRectWorld = nil
            dragMode = .none
            panMoved = false
            handleTap(at: value.location, world: startWorld, size: size)
            return
        }
        switch dragMode {
        case .none, .pan:
            break
        case .roomMove, .vertex:
            let changes = dragPolys.compactMap { (rid, pts) -> (id: Int64, points: [CGPoint])? in
                let old = ItemGeometry.parse(store.floorPlan?.safeRooms.first(where: { $0.id == rid })?.geometry).map(ItemGeometry.toCG)
                let same = old.count == pts.count && zip(old, pts).allSatisfy { ItemGeometry.sameCG($0, $1, eps: 0.2) }
                return same ? nil : (rid, pts)
            }
            dragPolys = [:]
            if !changes.isEmpty {
                Task {
                    do {
                        try await store.saveRoomsBatch(changes)
                    } catch {
                        store.showToast(apiMessage(error), style: .error)
                    }
                }
            }
        case .furniture(let id, _, let original, let roomId, _):
            let rect = dragFurnRect ?? original
            dragFurnRect = nil
            dragFurnId = nil
            let center = CGPoint(x: rect.midX, y: rect.midY)
            let targetRoom = baseRoomPolys.first(where: { rid, poly in
                poly.count >= 3 && ItemGeometry.pointInPoly(center, poly)
            })?.key
            Task {
                do {
                    try await store.saveFurnitureGeometry(
                        id: id, x: Double(rect.minX), y: Double(rect.minY),
                        w: Double(rect.width), h: Double(rect.height),
                        roomId: targetRoom ?? roomId, type: nil
                    )
                } catch {
                    store.showToast(apiMessage(error), style: .error)
                }
            }
        case .item(let id, _, _):
            let point = dragItemPoint
            dragItemId = nil
            dragItemPoint = nil
            if let point, let it = store.floorPlan?.safeItems.first(where: { $0.id == id }) {
                if let fid = it.furnitureId, let rect = furnitureRects[fid], rect.width > 0, rect.height > 0 {
                    let rx = Double(max(0, min(1, (point.x - rect.minX) / rect.width)))
                    let ry = Double(max(0, min(1, (point.y - rect.minY) / rect.height)))
                    Task {
                        do { try await store.saveItemPlace(id: id, relX: rx, relY: ry) }
                        catch { store.showToast(apiMessage(error), style: .error) }
                    }
                } else if let rid = it.roomId, let poly = baseRoomPolys[rid], poly.count >= 3 {
                    let b = ItemGeometry.polyBBox(poly)
                    let rx = Double(max(0, min(1, (point.x - b.minX) / max(b.width, 1))))
                    let ry = Double(max(0, min(1, (point.y - b.minY) / max(b.height, 1))))
                    Task {
                        do { try await store.saveItemPlace(id: id, relX: rx, relY: ry) }
                        catch { store.showToast(apiMessage(error), style: .error) }
                    }
                }
            }
        case .image(_, _):
            if let img = dragImg {
                dragImg = nil
                Task { await store.saveImageTransform(img) }
            }
        case .imageScale:
            if let img = dragImg {
                dragImg = nil
                Task { await store.saveImageTransform(img) }
            }
        case .drawRect(let start):
            let rect = normalizedRect(start, curWorld)
            drawRectWorld = nil
            if rect.width > 8, rect.height > 8 {
                let pts = [
                    CGPoint(x: rect.minX, y: rect.minY),
                    CGPoint(x: rect.maxX, y: rect.minY),
                    CGPoint(x: rect.maxX, y: rect.maxY),
                    CGPoint(x: rect.minX, y: rect.maxY)
                ]
                clearDrafts()
                onCreateRoomGeometry(pts)
            }
        }
        dragMode = .none
        panMoved = false
    }

    private func handleMagnifyChanged(_ value: MagnifyGesture.Value, size: CGSize) {
        if magStart == nil { magStart = (viewScale, viewOffset) }
        guard let base = magStart else { return }
        let newScale = max(0.08, min(12, base.scale * value.magnification))
        let center = CGPoint(x: size.width / 2, y: size.height / 2)
        let world = ItemGeometry.world(center, scale: base.scale, offset: base.offset)
        viewScale = newScale
        viewOffset = CGPoint(x: center.x - world.x * newScale, y: center.y - world.y * newScale)
    }

    private func normalizedRect(_ a: CGPoint, _ b: CGPoint) -> CGRect {
        CGRect(x: min(a.x, b.x), y: min(a.y, b.y), width: abs(b.x - a.x), height: abs(b.y - a.y))
    }

    private func beginDrag(at world: CGPoint, startLocation: CGPoint, size: CGSize) {
        if store.pendingPresetType != nil || store.pendingLibraryFurnitureId != nil {
            dragMode = .pan(startOffset: viewOffset)
            return
        }
        if store.editMode {
            switch store.tool {
            case .drawRect:
                dragMode = .drawRect(startWorld: world)
                drawRectWorld = CGRect(origin: world, size: .zero)
                return
            case .image:
                if let ir = imageWorldRect {
                    let th = 16 / max(viewScale, 0.01)
                    let corners = [
                        CGPoint(x: ir.minX, y: ir.minY), CGPoint(x: ir.maxX, y: ir.minY),
                        CGPoint(x: ir.maxX, y: ir.maxY), CGPoint(x: ir.minX, y: ir.maxY)
                    ]
                    if let idx = corners.firstIndex(where: { hypot($0.x - world.x, $0.y - world.y) < th }) {
                        dragMode = .imageScale(corner: idx, startRect: ir, original: store.floorImg)
                        dragImg = store.floorImg
                        return
                    }
                    if ir.contains(world) {
                        dragMode = .image(startWorld: world, original: store.floorImg)
                        dragImg = store.floorImg
                        return
                    }
                }
                dragMode = .pan(startOffset: viewOffset)
                return
            case .select:
                if let hit = hitTest(at: world) {
                    switch hit {
                    case .roomVertex(let id, _):
                        dragMode = .vertex(roomId: id, startWorld: world, originals: baseRoomPolys)
                        return
                    case .furniture(let id):
                        guard let f = store.floorPlan?.safeFurnitures.first(where: { $0.id == id }), let rect = furnitureRects[id] else { break }
                        store.sidebarTab = .furnitures
                        store.selectedFurnitureId = id
                        store.selectedRoomId = nil
                        dragFurnId = id
                        dragFurnRect = rect
                        dragMode = .furniture(id: id, startWorld: world, original: rect, roomId: f.roomId, mode: .move)
                        return
                    case .furnCorner(let id, let corner):
                        guard let f = store.floorPlan?.safeFurnitures.first(where: { $0.id == id }), let rect = furnitureRects[id] else { break }
                        dragFurnId = id
                        dragFurnRect = rect
                        dragMode = .furniture(id: id, startWorld: world, original: rect, roomId: f.roomId, mode: .resize(corner))
                        return
                    case .item(let id):
                        if store.pendingPresetType == nil && store.pendingLibraryFurnitureId == nil,
                           let it = store.floorPlan?.safeItems.first(where: { $0.id == id }), let anchor = anchor(for: it) {
                            dragItemId = id
                            dragItemPoint = anchor
                            dragMode = .item(id: id, startWorld: world, anchor: anchor)
                            return
                        }
                    case .room(let id):
                        store.selectedRoomId = id
                        store.selectedFurnitureId = nil
                        store.sidebarTab = .rooms
                        dragMode = .roomMove(roomId: id, startWorld: world, originals: baseRoomPolys)
                        return
                    case .roomEdge:
                        break
                    }
                }
                dragMode = .pan(startOffset: viewOffset)
                return
            default:
                dragMode = .pan(startOffset: viewOffset)
                return
            }
        }
        dragMode = .pan(startOffset: viewOffset)
    }

    private func clearDrafts() {
        polyPoints = []
        polyHover = nil
        cutFirst = nil
        cutHover = nil
        glueFirstRoom = nil
        glueHoverRoom = nil
        rulerFirst = nil
        rulerHover = nil
        measureFirst = nil
        measureHover = nil
        drawRectWorld = nil
    }

    private func finishPoly() {
        let pts = ItemGeometry.dedupSeq(polyPoints)
        polyPoints = []
        polyHover = nil
        if pts.count >= 3 {
            clearDrafts()
            onCreateRoomGeometry(pts)
        }
    }

    // MARK: - 点击命中与工具

    private func handleTap(at location: CGPoint, world: CGPoint, size: CGSize) {
        let now = Date()
        let isDouble = now.timeIntervalSince(lastTapTime) < 0.36 && hypot(location.x - lastTapPoint.x, location.y - lastTapPoint.y) < 24
        lastTapTime = now
        lastTapPoint = location

        if store.editMode {
            if store.pendingPresetType != nil || store.pendingLibraryFurnitureId != nil {
                guard store.tool == .select else { return }
                Task { await store.placePending(at: world) }
                return
            }
            switch store.tool {
            case .drawPoly:
                if isDouble, polyPoints.count >= 3 {
                    finishPoly()
                    return
                }
                if polyPoints.count >= 3, let first = polyPoints.first, hypot(world.x - first.x, world.y - first.y) < 14 / max(viewScale, 0.01) {
                    finishPoly()
                    return
                }
                polyPoints.append(world)
                polyHover = world
                return
            case .cut:
                guard let hit = detectBoundary(at: world, cutId: cutFirst?.roomId) else {
                    cutHover = nil
                    return
                }
                if let first = cutFirst {
                    if hit.roomId != first.roomId {
                        cutFirst = hit
                        cutHover = nil
                        return
                    }
                    guard let room = store.floorPlan?.safeRooms.first(where: { $0.id == first.roomId }) else { return }
                    let poly = ItemGeometry.parse(room.geometry).map(ItemGeometry.toCG)
                    if ItemGeometry.cutPlanValid(poly, first.edgeIdx, first.point, hit.edgeIdx, hit.point) {
                        let a = first, b = hit
                        cutFirst = nil
                        cutHover = nil
                        Task { await store.cutRoom(roomId: a.roomId, iA: a.edgeIdx, pA: a.point, iB: b.edgeIdx, pB: b.point) }
                    } else {
                        store.showToast("裁剪线不能穿过顶点或跨出房间", style: .warning)
                    }
                } else {
                    cutFirst = hit
                }
                return
            case .glue:
                guard let hit = hitTestRoomBody(at: world) else {
                    glueFirstRoom = nil
                    return
                }
                if let first = glueFirstRoom {
                    if first == hit {
                        glueFirstRoom = nil
                    } else {
                        glueFirstRoom = nil
                        Task { await store.glueRooms(roomAId: first, roomBId: hit) }
                    }
                } else {
                    glueFirstRoom = hit
                }
                return
            case .calibrate:
                if let first = measureFirst {
                    let px = hypot(world.x - first.x, world.y - first.y)
                    measureFirst = nil
                    measureHover = nil
                    if px > 1 {
                        calibratePx = px
                        openPrompt(.calibrate(px))
                    }
                } else {
                    measureFirst = world
                }
                return
            case .ruler:
                if let first = rulerFirst {
                    let b = world
                    rulerFirst = nil
                    rulerHover = nil
                    let ruler = ItemRuler(id: UUID().uuidString, a: ItemGeometry.toItem(first), b: ItemGeometry.toItem(b))
                    let next = store.currentRulers + [ruler]
                    store.currentRulers = next
                    Task { await store.saveRulers(next) }
                } else {
                    rulerFirst = world
                }
                return
            case .select:
                guard let hit = hitTest(at: world) else {
                    store.selectedRoomId = nil
                    store.selectedFurnitureId = nil
                    store.selectedFloorItemId = nil
                    return
                }
                switch hit {
                case .roomVertex:
                    break
                case .roomEdge(let rid, let edge):
                    if isDouble, let poly = baseRoomPolys[rid], poly.count > edge {
                        let a = poly[edge], b = poly[(edge + 1) % poly.count]
                        let meters = hypot(b.x - a.x, b.y - a.y) / max(CGFloat(store.floorScale), 1)
                        openPrompt(.edgeLength(rid, edge, String(format: "%.2f", meters)))
                    }
                case .furnCorner(let id, _):
                    store.selectedFurnitureId = id
                    store.selectedRoomId = nil
                case .item(let id):
                    store.selectedFloorItemId = id
                    if isDouble {
                        store.focusedItemId = id
                        store.focusToken += 1
                    }
                case .furniture(let id):
                    store.selectedFurnitureId = id
                    store.selectedRoomId = nil
                    store.sidebarTab = .furnitures
                    if isDouble { onEditFurnitureItems(id) }
                case .room(let id):
                    store.selectedRoomId = id
                    store.selectedFurnitureId = nil
                    store.sidebarTab = .rooms
                    if isDouble, let r = store.floorPlan?.safeRooms.first(where: { $0.id == id }) {
                        openPrompt(.renameRoom(id, r.displayName))
                    }
                }
                return
            case .image, .drawRect:
                return
            }
        } else {
            // 视图模式:可点选房间/家具/物品查看
            if let hit = hitTest(at: world) {
                switch hit {
                case .item(let id):
                    store.selectedFloorItemId = id
                    if isDouble {
                        store.focusedItemId = id
                        store.focusToken += 1
                    }
                case .furniture(let id):
                    store.selectedFurnitureId = id
                    if isDouble { onEditFurnitureItems(id) }
                case .room(let id):
                    store.selectedRoomId = id
                    store.selectedFurnitureId = nil
                    store.selectedFloorItemId = nil
                default:
                    break
                }
            } else {
                store.selectedRoomId = nil
                store.selectedFurnitureId = nil
                store.selectedFloorItemId = nil
            }
        }
    }

    private func hitTestRoomBody(at world: CGPoint) -> Int64? {
        let polys = baseRoomPolys
        return polys.first(where: { $0.value.count >= 3 && ItemGeometry.pointInPoly(world, $0.value) })?.key
    }

    private func detectBoundary(at p: CGPoint, cutId: Int64?) -> ItemCanvasBoundary? {
        let polys = baseRoomPolys
        let th = 14 / max(viewScale, 0.01)
        var vCands: [(roomId: Int64, idx: Int, dist: CGFloat)] = []
        var eCands: [(roomId: Int64, edge: Int, point: CGPoint, dist: CGFloat)] = []
        for (rid, poly) in polys where poly.count >= 3 {
            for i in 0..<poly.count {
                let vd = hypot(p.x - poly[i].x, p.y - poly[i].y)
                if vd < th { vCands.append((rid, i, vd)) }
                let proj = ItemGeometry.nearestOnSegment(p, poly[i], poly[(i + 1) % poly.count])
                if proj.dist < th { eCands.append((rid, i, proj.point, proj.dist)) }
            }
        }
        if let cutId {
            if let v = vCands.filter({ $0.roomId == cutId }).min(by: { $0.dist < $1.dist }) {
                return ItemCanvasBoundary(roomId: cutId, kind: "vertex", edgeIdx: v.idx, point: polys[cutId]![v.idx])
            }
            if let e = eCands.filter({ $0.roomId == cutId }).min(by: { $0.dist < $1.dist }) {
                return ItemCanvasBoundary(roomId: cutId, kind: "edge", edgeIdx: e.edge, point: e.point)
            }
        }
        if let v = vCands.min(by: { $0.dist < $1.dist }) {
            return ItemCanvasBoundary(roomId: v.roomId, kind: "vertex", edgeIdx: v.idx, point: polys[v.roomId]![v.idx])
        }
        if let e = eCands.min(by: { $0.dist < $1.dist }) {
            return ItemCanvasBoundary(roomId: e.roomId, kind: "edge", edgeIdx: e.edge, point: e.point)
        }
        return nil
    }

    private func hitTest(at p: CGPoint) -> ItemCanvasHit? {
        let th = 14 / max(viewScale, 0.01)
        let designed = store.floorDesigned
        if store.editMode {
            if designed, let sid = store.selectedFurnitureId, let rect = furnitureRects[sid] {
                let corners = [
                    CGPoint(x: rect.minX, y: rect.minY), CGPoint(x: rect.maxX, y: rect.minY),
                    CGPoint(x: rect.maxX, y: rect.maxY), CGPoint(x: rect.minX, y: rect.maxY)
                ]
                if let idx = corners.firstIndex(where: { hypot($0.x - p.x, $0.y - p.y) < th }) {
                    return .furnCorner(sid, idx)
                }
            }
            if let srid = store.selectedRoomId, let poly = baseRoomPolys[srid], poly.count >= 3 {
                if let idx = poly.firstIndex(where: { hypot($0.x - p.x, $0.y - p.y) < th }) {
                    return .roomVertex(srid, idx)
                }
                for i in 0..<poly.count {
                    let a = poly[i], b = poly[(i + 1) % poly.count]
                    let mid = CGPoint(x: (a.x + b.x) / 2, y: (a.y + b.y) / 2)
                    if hypot(mid.x - p.x, mid.y - p.y) < th { return .roomEdge(srid, i) }
                }
            }
        }
        // 物品优先(在房间/家具之上)
        if designed {
            for it in store.visibleFloorItems {
                if let a = anchor(for: it), hypot(a.x - p.x, a.y - p.y) < max(th, 14 / max(viewScale, 0.01)) {
                    return .item(it.id)
                }
            }
            var furnHit: Int64?
            for f in store.floorPlan?.safeFurnitures ?? [] {
                if let rect = furnitureRects[f.id], rect.contains(p) {
                    furnHit = f.id
                    break
                }
            }
            if let fid = furnHit { return .furniture(fid) }
        }
        if let rid = hitTestRoomBody(at: p) { return .room(rid) }
        return nil
    }

    // MARK: - 弹窗

    private var promptTitle: String {
        switch prompt {
        case .renameRoom: return "编辑房间"
        case .renameFurniture: return "编辑家具"
        case .edgeLength: return "调整边长"
        case .calibrate: return "标定"
        case .none: return ""
        }
    }

    private var promptMessage: String {
        switch prompt {
        case .renameRoom, .renameFurniture: return "输入新名称"
        case .edgeLength: return "输入边长（米，保持边方向）"
        case .calibrate: return "输入两点之间的实际距离（米）"
        case .none: return ""
        }
    }

    private var promptIsNumeric: Bool {
        if case .renameRoom = prompt { return false }
        if case .renameFurniture = prompt { return false }
        return true
    }

    private func openPrompt(_ p: ItemCanvasPrompt) {
        prompt = p
        switch p {
        case .renameRoom(_, let name), .renameFurniture(_, let name):
            promptText = name
        case .edgeLength(_, _, let value):
            promptText = value
        case .calibrate:
            promptText = "1.0"
        }
        showPrompt = true
    }

    private func confirmPrompt() {
        let text = promptText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let p = prompt else { return }
        prompt = nil
        switch p {
        case .renameRoom(let id, _):
            guard !text.isEmpty else { return }
            Task { await store.renameRoom(id, to: text) }
        case .renameFurniture(let id, _):
            guard !text.isEmpty else { return }
            Task { await store.renameFurniture(id, to: text) }
        case .edgeLength(let id, let idx, _):
            guard let meters = Double(text), meters > 0 else { return }
            Task { await store.editEdgeLength(roomId: id, edgeIdx: idx, meters: meters) }
        case .calibrate(let px):
            guard let meters = Double(text), meters > 0 else { return }
            Task { await store.calibrate(pxDist: px, meters: meters) }
        }
    }

    // MARK: - 绘制

    private func drawCanvas(_ ctx: inout GraphicsContext, size: CGSize) {
        let pal = palette
        let worldRect = viewportWorldRect(size: size)
        let polys = baseRoomPolys
        let rects = furnitureRects
        let edit = store.editMode
        let scale = viewScale

        // 背景
        ctx.fill(Path(CGRect(origin: .zero, size: size)), with: .color(canvasBackground))

        // 编辑态点阵网格
        if edit {
            var step: CGFloat = 20
            while step * scale < 26 { step *= 2 }
            let startX = floor(worldRect.minX / step) * step
            let startY = floor(worldRect.minY / step) * step
            let color = Color(hex: 0xB88C6E, opacity: 0.28)
            var x = startX
            while x <= worldRect.maxX {
                var y = startY
                while y <= worldRect.maxY {
                    let sp = toScreen(CGPoint(x: x, y: y))
                    let r: CGFloat = 1.1
                    ctx.fill(Path(ellipseIn: CGRect(x: sp.x - r, y: sp.y - r, width: r * 2, height: r * 2)), with: .color(color))
                    y += step
                }
                x += step
            }
        }

        // 底图
        if let image = store.floorImage, let ir = imageWorldRect {
            let sr = CGRect(
                x: ir.minX * scale + viewOffset.x, y: ir.minY * scale + viewOffset.y,
                width: ir.width * scale, height: ir.height * scale
            )
            ctx.opacity = store.floorOpacity
            ctx.draw(Image(uiImage: image), in: sr)
            ctx.opacity = 1
            if edit && store.tool == .image {
                let path = Path(sr)
                ctx.stroke(path, with: .color(pal.brand), style: StrokeStyle(lineWidth: 1.5, dash: [6, 4]))
                let corners = [
                    CGPoint(x: sr.minX, y: sr.minY), CGPoint(x: sr.maxX, y: sr.minY),
                    CGPoint(x: sr.maxX, y: sr.maxY), CGPoint(x: sr.minX, y: sr.maxY)
                ]
                for c in corners {
                    let hr: CGFloat = 6
                    let rect = CGRect(x: c.x - hr, y: c.y - hr, width: hr * 2, height: hr * 2)
                    ctx.fill(Path(roundedRect: rect, cornerRadius: 2), with: .color(.white))
                    ctx.stroke(Path(roundedRect: rect, cornerRadius: 2), with: .color(pal.brand), lineWidth: 2)
                }
            }
        }

        let hitIds = Set(store.searchResults.map { $0.id })
        let hitRooms = Set((store.floorPlan?.safeItems ?? []).filter { hitIds.contains($0.id) }.compactMap { $0.roomId })
        // 房间填充(编辑)与蜡笔描边(视图)
        for room in store.floorPlan?.safeRooms ?? [] {
            guard let poly = polys[room.id], poly.count >= 3 else { continue }
            let sp = poly.map { toScreen($0) }
            let path = screenPath(sp)
            let selected = store.selectedRoomId == room.id
            ctx.fill(path, with: .color(Color(hex: 0xB88C6E, opacity: hitRooms.contains(room.id) ? 0.28 : 0.14)))
            if edit {
                ctx.stroke(path, with: .color(selected ? pal.brand : Color(hex: 0xB88C6E, opacity: 0.65)), style: StrokeStyle(lineWidth: selected ? 2.5 : 2, lineJoin: .round))
            } else {
                let isGlue = glueFirstRoom == room.id
                let crayonAlpha: Double = selected || isGlue ? 0.46 : 0.28
                for s in 0..<3 {
                    let jittered = jitteredPolygon(sp, seed: Double(room.id) * 7.3 + Double(s) * 31.7, amp: 1.6)
                    let p = screenPath(jittered)
                    ctx.stroke(p, with: .color((isGlue ? pal.leaf : pal.brand).opacity(crayonAlpha)), style: StrokeStyle(lineWidth: selected || isGlue ? 4.5 : 4, lineCap: .round, lineJoin: .round))
                }
            }
            if selected && edit {
                let mids = (0..<poly.count).map { i -> CGPoint in
                    let a = toScreen(poly[i]), b = toScreen(poly[(i + 1) % poly.count])
                    return CGPoint(x: (a.x + b.x) / 2, y: (a.y + b.y) / 2)
                }
                for m in mids {
                    let rect = CGRect(x: m.x - 4, y: m.y - 4, width: 8, height: 8)
                    ctx.fill(Path(rect), with: .color(.white))
                    ctx.stroke(Path(rect), with: .color(pal.brand), lineWidth: 1.5)
                }
                for v in poly {
                    let p = toScreen(v)
                    let r: CGFloat = 6
                    let rect = CGRect(x: p.x - r, y: p.y - r, width: r * 2, height: r * 2)
                    ctx.fill(Path(ellipseIn: rect), with: .color(.white))
                    ctx.stroke(Path(ellipseIn: rect), with: .color(pal.brand), lineWidth: 2)
                }
            }
        }

        // 家具
        for f in store.floorPlan?.safeFurnitures ?? [] {
            guard let rect = rects[f.id] else { continue }
            let sr = CGRect(x: rect.minX * scale + viewOffset.x, y: rect.minY * scale + viewOffset.y, width: rect.width * scale, height: rect.height * scale)
            let path = Path(roundedRect: sr, cornerRadius: 4)
            let selected = store.selectedFurnitureId == f.id
            let fill = Color(hex: 0x609080, opacity: 0.28)
            let stroke = edit ? Color(hex: 0x4F806F) : Color(hex: 0x5F9380, opacity: 0.62)
            ctx.fill(path, with: .color(fill))
            ctx.stroke(path, with: .color(selected ? pal.brand : stroke), style: StrokeStyle(lineWidth: selected ? 3 : (edit ? 1.6 : 3), lineJoin: .round))
            if selected && edit {
                let corners = [
                    CGPoint(x: sr.minX, y: sr.minY), CGPoint(x: sr.maxX, y: sr.minY),
                    CGPoint(x: sr.maxX, y: sr.maxY), CGPoint(x: sr.minX, y: sr.maxY)
                ]
                for c in corners {
                    let r: CGFloat = 5
                    let cr = CGRect(x: c.x - r, y: c.y - r, width: r * 2, height: r * 2)
                    ctx.fill(Path(cr), with: .color(.white))
                    ctx.stroke(Path(cr), with: .color(pal.brand), lineWidth: 2)
                }
            }
            let title = f.displayName
            if sr.width > 26 || sr.height > 18 {
                drawText(&ctx, title, at: CGPoint(x: sr.midX, y: sr.midY), size: edit ? 11 : 11, weight: .semibold, color: Color(hex: 0x2F5A4C))
            }
        }

        // 物品
        for it in store.visibleFloorItems {
            guard let a = anchor(for: it) else { continue }
            let p = toScreen(a)
            let highlighted = store.focusedItemId == it.id || hitIds.contains(it.id)
            if highlighted {
                let haloR: CGFloat = (pulse ? 14 : 9)
                ctx.fill(Path(ellipseIn: CGRect(x: p.x - haloR, y: p.y - haloR, width: haloR * 2, height: haloR * 2)), with: .color(Color(hex: 0xE0A030, opacity: 0.25)))
            }
            let r: CGFloat = 6
            let rect = CGRect(x: p.x - r, y: p.y - r, width: r * 2, height: r * 2)
            let dot = Path(ellipseIn: rect)
            ctx.fill(dot, with: .color(highlighted ? Color(hex: 0xE0A030) : Color(hex: 0xB04A3A)))
            ctx.stroke(dot, with: .color(.white), lineWidth: 2)
            if !it.displayName.isEmpty {
                drawText(&ctx, it.displayName, at: CGPoint(x: p.x, y: p.y + 13), size: 10, weight: .medium, color: Color(hex: 0x5C4C3D))
            }
        }

        // 房间标签
        for room in store.floorPlan?.safeRooms ?? [] {
            guard let poly = polys[room.id], poly.count >= 3 else { continue }
            let b = ItemGeometry.polyBBox(poly)
            let center = toScreen(CGPoint(x: b.midX, y: b.midY))
            let area = Double(ItemGeometry.area(poly)) / max(store.floorScale * store.floorScale, 1)
            drawText(&ctx, room.displayName, at: CGPoint(x: center.x, y: center.y - 7), size: 13, weight: .semibold, color: Color(hex: 0x5C4C3D))
            drawText(&ctx, String(format: "%.2f m²", area), at: CGPoint(x: center.x, y: center.y + 9), size: 11, weight: .regular, color: Color(hex: 0xA89A8A))
        }

        // 绘制矩形草稿
        if let dr = drawRectWorld {
            let sr = CGRect(x: dr.minX * scale + viewOffset.x, y: dr.minY * scale + viewOffset.y, width: dr.width * scale, height: dr.height * scale)
            let path = Path(sr)
            ctx.fill(path, with: .color(Color(hex: 0xB88C6E, opacity: 0.12)))
            ctx.stroke(path, with: .color(pal.brand), style: StrokeStyle(lineWidth: 2, dash: [6, 4]))
        }

        // 逐点多边形草稿
        if edit && store.tool == .drawPoly {
            if !polyPoints.isEmpty {
                var pts = polyPoints.map { toScreen($0) }
                if let h = polyHover { pts.append(toScreen(h)) }
                let p = screenPath(pts, close: false)
                ctx.stroke(p, with: .color(pal.brand), style: StrokeStyle(lineWidth: 2, lineJoin: .round, dash: [6, 4]))
                for pt in polyPoints.map({ toScreen($0) }) {
                    let r: CGFloat = 4
                    ctx.fill(Path(ellipseIn: CGRect(x: pt.x - r, y: pt.y - r, width: r * 2, height: r * 2)), with: .color(pal.brand))
                }
            }
        }

        // 裁剪预览
        if edit && store.tool == .cut {
            if let first = cutFirst {
                let a = toScreen(first.point)
                let b: CGPoint? = cutHover.map { toScreen($0.point) }
                let firstDot = CGRect(x: a.x - 6, y: a.y - 6, width: 12, height: 12)
                ctx.fill(Path(ellipseIn: firstDot), with: .color(pal.brand))
                if let b, let hover = cutHover {
                    let valid = {
                        guard let room = store.floorPlan?.safeRooms.first(where: { $0.id == first.roomId }) else { return false }
                        let poly = ItemGeometry.parse(room.geometry).map(ItemGeometry.toCG)
                        return ItemGeometry.cutPlanValid(poly, first.edgeIdx, first.point, hover.edgeIdx, hover.point)
                    }()
                    var line = Path(); line.move(to: a); line.addLine(to: b)
                    ctx.stroke(line, with: .color(valid ? pal.green : pal.danger), style: StrokeStyle(lineWidth: 2.5, dash: [6, 4]))
                    ctx.fill(Path(ellipseIn: CGRect(x: b.x - 5, y: b.y - 5, width: 10, height: 10)), with: .color(valid ? pal.green : pal.danger))
                }
            }
            if let hover = cutHover {
                let p = toScreen(hover.point)
                let r: CGFloat = 5
                let rect = CGRect(x: p.x - r, y: p.y - r, width: r * 2, height: r * 2)
                ctx.fill(Path(ellipseIn: rect), with: .color(.white))
                ctx.stroke(Path(ellipseIn: rect), with: .color(pal.danger), lineWidth: 2)
            }
        }

        // 粘合高亮
        if edit && store.tool == .glue {
            if let gid = glueFirstRoom, let poly = polys[gid], poly.count >= 3 {
                let p = screenPath(poly.map { toScreen($0) })
                ctx.stroke(p, with: .color(pal.leaf), lineWidth: 4)
            }
            if let hid = glueHoverRoom, hid != glueFirstRoom, let poly = polys[hid], poly.count >= 3 {
                let p = screenPath(poly.map { toScreen($0) })
                ctx.fill(p, with: .color(pal.leaf.opacity(0.12)))
                ctx.stroke(p, with: .color(pal.leaf.opacity(0.8)), style: StrokeStyle(lineWidth: 2, dash: [6, 4]))
            }
        }

        // 标定 / 尺子线
        if edit && (store.tool == .calibrate || store.tool == .ruler) {
            let isRuler = store.tool == .ruler
            let first = isRuler ? rulerFirst : measureFirst
            let hover = isRuler ? rulerHover : measureHover
            if let first {
                let a = toScreen(first)
                let r: CGFloat = 5
                let rect = CGRect(x: a.x - r, y: a.y - r, width: r * 2, height: r * 2)
                ctx.fill(Path(ellipseIn: rect), with: .color(pal.brand))
                if let hover {
                    let b = toScreen(hover)
                    var path = Path(); path.move(to: a); path.addLine(to: b)
                    ctx.stroke(path, with: .color(pal.brand), style: StrokeStyle(lineWidth: 2, dash: [5, 4]))
                    let meters = hypot(hover.x - first.x, hover.y - first.y) / max(CGFloat(store.floorScale), 1)
                    drawText(&ctx, String(format: "%.2f m", meters), at: CGPoint(x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 - 10), size: 11, weight: .semibold, color: pal.brand)
                }
            }
        }

        // 已保存的尺子
        for r in store.currentRulers {
            let a = toScreen(ItemGeometry.toCG(r.a)), b = toScreen(ItemGeometry.toCG(r.b))
            var path = Path(); path.move(to: a); path.addLine(to: b)
            ctx.stroke(path, with: .color(Color(hex: 0x6B9B6B)), style: StrokeStyle(lineWidth: 1.6, dash: [5, 4]))
            for pt in [a, b] {
                ctx.fill(Path(ellipseIn: CGRect(x: pt.x - 3, y: pt.y - 3, width: 6, height: 6)), with: .color(Color(hex: 0x6B9B6B)))
            }
            let meters = hypot(CGFloat(r.b.x - r.a.x), CGFloat(r.b.y - r.a.y)) / max(CGFloat(store.floorScale), 1)
            drawText(&ctx, String(format: "%.2f m", meters), at: CGPoint(x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 - 8), size: 10, weight: .medium, color: Color(hex: 0x4A6E4A))
        }
    }

    private func drawText(_ ctx: inout GraphicsContext, _ text: String, at point: CGPoint, size: CGFloat, weight: Font.Weight, color: Color) {
        let t = Text(text).font(.system(size: size, weight: weight)).foregroundColor(color)
        ctx.draw(t, at: point, anchor: .center)
    }

    private func screenPath(_ pts: [CGPoint], close: Bool = true) -> Path {
        var p = Path()
        guard let first = pts.first else { return p }
        p.move(to: first)
        for pt in pts.dropFirst() { p.addLine(to: pt) }
        if close { p.closeSubpath() }
        return p
    }

    private func jitteredPolygon(_ pts: [CGPoint], seed: Double, amp: CGFloat) -> [CGPoint] {
        guard pts.count >= 3 else { return pts }
        var out: [CGPoint] = []
        for (i, pt) in pts.enumerated() {
            let a = seed * 0.37 + Double(i) * 1.73
            let dx = CGFloat(sin(a) * 1.0 + cos(a * 2.3) * 0.6) * amp
            let dy = CGFloat(cos(a * 1.3) * 1.0 + sin(a * 2.7) * 0.6) * amp
            out.append(CGPoint(x: pt.x + dx, y: pt.y + dy))
        }
        return out
    }

    // MARK: - 缩略图与缩放入口

    @ViewBuilder
    private func minimap(size: CGSize) -> some View {
        if let bounds = contentBounds(),
           let layout = ItemMinimapLayout(bounds: bounds, viewport: size, editing: store.editMode) {
            let origin = layout.origin(minimapOrigin, folded: minimapFolded)
            let proposed = CGPoint(x: origin.x + minimapDrag.width, y: origin.y + minimapDrag.height)
            let position = layout.origin(proposed, folded: minimapFolded)
            let panel = layout.panelSize(folded: minimapFolded)
            VStack(spacing: 0) {
                Image(systemName: "ellipsis")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: panel.width, height: ItemMinimapLayout.buttonSize)
                    .background(Color(hex: 0xB88C6E, opacity: 0.12))
                    .contentShape(Rectangle())
                    .gesture(minimapHandle(layout, origin: origin))
                    .accessibilityElement()
                    .accessibilityAddTraits(.isButton)
                    .accessibilityLabel(minimapFolded ? "展开小地图" : "收起小地图")
                    .accessibilityHint("拖动可移动小地图")
                    .accessibilityAction { minimapFolded.toggle() }
                    .accessibilityIdentifier("item.minimap.toggle")
                if !minimapFolded {
                    minimapDrawing(layout)
                }
            }
            .background(palette.card.opacity(0.96))
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(palette.border, lineWidth: 1))
            .shadow(color: .black.opacity(0.1), radius: 5, y: 2)
            .offset(x: position.x, y: position.y)
        }
    }

    private func minimapHandle(_ layout: ItemMinimapLayout, origin: CGPoint) -> some Gesture {
        DragGesture(minimumDistance: 5, coordinateSpace: .global)
            .updating($minimapDrag) { value, state, _ in state = value.translation }
            .onEnded { value in
                let moved = CGPoint(x: origin.x + value.translation.width, y: origin.y + value.translation.height)
                minimapOrigin = layout.origin(moved, folded: minimapFolded)
            }
            .exclusively(before: TapGesture().onEnded { minimapFolded.toggle() })
    }

    private func minimapDrawing(_ layout: ItemMinimapLayout) -> some View {
        let viewport = layout.rect(viewportWorldRect(size: layout.viewport))
        return Canvas { ctx, size in
            for (_, poly) in baseRoomPolys where poly.count >= 3 {
                let p = screenPath(poly.map { layout.point($0) })
                ctx.fill(p, with: .color(Color(hex: 0xB88C6E, opacity: 0.15)))
                ctx.stroke(p, with: .color(Color(hex: 0x8B7355, opacity: 0.5)), lineWidth: 1)
            }
            for (_, rect) in furnitureRects {
                let p = Path(layout.rect(rect))
                ctx.fill(p, with: .color(Color(hex: 0xB04A3A, opacity: 0.2)))
                ctx.stroke(p, with: .color(Color(hex: 0xB04A3A, opacity: 0.5)), lineWidth: 0.8)
            }
            for item in store.visibleFloorItems {
                guard let anchor = anchor(for: item) else { continue }
                let p = layout.point(anchor)
                let dot = Path(ellipseIn: CGRect(x: p.x - 3, y: p.y - 3, width: 6, height: 6))
                ctx.fill(dot, with: .color(Color(hex: 0xE0A030)))
                ctx.stroke(dot, with: .color(.white), lineWidth: 1)
            }
            let visible = viewport.intersection(CGRect(origin: .zero, size: size).insetBy(dx: 1, dy: 1))
            if !visible.isNull {
                ctx.fill(Path(visible), with: .color(palette.brand.opacity(0.08)))
                ctx.stroke(Path(visible), with: .color(palette.brand), lineWidth: 2)
            }
        }
        .frame(width: layout.mapSize.width, height: layout.mapSize.height)
        .clipped()
        .contentShape(Rectangle())
        .gesture(
            DragGesture(minimumDistance: 0, coordinateSpace: .local)
                .onChanged { value in
                    viewOffset = layout.centeredOffset(at: value.location, viewScale: viewScale)
                }
        )
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("点按或拖动小地图定位")
        .accessibilityIdentifier("item.minimap.map")
    }

    private func zoomControls(size: CGSize) -> some View {
        HStack(spacing: 0) {
            canvasIconButton("minus.magnifyingglass", "缩小户型图") {
                zoomBy(0.82, size: size)
            }
            canvasIconButton("plus.magnifyingglass", "放大户型图") {
                zoomBy(1.22, size: size)
            }
            canvasIconButton("arrow.up.left.and.arrow.down.right", "显示完整户型") {
                fitToContent(in: size)
            }
            .accessibilityValue(String(format: "%.1f%%", viewScale * 100))
            if store.editMode {
                canvasIconButton("arrow.uturn.backward", "撤销编辑") {
                    Task { await store.undo() }
                }
            }
        }
        .padding(2)
        .background(palette.card.opacity(0.92), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    private func canvasIconButton(_ icon: String, _ label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon)
                .font(.system(size: 13, weight: .medium))
                .foregroundStyle(palette.text)
                .frame(width: ItemMinimapLayout.buttonSize, height: ItemMinimapLayout.buttonSize)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }

    private func zoomBy(_ factor: CGFloat, size: CGSize) {
        let newScale = max(0.08, min(12, viewScale * factor))
        let center = CGPoint(x: size.width / 2, y: size.height / 2)
        let world = ItemGeometry.world(center, scale: viewScale, offset: viewOffset)
        withAnimation(.easeInOut(duration: 0.18)) {
            viewScale = newScale
            viewOffset = CGPoint(x: center.x - world.x * newScale, y: center.y - world.y * newScale)
        }
    }
}
