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
    case none, trace
    case pan(startOffset: CGPoint)
    case roomMove(roomId: Int64, startWorld: CGPoint, motion: ItemRoomMove)
    case vertex(roomId: Int64, index: Int, startWorld: CGPoint, originals: RoomOutlines)
    case wall(roomId: Int64, index: Int, startWorld: CGPoint, originals: RoomOutlines)
    case furniture(id: Int64, startWorld: CGPoint, original: CGRect, roomId: Int64?, mode: ItemCanvasResizeMode)
    case image(startWorld: CGPoint, original: ItemImgTransform)
    case imageScale(corner: Int, startRect: CGRect, original: ItemImgTransform)
    case drawRect(startWorld: CGPoint)
}

/// 户型图画布:视图(房间面积/家具/物品高亮)与编辑(绘制/拖拽/裁剪/粘合/标定/尺子/底图调整)。
struct ItemFloorPlanCanvas: View {
    @Environment(AppEnvironment.self) private var env
    let store: ItemStore
    var onOpenScene: () -> Void = {}
    var onCreateRoomGeometry: ([CGPoint]) -> Void
    var onEditFurnitureItems: (Int64, Set<Int64>) -> Void
    var onToast: (String) -> Void = { _ in }

    @State private var finishes: [Int64: ItemRoomFinish] = [:]
    @State private var viewScale: CGFloat = 1
    @State private var viewOffset: CGPoint = .zero
    @State private var minimapOrigin: CGPoint?
    @State private var minimapFolded = false
    @GestureState private var minimapDrag: CGSize = .zero
    @State private var dragMode: ItemCanvasDrag = .none
    @State private var precisionPoint: CGPoint?
    @State private var panMoved = false
    @State private var dragPolys: [Int64: [CGPoint]] = [:]
    @State private var dragFurnId: Int64?
    @State private var dragFurnRect: CGRect?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var dragImg: ItemImgTransform?
    @State private var drawRectWorld: CGRect?
    private var polyPoints: [CGPoint] { store.sketch.points }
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
    @State private var pulse = false
    @State private var touchOptions: ItemTouchRequest?
    @State private var pendingTap: (() -> Void)?
    @State private var magStart: (scale: CGFloat, offset: CGPoint)?

    private var palette: ThemePalette { env.theme.palette }

    @Environment(\.colorScheme) private var colorScheme
    private var darkPaper: Bool { colorScheme == .dark && (!store.layers.background || store.floorImage == nil) }
    private var sketchStyle: Bool { store.layers.style == 1 }
    private var naturalStyle: Bool { store.layers.style == 0 || (store.editMode && store.layers.style == 2) }
    private var naturalFloor: Bool { naturalStyle && (!store.layers.background || store.floorImage == nil) }
    private var canvasBackground: Color {
        if darkPaper { return naturalStyle ? Color(hex: 0x282F2C) : palette.background }
        return sketchStyle ? Color(hex: 0xF4F6F6) : Color(hex: 0xF6F5F0)
    }

    // 同层新增房间或家具后保留手动缩放，只在切换楼层或底图就绪时重新适配。
    private var fitKey: String {
        "\(store.currentHouseId ?? 0)|\(store.currentFloor)|\(store.fitToken)|\(store.floorImage != nil)"
    }

    var body: some View {
        GeometryReader { geo in
            ZStack(alignment: .topLeading) {
                Canvas { context, size in
                    drawCanvas(&context, size: size)
                    if store.editMode, let point = precisionPoint {
                        drawLoupe(&context, point, size: size)
                    }
                }
                .contentShape(Rectangle())
                ItemPlanTouch(
                    changed: { handleDragChanged($0,size: geo.size) },
                    ended: { handleDragEnded($0,size: geo.size) },
                    cancel: cancelPointer,
                    pinch: { start, center, factor in magnify(start,center,factor: factor) },
                    finishPinch: { magStart = nil; rememberView(geo.size) }
                )

                VStack(alignment: .leading, spacing: 6) {
                    zoomControls(size: geo.size)
                    if !store.outlines.isEmpty && (!store.editMode || store.tool == .select) {
                        ItemPlanLayerMenu(store: store,onOpenScene: onOpenScene)
                    }
                }.padding(10)
                if store.layers.overview { minimap(size: geo.size) }
            }
            .clipped()
            .task(id: store.focusedItemId) {
                pulse = false
                guard !reduceMotion, store.focusedItemId != nil else { return }
                withAnimation(.easeOut(duration: 0.3)) { pulse = true }
                try? await Task.sleep(nanoseconds: 360_000_000)
                guard !Task.isCancelled else { return }
                withAnimation(.easeInOut(duration: 0.42)) { pulse = false }
            }
            // 首帧直接用 GeometryReader 的尺寸，不回读本次回调中刚写入的 @State。
            .sheet(item: $touchOptions, onDismiss: {
                let action = pendingTap
                pendingTap = nil
                if store.floorReady && !store.writing && !store.refreshing { action?() }
            }) { request in
                ItemTouchPicker(request: request) { option in pendingTap = option.apply }
            }
            .onChange(of: store.floorPlan?.safeRooms.map { "\($0.id)|\($0.design ?? "")" },initial: true) { _,_ in
                var next = [Int64:ItemRoomFinish]()
                for room in store.floorPlan?.safeRooms ?? [] { next[room.id] = room.finish }
                finishes = next
            }
            .onChange(of: store.viewKey) { _,_ in cancelPointer(); touchOptions = nil; pendingTap = nil }
            .onChange(of: store.floorPlan?.planVersion) { _,_ in touchOptions = nil; pendingTap = nil }
            .onChange(of: geo.size, initial: true) { _, size in
                restoreViewport(in: size)
            }
            .onChange(of: store.tool) { _, _ in cancelPointer(); clearDrafts() }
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
                    store.clearDraft()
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
        guard store.imageVisible, let img = store.floorImage, img.size.width > 0, img.size.height > 0 else { return nil }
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
        guard store.layers.furniture || store.editMode || store.searched || store.focusedItemId != nil else { return out }
        for f in store.floorPlan?.safeFurnitures ?? [] {
            if f.id == dragFurnId, let rect = dragFurnRect {
                out[f.id] = rect
                continue
            }
            guard let x = f.x, let y = f.y, let w = f.w, let h = f.h else { continue }
            var box = CGRect(x: x,y: y,width: w,height: h)
            if case .roomMove(let rid,_,let motion) = dragMode, rid == f.roomId,
               let a = motion.original.first, let b = dragPolys[rid]?.first {
                box = box.offsetBy(dx: b.x-a.x,dy: b.y-a.y)
            }
            out[f.id] = box
        }
        return out
    }

    private func itemAnchor(_ id: Int64) -> CGPoint? {
        guard let it = store.floorPlan?.safeItems.first(where: { $0.id == id }) else { return nil }
        return anchor(for: it)
    }

    private func anchor(for item: ItemFloorItem) -> CGPoint? {
        ItemGeometry.anchor(item,rooms: baseRoomPolys,furniture: store.floorPlan?.safeFurnitures ?? [],
                            boxes: furnitureRects)?.point
    }

    private var pinGroups: [[ItemMapPin]] {
        guard !store.editMode else { return [] }
        let polys = baseRoomPolys, rects = furnitureRects
        let cabinets = store.floorPlan?.safeFurnitures ?? []
        let pins = store.visibleFloorItems.compactMap { item -> ItemMapPin? in
            guard let hit = ItemGeometry.anchor(item,rooms: polys,furniture: cabinets,boxes: rects),
                  hit.level == "point" else { return nil }
            return ItemMapPin(item: item.id, furniture: item.furnitureId, point: hit.point, title: item.displayName)
        }
        return ItemGeometry.pinGroups(pins,radius: 26 / max(viewScale, 0.01))
    }

    private func rememberView(_ size: CGSize) {
        guard size.width > 0, size.height > 0 else { return }
        store.viewportByFloor[store.viewKey] = ItemViewport(
            scale: viewScale,offset: viewOffset,size: size,bounds: contentBounds()
        )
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
        } else if let saved = store.viewportByFloor[store.viewKey], saved.matches(size,bounds: contentBounds()) {
            viewScale = saved.scale
            viewOffset = saved.offset
        } else {
            fitToContent(in: size)
        }
    }

    private func fitToContent(in viewSize: CGSize) {
        guard viewSize.width > 0, viewSize.height > 0 else { return }
        guard let bounds = contentBounds(), bounds.width > 1, bounds.height > 1 else {
            withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.2)) {
                viewScale = 1
                viewOffset = .zero
            }
            return
        }
        let fitted = ItemGeometry.fitTransform(content: bounds, viewSize: viewSize)
        withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.22)) {
            viewScale = fitted.scale
            viewOffset = fitted.offset
        }
    }

    private func focusItem(_ id: Int64, in viewSize: CGSize) {
        guard let anchor = itemAnchor(id), viewSize.width > 0 else { return }
        let hit = store.floorPlan?.safeItems.first { $0.id == id }
        let roomId = hit?.roomId ?? store.floorPlan?.safeFurnitures.first { $0.id == hit?.furnitureId }?.roomId
        let box = ItemGeometry.polyBBox(baseRoomPolys[roomId ?? 0] ?? [])
        let targetScale = box.width > 0 && box.height > 0 ?
            min(3,max(0.08,min(viewSize.width / box.width,viewSize.height / box.height)*0.82)) : viewScale
        withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.28)) {
            viewScale = targetScale
            viewOffset = CGPoint(
                x: viewSize.width / 2 - anchor.x * targetScale,
                y: viewSize.height / 2 - anchor.y * targetScale
            )
        }
    }

    // MARK: - 手势

    private func handleDragChanged(_ value: ItemPlanPointer, size: CGSize) {
        guard !store.writing, !store.refreshing, magStart == nil else { return }
        let startWorld = toWorld(value.startLocation, size: size)
        let curWorld = toWorld(value.location, size: size)
        if case .none = dragMode {
            panMoved = false
            beginDrag(at: startWorld, startLocation: value.startLocation, size: size)
        }
        switch dragMode {
        case .none:
            break
        case .trace:
            let p = snapped(curWorld, previous: store.tool == .drawPoly ? polyPoints.last : nil)
            precisionPoint = p
            switch store.tool {
            case .drawPoly: polyHover = p
            case .calibrate: measureHover = p
            case .ruler: rulerHover = p
            default: break
            }
        case .pan(let startOffset):
            if hypot(value.translation.width, value.translation.height) > 4 { panMoved = true }
            viewOffset = CGPoint(x: startOffset.x + value.translation.width, y: startOffset.y + value.translation.height)
            if store.editMode {
                switch store.tool {
                case .cut: cutHover = detectBoundary(at: curWorld, cutId: cutFirst?.roomId)
                case .glue: glueHoverRoom = hitTestRoomBody(at: curWorld)
                default: break
                }
            }
        case .roomMove(let roomId, let start, let motion):
            panMoved = true
            let raw = CGPoint(x: curWorld.x - start.x, y: curWorld.y - start.y)
            let radius = store.sketch.snap ? 12 / max(viewScale, 0.01) : 0
            let delta = motion.offset(raw, radius: radius)
            let movingSet = motion.original.map { CGPoint(x: $0.x + delta.x, y: $0.y + delta.y) }
            dragPolys = [roomId:movingSet]
        case .vertex(let id,let i,let start,let originals):
            guard let p = originals[id], p.indices.contains(i) else { return }
            panMoved = true
            let raw = CGPoint(x: p[i].x+curWorld.x-start.x,y: p[i].y+curWorld.y-start.y)
            let next = ItemGeometry.moveCorner(p,index: i,to: raw,rightAngle: true)
            precisionPoint = next[i]
            dragPolys = ItemGeometry.edit(originals,id: id,after: next,dragging: true).changes
        case .wall(let id,let i,let start,let originals):
            guard var p = originals[id], p.indices.contains(i) else { return }
            panMoved = true
            let j = (i+1)%p.count
            let dx = p[j].x-p[i].x, dy = p[j].y-p[i].y
            let factor = ((curWorld.y-start.y)*dx-(curWorld.x-start.x)*dy)/max(0.0001,dx*dx+dy*dy)
            for k in [i,j] { p[k].x -= dy*factor; p[k].y += dx*factor }
            precisionPoint = ItemGeometry.nearestOnSegment(curWorld, p[i], p[j]).point
            dragPolys = ItemGeometry.edit(originals,id: id,after: p,dragging: true).changes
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
            let p = snapped(curWorld)
            precisionPoint = p
            drawRectWorld = normalizedRect(start, p)
        }
    }

    private func handleDragEnded(_ value: ItemPlanPointer, size: CGSize) {
        guard !store.writing, !store.refreshing, magStart == nil else { cancelPointer(); return }
        let startWorld = toWorld(value.startLocation, size: size)
        let curWorld = toWorld(value.location, size: size)
        precisionPoint = nil
        let moved = panMoved || hypot(value.translation.width, value.translation.height) > 5
        if !moved {
            // 轻点:先清掉拖拽建立但尚未提交的临时状态,再按点击处理
            dragPolys = [:]
            dragFurnId = nil
            dragFurnRect = nil
            dragImg = nil
            drawRectWorld = nil
            dragMode = .none
            panMoved = false
            handleTap(at: value.location, world: startWorld, size: size)
            return
        }
        switch dragMode {
        case .none: break
        case .trace:
            handleTap(at: value.location, world: curWorld, size: size)
        case .pan: rememberView(size)
        case .roomMove(let id,_,_), .vertex(let id,_,_,_), .wall(let id,_,_,_):
            let moving: Bool
            if case .roomMove = dragMode { moving = true } else { moving = false }
            let shape = dragPolys[id]
            dragPolys = [:]
            if let shape { Task { await store.adjustRoom(id,shape: shape,moving: moving) } }
        case .furniture(let id, _, let original, _, _):
            let rect = dragFurnRect ?? original
            dragFurnRect = nil
            dragFurnId = nil
            let valid = store.outlines.filter { ItemGeometry.fits(rect,$0.value) }.keys.sorted()
            guard let f = store.floorPlan?.safeFurnitures.first(where: { $0.id == id }),
                  !valid.isEmpty, !store.lockedFurniture.contains(id) else {
                store.showToast("家具需完整放在目标房间内",style: .warning)
                cancelPointer()
                return
            }
            store.placement = ItemPlacement(furniture: f,name: f.displayName,type: f.type ?? "柜子",room: valid.count == 1 ? valid[0] : 0,
                                            box: rect,versions: store.versions,candidates: valid)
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
            drawRectWorld = nil
            submitRectangle(start,snapped(curWorld))
        }
        dragMode = .none
        panMoved = false
    }

    private func cancelPointer() {
        if case .pan(let offset) = dragMode { viewOffset = offset }
        precisionPoint = nil
        measureHover = nil
        rulerHover = nil
        dragPolys = [:]
        dragFurnId = nil
        dragFurnRect = nil
        dragImg = nil
        drawRectWorld = nil
        dragMode = .none
        panMoved = false
        polyHover = nil
    }

    private func magnify(_ start: CGPoint,_ center: CGPoint,factor: CGFloat) {
        if magStart == nil { magStart = (viewScale,viewOffset) }
        guard let base = magStart else { return }
        let scale = max(0.08,min(12,base.scale*factor))
        let world = ItemGeometry.world(start,scale: base.scale,offset: base.offset)
        viewScale = scale
        viewOffset = CGPoint(x: center.x-world.x*scale,y: center.y-world.y*scale)
    }

    private func chooseBoundary(_ origin: CGPoint, drawing: ((CGPoint) -> Void)? = nil) -> Bool {
        if drawing != nil && !store.sketch.snap { return false }
        let radius = 18 / max(0.01,viewScale)
        let targets = ItemGeometry.nearTargets(origin,rooms: baseRoomPolys,radius: radius,selecting: drawing == nil)
        guard targets.count > 1 else { return false }
        let rooms = store.floorPlan?.safeRooms ?? []
        var choices = targets.map { t in
            let name = rooms.first { $0.id == t.room }?.displayName ?? "房间"
            let kind = t.vertex ? "拐角" : "墙边"
            return ItemTouchOption(label: "\(name) · \(kind) \(t.index+1)",point: t.point) {
                if let drawing { drawing(t.point); return }
                store.selectedRoomId = t.room
                store.selectedFurnitureId = nil
                store.inspect = ItemInspection(room: t.room,edge: t.vertex ? nil : t.index,vertex: t.vertex ? t.index : nil)
            }
        }
        if let drawing {
            choices.append(ItemTouchOption(label: "保留点按位置，不吸附") { drawing(origin) })
        }
        touchOptions = ItemTouchRequest(title: drawing == nil ? "选择要编辑的墙边或拐角" : "选择吸附点",
            options: choices,center: origin,radius: radius,paths: Array(baseRoomPolys.values))
        return true
    }

    private func selectRoom(_ id: Int64) {
        store.selectedRoomId = id
        store.selectedFurnitureId = nil
        store.sidebarTab = .rooms
        store.inspect = ItemInspection(room: id)
    }

    private func chooseRoom(_ origin: CGPoint) -> Bool {
        let options = ItemGeometry.placementRooms(origin,in: baseRoomPolys)
        guard options.count > 1 else { return false }
        let choices = (store.floorPlan?.safeRooms ?? []).filter { options.contains($0.id) }.map { room in
            ItemTouchOption(label: "\(room.floorValue)F · \(room.displayName) · #\(room.id)") { selectRoom(room.id) }
        }
        touchOptions = ItemTouchRequest(title: "选择房间",options: choices)
        return true
    }

    private var drawingOrder: [ItemFurniture] {
        let furniture = store.floorPlan?.safeFurnitures ?? []
        return furniture.filter { $0.type == "地毯" } + furniture.filter { $0.type != "地毯" }
    }

    private func cabinetsAt(_ point: CGPoint) -> [ItemFurniture] {
        let boxes = furnitureRects
        return drawingOrder.reversed().filter { boxes[$0.id]?.contains(point) == true }
    }

    private func chooseCabinet(_ origin: CGPoint) -> Bool {
        let hits = cabinetsAt(origin)
        guard hits.count > 1 else { return false }
        let choices = hits.map { f in
            let title = store.floorPlan?.safeRooms.first { $0.id == f.roomId }?.displayName
            let parts = [f.displayName,title,f.note,"#\(f.id)"].compactMap { $0 }.filter { !$0.isEmpty }
            return ItemTouchOption(label: parts.joined(separator: " · ")) {
                store.selectedFurnitureId = f.id
                store.selectedRoomId = nil
                if store.editMode { store.editFurnitureOnMap(f) }
                else { onEditFurnitureItems(f.id,[]) }
            }
        }
        touchOptions = ItemTouchRequest(title: "选择家具",options: choices)
        return true
    }

    private func snapped(_ point: CGPoint, previous: CGPoint? = nil) -> CGPoint {
        guard store.sketch.snap else { return point }
        let threshold = 18 / max(0.01,viewScale)
        let shapes = store.outlines.values
        func dist(_ p: CGPoint) -> CGFloat { hypot(point.x-p.x,point.y-p.y) }
        if let nearest = shapes.flatMap({ $0 }).min(by: { dist($0) < dist($1) }), dist(nearest) <= threshold {
            return nearest
        }
        var best = point
        var distance = threshold
        for p in shapes {
            for i in p.indices {
                let v = ItemGeometry.nearestOnSegment(point,p[i],p[(i+1)%p.count])
                if v.dist < distance { best = v.point; distance = v.dist }
            }
        }
        if distance < threshold { return best }
        if let previous {
            if abs(point.x-previous.x) < threshold { return CGPoint(x: previous.x,y: point.y) }
            if abs(point.y-previous.y) < threshold { return CGPoint(x: point.x,y: previous.y) }
        }
        return point
    }

    private func submitRectangle(_ start: CGPoint,_ end: CGPoint) {
        let rect = normalizedRect(start,end)
        guard rect.width > 8,rect.height > 8 else {
            store.showToast("边长过短，请重新选择对角",style: .warning)
            return
        }
        store.sketch.first = start
        onCreateRoomGeometry(ItemGeometry.corners(rect))
    }

    private func normalizedRect(_ a: CGPoint, _ b: CGPoint) -> CGRect {
        CGRect(x: min(a.x, b.x), y: min(a.y, b.y), width: abs(b.x - a.x), height: abs(b.y - a.y))
    }

    private func beginDrag(at world: CGPoint, startLocation: CGPoint, size: CGSize) {
        if store.pendingPresetType != nil || store.pendingLibraryFurnitureId != nil || store.template != nil {
            dragMode = .pan(startOffset: viewOffset)
            return
        }
        if store.editMode {
            switch store.tool {
            case .drawPoly, .calibrate, .ruler:
                dragMode = .trace
                return
            case .drawRect:
                dragMode = .drawRect(startWorld: store.sketch.first ?? snapped(world))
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
                    case .roomVertex(let id, let i):
                        dragMode = .vertex(roomId: id, index: i, startWorld: world, originals: baseRoomPolys)
                        return
                    case .furniture(let id):
                        if cabinetsAt(world).count > 1 && store.selectedFurnitureId != id {
                            dragMode = .pan(startOffset: viewOffset)
                            return
                        }
                        guard !store.lockedFurniture.contains(id), let f = store.floorPlan?.safeFurnitures.first(where: { $0.id == id }), let rect = furnitureRects[id] else { break }
                        store.sidebarTab = .furnitures
                        store.selectedFurnitureId = id
                        store.selectedRoomId = nil
                        dragFurnId = id
                        dragFurnRect = rect
                        dragMode = .furniture(id: id, startWorld: world, original: rect, roomId: f.roomId, mode: .move)
                        return
                    case .furnCorner(let id, let corner):
                        guard !store.lockedFurniture.contains(id), let f = store.floorPlan?.safeFurnitures.first(where: { $0.id == id }), let rect = furnitureRects[id] else { break }
                        dragFurnId = id
                        dragFurnRect = rect
                        dragMode = .furniture(id: id, startWorld: world, original: rect, roomId: f.roomId, mode: .resize(corner))
                        return
                    case .item: break
                    case .room(let id):
                        if ItemGeometry.placementRooms(world,in: baseRoomPolys).count > 1 && store.selectedRoomId != id {
                            dragMode = .pan(startOffset: viewOffset)
                            return
                        }
                        store.selectedRoomId = id
                        store.selectedFurnitureId = nil
                        store.sidebarTab = .rooms
                        dragMode = .roomMove(roomId: id, startWorld: world, motion: ItemRoomMove(id: id, rooms: baseRoomPolys))
                        return
                    case .roomEdge(let id, let i):
                        dragMode = .wall(roomId: id, index: i, startWorld: world, originals: baseRoomPolys)
                        return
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
        if let problem = ItemGeometry.badWall(polyPoints) {
            store.sketch.invalid = problem
            store.showToast(polyPoints.count < 3 ? "至少需要三个点" : "请检查高亮墙边，可先退一点",style: .warning)
            return
        }
        polyHover = nil
        onCreateRoomGeometry(polyPoints)
    }

    // MARK: - 点击命中与工具

    private func handleTap(at location: CGPoint, world: CGPoint, size: CGSize) {
        if store.editMode {
            if let template = store.template {
                let p = snapped(world)
                onCreateRoomGeometry(template.map { CGPoint(x: p.x+$0.x,y: p.y+$0.y) })
                return
            }
            if store.pendingPresetType != nil || store.pendingLibraryFurnitureId != nil {
                if store.tool == .select { store.placePending(at: world) }
                return
            }
            switch store.tool {
            case .drawRect:
                let mark: (CGPoint) -> Void = { point in
                    if let p = store.sketch.first { submitRectangle(p,point) }
                    else { store.sketch.first = point }
                }
                if !chooseBoundary(world,drawing: mark) { mark(snapped(world)) }
                return
            case .drawPoly:
                if polyPoints.count >= 3, let first = polyPoints.first,
                   hypot(world.x-first.x,world.y-first.y) < 18 / max(viewScale, 0.01) {
                    finishPoly()
                    return
                }
                if !chooseBoundary(world,drawing: { store.sketch.add($0) }) {
                    store.sketch.add(snapped(world,previous: polyPoints.last))
                }
                polyHover = nil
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
                let end = snapped(world)
                if let first = measureFirst {
                    let px = hypot(end.x - first.x, end.y - first.y)
                    measureFirst = nil
                    measureHover = nil
                    if px > 1 {
                        calibratePx = px
                        openPrompt(.calibrate(px))
                    }
                } else {
                    measureFirst = end
                    measureHover = nil
                }
                return
            case .ruler:
                if let first = rulerFirst {
                    let b = snapped(world)
                    guard hypot(b.x-first.x, b.y-first.y) > 1 else { return }
                    rulerFirst = nil
                    rulerHover = nil
                    let ruler = ItemRuler(id: UUID().uuidString, a: ItemGeometry.toItem(first), b: ItemGeometry.toItem(b))
                    let next = store.currentRulers + [ruler]
                    store.currentRulers = next
                    Task { await store.saveRulers(next) }
                } else {
                    rulerFirst = snapped(world)
                    rulerHover = nil
                }
                return
            case .select:
                if chooseCabinet(world) { return }
                if cabinetsAt(world).isEmpty {
                    if chooseBoundary(world) || chooseRoom(world) { return }
                    let radius = 18 / max(0.01,viewScale)
                    if let t = ItemGeometry.nearTargets(world,rooms: baseRoomPolys,radius: radius,selecting: true).first {
                        store.selectedRoomId = t.room
                        store.selectedFurnitureId = nil
                        store.inspect = ItemInspection(room:t.room,edge:t.vertex ? nil : t.index,vertex:t.vertex ? t.index : nil)
                        return
                    }
                }
                guard let hit = hitTest(at: world) else {
                    store.selectedRoomId = nil
                    store.selectedFurnitureId = nil
                    store.selectedFloorItemId = nil
                    return
                }
                switch hit {
                case .roomVertex(let id,let i):
                    store.inspect = ItemInspection(room: id,vertex: i)
                case .roomEdge(let id,let i):
                    store.inspect = ItemInspection(room: id,edge: i)
                case .furnCorner(let id, _), .furniture(let id):
                    store.selectedFurnitureId = id
                    store.selectedRoomId = nil
                    store.sidebarTab = .furnitures
                    if let f = store.floorPlan?.safeFurnitures.first(where: { $0.id == id }) {
                        store.editFurnitureOnMap(f)
                    }
                case .item(let id):
                    store.selectedFloorItemId = id
                case .room(let id):
                    if store.selectedRoomId == id { store.inspect = ItemInspection(room: id) }
                    store.selectedRoomId = id
                    store.selectedFurnitureId = nil
                    store.sidebarTab = .rooms
                }
                return
            case .image: return
            }
        } else {
            // 视图模式:可点选房间/家具/物品查看
            if let hit = hitTest(at: world) {
                switch hit {
                case .item(let id):
                    if let group = pinGroups.first(where: { $0.first?.item == id }), group.count > 1,
                       let cabinet = group.first?.furniture {
                        onEditFurnitureItems(cabinet,Set(group.map(\.item)))
                        return
                    }
                    store.selectedFloorItemId = id
                    store.focusedItemId = id
                    store.focusToken += 1
                case .furniture(let id):
                    if chooseCabinet(world) { return }
                    store.selectedFurnitureId = id
                    store.focusedItemId = nil
                    onEditFurnitureItems(id,[])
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
        let ids = ItemGeometry.placementRooms(world,in: polys)
        return ids.first { $0 == store.selectedRoomId } ?? ids.first
    }

    private func detectBoundary(at p: CGPoint, cutId: Int64?) -> ItemCanvasBoundary? {
        let polys = baseRoomPolys
        let th = 18 / max(viewScale, 0.01)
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
        let th = 18 / max(viewScale, 0.01)
        let designed = store.floorDesigned
        if store.editMode {
            if designed, let sid = store.selectedFurnitureId, !store.lockedFurniture.contains(sid), let rect = furnitureRects[sid] {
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
            for group in pinGroups {
                if let pin = group.first, hypot(pin.point.x - p.x, pin.point.y - p.y) < th { return .item(pin.item) }
            }
            let hits = cabinetsAt(p)
            if let f = hits.first(where: { $0.id == store.selectedFurnitureId }) ?? hits.first { return .furniture(f.id) }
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
            if let p = store.outlines[id] {
                let updated = ItemGeometry.resizeWall(p,idx,pixels: meters*store.floorScale,fixedEnd: false)
                Task { await store.adjustRoom(id,shape: updated) }
            }
        case .calibrate(let px):
            guard let meters = Double(text), meters > 0 else { return }
            Task { await store.calibrate(pxDist: px, meters: meters) }
        }
    }

    // MARK: - 绘制

    private func drawLoupe(_ ctx: inout GraphicsContext, _ point: CGPoint, size: CGSize) {
        let p = toScreen(point)
        let r = min(45, min(size.width, size.height) / 4)
        guard r >= 25 else { return }
        let above = p.y > r * 2 + 40
        let cx = min(size.width-r-4, max(r+4, p.x))
        let cy = min(size.height-r-4, max(r+4, p.y + (above ? -1 : 1) * (r+36)))
        let rim = Path(ellipseIn: CGRect(x: cx-r, y: cy-r, width: 2*r, height: 2*r))
        ctx.fill(rim, with: .color(canvasBackground))
        var local = ctx
        local.clip(to: rim)
        local.translateBy(x: cx, y: cy)
        local.scaleBy(x: 2.2, y: 2.2)
        local.translateBy(x: -p.x, y: -p.y)
        drawCanvas(&local, size: size)
        ctx.stroke(rim, with: .color(palette.brand), lineWidth: 2)
        var cross = Path()
        cross.move(to: CGPoint(x: cx-10, y: cy))
        cross.addLine(to: CGPoint(x: cx+10, y: cy))
        cross.move(to: CGPoint(x: cx, y: cy-10))
        cross.addLine(to: CGPoint(x: cx, y: cy+10))
        ctx.stroke(cross, with: .color(palette.card), lineWidth: 4)
        ctx.stroke(cross, with: .color(palette.brand), lineWidth: 2)
        let start: CGPoint?
        switch dragMode {
        case .drawRect(let a): start = a
        case .trace: start = store.tool == .drawPoly ? polyPoints.last : (store.tool == .ruler ? rulerFirst : measureFirst)
        default: start = nil
        }
        guard let start else { return }
        let scale = max(CGFloat(store.floorScale), 1)
        let dx = abs(start.x - point.x) / scale, dy = abs(start.y - point.y) / scale
        let label = store.tool == .drawRect
            ? String(format: "%.2f × %.2f m", dx, dy)
            : String(format: "%.2f m", hypot(dx, dy))
        let mid = CGPoint(x: min(size.width-57, max(57, cx)), y: cy + (above ? r+14 : -r-14))
        ctx.fill(Path(roundedRect: CGRect(x: mid.x-55, y: mid.y-10, width: 110, height: 20), cornerRadius: 8),
                 with: .color(palette.card))
        drawText(&ctx, label, at: mid, size: 11, weight: .semibold, color: palette.brand)
    }

    private func drawSpacing(_ ctx: inout GraphicsContext, size: CGSize) {
        guard case .roomMove(let id, _, let motion) = dragMode,
              let original = motion.original.first, let current = dragPolys[id]?.first else { return }
        let delta = CGPoint(x: current.x-original.x,y: current.y-original.y)
        let ink = darkPaper ? Color(hex: 0xFFD398) : Color(hex: 0xA8581A)
        let gaps = motion.gaps(delta)
        if delta != .zero {
            let path = screenPath(motion.original.map { toScreen($0) })
            ctx.stroke(path, with: .color(ink), style: StrokeStyle(lineWidth: 1.5, dash: [5,4]))
        }
        for gap in gaps {
            let p = screenPath(gap.band.map { toScreen($0) })
            ctx.fill(p, with: .color(ink.opacity(0.25)))
            ctx.stroke(p, with: .color(ink), lineWidth: 1.25)
        }
        let hint: String
        if let gap = gaps.first {
            let room = store.floorPlan?.safeRooms.first { $0.id == gap.room }?.displayName ?? ""
            let suffix = gaps.count > 1 ? " · +\(gaps.count-1)" : ""
            hint = "距\(room.prefix(8)) \(ItemGeometry.measure(Double(gap.width)/store.floorScale)) m\(suffix)"
        } else if motion.snap != nil {
            hint = "对齐房间顶点"
        } else { return }
        let width = min(size.width, CGFloat(hint.count) * 12 + 22)
        let frame = CGRect(x: (size.width-width)/2, y: 8, width: width, height: 28)
        ctx.fill(Path(roundedRect:frame,cornerRadius:8),with:.color(canvasBackground.opacity(0.94)))
        drawText(&ctx,hint,at: CGPoint(x: frame.midX, y: frame.midY),size:12,weight:.semibold,color:ink)
    }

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
        if store.layers.background || store.editMode && (store.tool == .image || store.tool == .calibrate),
           let image = store.floorImage, let ir = imageWorldRect {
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

        let groups = pinGroups
        let markers = groups.compactMap { $0.first }
        let markerPoints = markers.map { toScreen($0.point) }
        let boxes = rects.mapValues { rect in
            CGRect(x: rect.minX * scale + viewOffset.x, y: rect.minY * scale + viewOffset.y,
                   width: rect.width * scale, height: rect.height * scale)
        }
        let pencil = darkPaper ? pal.text : Color(hex: 0x574636)
        let secondary = darkPaper ? pal.textSecondary : Color(hex: 0x766452)
        let wall = darkPaper ? pal.textSecondary : store.layers.style == 2 && !edit ? Color(hex: 0x9E7A60) : Color(hex: 0x464E49)
        let cabinetText = darkPaper ? pal.text : Color(hex: 0x2F5A4C)
        let focus = store.floorPlan?.safeItems.first { $0.id == store.focusedItemId }
        let anchor = focus.flatMap { ItemGeometry.anchor($0,rooms: polys,
                furniture: store.floorPlan?.safeFurnitures ?? [],boxes: rects) }
        let parent = store.floorPlan?.safeFurnitures.first { $0.id == focus?.furnitureId }
        let focusRoom = anchor?.level == "room" ? parent?.roomId ?? focus?.roomId : nil
        let focusFurniture = anchor?.level == "furniture" ? parent?.id : nil
        var blocked = Array(boxes.values)
        for (id, finish) in finishes where !finish.openings.isEmpty {
            if let poly = polys[id] {
                blocked += finish.doorFrames(poly.map { toScreen($0) }, CGFloat(store.floorScale) * scale)
            }
        }
        // 相邻房间使用同一条边线。选中的区域同时加深底色与边框。
        for room in store.floorPlan?.safeRooms ?? [] {
            guard let poly = polys[room.id], poly.count >= 3 else { continue }
            let sp = poly.map { toScreen($0) }
            let path = screenPath(sp)
            let selected = edit ? store.selectedRoomId == room.id : (focus == nil ? store.selectedRoomId == room.id : focusRoom == room.id)
            let colour = selected ? pal.brand : wall
            let tone = selected || sketchStyle || store.layers.style == 2 ? colour : finishes[room.id]?.tone ?? wall
            let opacity = selected ? 0.19 : sketchStyle ? 0.045 : store.layers.style == 2 ? 0.07 : darkPaper ? 0.16 : 0.22
            if naturalFloor {
                let material = finishes[room.id]?.floor ?? "wood"
                ItemPlanArt.finish(ctx, path, material, CGFloat(store.floorScale) * scale, darkPaper, size)
            }
            if !naturalFloor || selected { ctx.fill(path, with: .color(tone.opacity(opacity))) }
            let width: CGFloat = selected ? 3 : naturalFloor ? 2.5 : edit ? 1.8 : 1.25
            ctx.stroke(path, with: .color(colour), style: StrokeStyle(lineWidth: width, lineJoin: .round))
            if selected && edit {
                let mids = (0..<poly.count).map { i -> CGPoint in
                    let a = toScreen(poly[i]), b = toScreen(poly[(i + 1) % poly.count])
                    return CGPoint(x: (a.x + b.x) / 2, y: (a.y + b.y) / 2)
                }
                for (i,m) in mids.enumerated() {
                    let a = sp[i], b = sp[(i+1)%sp.count]
                    let pixels = hypot(b.x-a.x,b.y-a.y)
                    if pixels > 65 {
                        let label = ItemGeometry.measure(Double(pixels/scale)/store.floorScale) + " m"
                        let p = CGPoint(x: m.x+(a.y-b.y)*15/pixels,y: m.y+(b.x-a.x)*15/pixels)
                        let half = CGFloat(label.count) * 3.6 + 3
                        let bounds = CGRect(x: p.x-half,y: p.y-10,width: 2*half,height: 20)
                        if !blocked.contains(where: { $0.intersects(bounds) }) {
                            blocked.append(bounds)
                            drawText(&ctx,label,at: p,size: 11,weight: .semibold,color: cabinetText)
                        }
                    }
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

        for (id,finish) in finishes where !finish.openings.isEmpty {
            if let poly = polys[id], poly.count >= 3 {
                ItemPlanArt.openings(ctx,finish,poly.map { toScreen($0) },store.floorScale * scale,wall,canvasBackground)
            }
        }

        // 家具
        for f in drawingOrder {
            guard let rect = rects[f.id] else { continue }
            let sr = CGRect(x: rect.minX * scale + viewOffset.x, y: rect.minY * scale + viewOffset.y, width: rect.width * scale, height: rect.height * scale)
            let path = Path(roundedRect: sr, cornerRadius: 4)
            let selected = edit ? store.selectedFurnitureId == f.id : (focus == nil ? store.selectedFurnitureId == f.id : focusFurniture == f.id)
            let stroke = selected ? pal.brand : darkPaper ? Color(hex: 0xAACFBC) : Color(hex: 0x4F806F)
            let detailed = naturalStyle && ItemPlanArt.natural(ctx, f, sr)
            if !detailed {
                ctx.fill(path, with: .color(stroke.opacity(selected ? 0.25 : 0.15)))
                ItemPlanArt.furniture(ctx, f, sr, stroke)
            }
            if !detailed || selected {
                ctx.stroke(path, with: .color(stroke), style: StrokeStyle(lineWidth: selected ? 2.5 : edit ? 1.5 : 1, lineJoin: .round))
            }
            if selected && edit && !store.lockedFurniture.contains(f.id) {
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
            let fallbackTitle = !detailed && (f.type == "其他" || !ItemDict.furnitureTypes.contains(f.type ?? ""))
            let showTitle = store.layers.captions || selected || (!naturalStyle && store.layers.style == 2) || fallbackTitle
            let title = showTitle ? ItemGeometry.caption(f.displayName,width: sr.width-6,font: 11) : ""
            if !title.isEmpty, let row = ItemGeometry.cabinetTitle(sr,avoiding: markerPoints.filter({ sr.contains($0) })) {
                if detailed {
                    let width = min(sr.width, CGFloat(title.count) * 11 + 6)
                    let frame = CGRect(x: row.x - width / 2, y: row.y - 7.5, width: width, height: 15)
                    ctx.fill(Path(roundedRect: frame, cornerRadius: 4), with: .color(canvasBackground.opacity(0.9)))
                }
                drawText(&ctx, title, at: row, size: 11, weight: .semibold, color: cabinetText)
            }
        }

        // 绘制标点和柜内聚合数量，给房间名预留避让区域。
        for group in groups {
            guard let pin = group.first else { continue }
            let p = toScreen(pin.point)
            let focused = store.focusedItemId == pin.item
            let accent = darkPaper ? Color(hex: 0xFFCA7F) : Color(hex: 0xAC572C)
            if focused {
                let r: CGFloat = pulse ? 16 : 12
                ctx.fill(Path(ellipseIn: CGRect(x:p.x-r,y:p.y-r,width:r*2,height:r*2)),with:.color(accent.opacity(0.25)))
            }
            let r: CGFloat = group.count > 1 ? 13 : (focused ? 8 : 6)
            let rect = CGRect(x:p.x-r,y:p.y-r,width:r*2,height:r*2)
            let dot = Path(ellipseIn: rect)
            blocked.append(rect.insetBy(dx:-4,dy:-4))
            ctx.fill(dot,with:.color(focused ? accent : Color(hex: 0x99422E)))
            ctx.stroke(dot,with:.color(canvasBackground),lineWidth:1.75)
            if group.count > 1 {
                drawText(&ctx,group.count > 99 ? "99+" : String(group.count),at:p,size:11,weight:.bold,color:.white)
            } else if focused {
                let title = ItemGeometry.caption(pin.title,width:size.width*0.75,font:12)
                let half = CGFloat(title.count) * 6 + 4
                let box = pin.furniture.flatMap { boxes[$0] }
                let above = min(p.y-20,(box?.minY ?? p.y)-13)
                let below = max(p.y+20,(box?.maxY ?? p.y)+13)
                let y: CGFloat
                if above > 12, p.y - above < size.height*0.38 { y = above }
                else if below < size.height-12, below - p.y < size.height*0.38 { y = below }
                else { y = p.y < size.height/2 ? p.y+20 : p.y-20 }
                let x = min(max(p.x,half),size.width-half)
                let frame = CGRect(x:x-half,y:y-10,width:half*2,height:20)
                blocked.append(frame)
                ctx.fill(Path(roundedRect:frame,cornerRadius:5),with:.color(canvasBackground.opacity(0.92)))
                drawText(&ctx,title,at:CGPoint(x:x,y:y),size:12,weight:.semibold,color:pencil)
            }
        }
        for room in store.floorPlan?.safeRooms ?? [] {
            guard let poly = polys[room.id], poly.count >= 3 else { continue }
            guard store.layers.labels || focusRoom == room.id || store.selectedRoomId == room.id else { continue }
            let outline = poly.map { toScreen($0) }
            let b = ItemGeometry.polyBBox(outline)
            let title = ItemGeometry.caption(room.displayName,width:b.width-14,font:13)
            guard !title.isEmpty else { continue }
            let area = Double(ItemGeometry.area(poly)) / (store.floorScale * store.floorScale)
            let measure = String(format: "%.2f m²", area)
            let width = CGFloat(title.count)*13+8
            let full = CGSize(width:max(width,CGFloat(measure.count)*7+8),height:36)
            let both = (store.layers.measurements || edit) ? ItemGeometry.roomTitle(outline,avoiding:blocked,size:full) : nil
            let single = CGSize(width:width,height:22)
            guard let center = both ?? ItemGeometry.roomTitle(outline,avoiding:blocked,size:single) else { continue }
            let occupied = both == nil ? single : full
            let frame = CGRect(x:center.x-occupied.width/2,y:center.y-occupied.height/2,
                               width:occupied.width,height:occupied.height)
            blocked.append(frame)
            if naturalFloor {
                ctx.fill(Path(roundedRect: frame, cornerRadius: 6), with: .color(canvasBackground.opacity(0.88)))
            }
            drawText(&ctx,title,at: CGPoint(x:center.x,y:both == nil ? center.y : center.y-7),size:13,weight:.semibold,color:pencil)
            if both != nil {
                drawText(&ctx,measure,at:CGPoint(x:center.x,y:center.y+9),size:11,weight:.regular,color:secondary)
            }
        }

        if edit { drawSpacing(&ctx, size: size) }
        if edit && store.tool == .drawRect, let first = store.sketch.first {
            let p = toScreen(first)
            ctx.fill(Path(ellipseIn: CGRect(x: p.x-6,y: p.y-6,width: 12,height: 12)),with: .color(pal.brand))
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
                if let i = store.sketch.invalid, polyPoints.indices.contains(i) {
                    let segment = [polyPoints[i],polyPoints[(i+1)%polyPoints.count]].map(toScreen)
                    ctx.stroke(screenPath(segment,close: false),with: .color(.red),lineWidth: 4)
                }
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
            drawText(&ctx, String(format: "%.2f m", meters), at: CGPoint(x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 - 8), size: 10, weight: .medium, color: cabinetText)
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
            for group in pinGroups {
                guard let pin = group.first else { continue }
                let p = layout.point(pin.point)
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
                .onEnded { _ in rememberView(layout.viewport) }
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
                store.viewportByFloor[store.viewKey] = nil
                fitToContent(in: size)
            }
            .accessibilityValue(String(format: "%.1f%%", viewScale * 100))
            if store.editMode {
                canvasIconButton("arrow.uturn.backward", "撤销编辑") {
                    Task { await store.undo() }
                }
                .disabled(!store.canUndo)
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
        withAnimation(reduceMotion ? nil : .easeInOut(duration: 0.18)) {
            viewScale = newScale
            viewOffset = CGPoint(x: center.x - world.x * newScale, y: center.y - world.y * newScale)
        }
        rememberView(size)
    }
}
