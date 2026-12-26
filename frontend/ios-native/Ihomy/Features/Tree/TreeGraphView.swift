import SwiftUI

/// 家谱图谱：Canvas 绘制关系线，节点为可点击卡片；支持平移/缩放/适应屏幕、点选两位算称谓、
/// 拖拽连线手柄或进入连接模式建立关系、长按/右键菜单、空白处新增成员。
struct TreeGraphView: View {
    @Environment(AppEnvironment.self) private var env

    let model: TreeGraphModel
    @Binding var selectedIds: [Int64]
    @Binding var connectFrom: Int64?
    let onRequestLink: (Int64, Int64) -> Void
    let onEdit: (TreeMemberRow) -> Void
    let onUnlink: (TreeMemberRow) -> Void
    let onDelete: (TreeMemberRow) -> Void
    let onCanvasAdd: () -> Void

    @State private var scale: CGFloat = 1
    @State private var pan: CGSize = .zero
    @State private var panStart: CGSize?
    @State private var scaleStart: CGFloat?
    @State private var linkDragFrom: Int64?
    @State private var linkDragPoint: CGPoint?
    @State private var fitKey = ""

    private let minScale: CGFloat = 0.2
    private let maxScale: CGFloat = 2.5

    private var palette: ThemePalette { env.theme.palette }

    var body: some View {
        GeometryReader { geo in
            let viewport = geo.size
            ZStack(alignment: .topLeading) {
                Color.clear
                    .contentShape(Rectangle())
                    .onTapGesture {
                        if connectFrom != nil { connectFrom = nil }
                        linkDragFrom = nil
                        linkDragPoint = nil
                    }
                    .gesture(panGesture)
                    .contextMenu {
                        Button {
                            onCanvasAdd()
                        } label: {
                            Label("新增成员", systemImage: "person.badge.plus")
                        }
                    }

                graphContent(palette: palette)
                    .scaleEffect(scale, anchor: .topLeading)
                    .offset(pan)
                    .allowsHitTesting(true)

                zoomControls(palette: palette, viewport: viewport)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                    .padding(10)

                Text("拖动画布平移，滚轮或双指缩放")
                    .font(.system(size: 10))
                    .foregroundStyle(palette.textTertiary)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(palette.card.opacity(0.75), in: Capsule())
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomLeading)
                    .padding(10)
                    .allowsHitTesting(false)
            }
            .frame(width: viewport.width, height: viewport.height)
            .coordinateSpace(name: "treeGraph")
            .clipped()
            .contentShape(Rectangle())
            .simultaneousGesture(magnifyGesture(viewport: viewport))
            .onAppear { fit(in: viewport, force: true) }
            .onChange(of: model.size) { _, _ in fit(in: viewport, force: true) }
            .onChange(of: viewport) { _, newValue in fit(in: newValue, force: false) }
            .onChange(of: model.nodes.map(\.id)) { _, _ in fit(in: viewport, force: true) }
        }
        .background(backgroundView)
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    private var backgroundView: some View {
        ZStack {
            if palette.isWarm {
                WarmPaperSurfaceBackground(palette: palette)
            } else {
                palette.card
            }
        }
    }

    // MARK: - 画布内容

    private func graphContent(palette: ThemePalette) -> some View {
        ZStack(alignment: .topLeading) {
            Canvas { context, size in
                drawDots(context: &context, size: size, palette: palette)
                drawEdges(context: &context, palette: palette)
            }
            .frame(width: model.size.width, height: model.size.height)
            .allowsHitTesting(false)

            ForEach(model.nodes) { node in
                nodeView(node, palette: palette)
                    .frame(width: node.width, height: node.height)
                    .offset(x: node.x, y: node.y)
            }
        }
        .frame(width: model.size.width, height: model.size.height, alignment: .topLeading)
    }

    private func drawDots(context: inout GraphicsContext, size: CGSize, palette: ThemePalette) {
        let spacing: CGFloat = 22
        let color = palette.isWarm ? palette.brand.opacity(palette.isWarmDusk ? 0.22 : 0.16) : palette.text.opacity(0.12)
        var y: CGFloat = spacing / 2
        while y < size.height {
            var x: CGFloat = spacing / 2
            while x < size.width {
                let rect = CGRect(x: x - 0.8, y: y - 0.8, width: 1.6, height: 1.6)
                context.fill(Path(ellipseIn: rect), with: .color(color))
                x += spacing
            }
            y += spacing
        }
    }

    private var activeHighlightKeys: Set<String> {
        if selectedIds.count == 2 {
            return model.shortestPathEdgeKeys(from: selectedIds[0], to: selectedIds[1])
        }
        if selectedIds.count == 1, let id = selectedIds.first {
            return model.edgesByMember[id] ?? []
        }
        return []
    }

    private var relatedKeys: Set<String> {
        if selectedIds.count >= 1 {
            var keys: Set<String> = []
            for id in selectedIds { keys.formUnion(model.edgesByMember[id] ?? []) }
            return keys
        }
        return []
    }

    private func drawEdges(context: inout GraphicsContext, palette: ThemePalette) {
        let hasSelection = !selectedIds.isEmpty
        let pathKeys = activeHighlightKeys
        let related = relatedKeys

        for edge in model.edges {
            guard let first = edge.points.first else { continue }
            var path = Path()
            path.move(to: first)
            for point in edge.points.dropFirst() { path.addLine(to: point) }

            let isRelated = related.contains(edge.key)
            let isPath = pathKeys.contains(edge.key)
            let baseSpouse = Color(hex: 0xE85D75)
            let baseParent = palette.isWarm ? palette.brand.opacity(0.62) : palette.textSecondary.opacity(0.55)
            var color = edge.kind == "spouse" ? baseSpouse : baseParent
            var width: CGFloat = edge.kind == "spouse" ? 2.5 : 2
            var opacity: Double = 1

            if hasSelection {
                if isPath {
                    width = 3.6
                    color = edge.kind == "spouse" ? baseSpouse : palette.accent
                    opacity = 1
                } else if isRelated {
                    opacity = 0.9
                } else {
                    opacity = 0.18
                }
            }

            if isPath {
                // 路径光晕
                context.opacity = 0.22
                context.stroke(
                    path,
                    with: .color(edge.kind == "spouse" ? baseSpouse : palette.accent),
                    style: StrokeStyle(lineWidth: width + 7, lineCap: .round, lineJoin: .round)
                )
            }
            context.opacity = opacity
            context.stroke(
                path,
                with: .color(color),
                style: StrokeStyle(lineWidth: width, lineCap: .round, lineJoin: .round)
            )

            if edge.kind == "spouse", let a = edge.points.first, let b = edge.points.last {
                let mid = CGPoint(
                    x: (first.x + b.x) / 2 + (edge.points.count > 2 ? 0 : (a.x + b.x) / 2 - first.x),
                    y: (a.y + b.y) / 2
                )
                let heartPoint: CGPoint
                if edge.points.count == 2 {
                    heartPoint = CGPoint(x: (a.x + b.x) / 2, y: (a.y + b.y) / 2)
                } else {
                    heartPoint = mid
                }
                context.opacity = opacity
                context.draw(
                    Text("♥").font(.system(size: 11)).foregroundStyle(baseSpouse),
                    at: heartPoint,
                    anchor: .center
                )
            }
            context.opacity = 1
        }

        // 连线拖拽草稿线
        if let from = linkDragFrom, let node = model.node(from), let target = linkDragPoint {
            var draft = Path()
            draft.move(to: CGPoint(x: node.cx, y: node.cy))
            draft.addLine(to: target)
            context.opacity = 0.85
            context.stroke(
                draft,
                with: .color(palette.accent),
                style: StrokeStyle(lineWidth: 2, lineCap: .round, dash: [6, 5])
            )
            context.opacity = 1
        }

        // 连接模式：从源节点画一条到选中目标或空中的虚线（若拖拽未开始，仅高亮源）
    }

    // MARK: - 节点

    private func nodeView(_ node: TreeGraphNode, palette: ThemePalette) -> some View {
        let member = node.member
        let isSelected = selectedIds.contains(member.id)
        let isConnectSource = connectFrom == member.id
        let isConnectTarget = connectFrom != nil && connectFrom != member.id
        let pathNodes: Set<Int64> = {
            guard selectedIds.count == 2 else { return [] }
            let keys = model.shortestPathEdgeKeys(from: selectedIds[0], to: selectedIds[1])
            var ids: Set<Int64> = []
            for edge in model.edges where keys.contains(edge.key) {
                ids.formUnion(edge.memberIds)
            }
            return ids
        }()
        let isPathNode = pathNodes.contains(member.id)
        let dimmed = !selectedIds.isEmpty && !isSelected && !isPathNode
        let genderColor: Color = {
            switch member.gender {
            case 1: return Color(hex: 0x5B8DEF)
            case 2: return Color(hex: 0xE87A9B)
            default: return palette.brand.opacity(0.65)
            }
        }()
        let shape = RoundedRectangle(cornerRadius: 10, style: .continuous)

        return ZStack(alignment: .topLeading) {
            VStack(spacing: 2) {
                ZStack {
                    if let photo = member.photo, !photo.isEmpty {
                        RemoteImage(path: photo, contentMode: .fill, thumbnail: true)
                            .frame(width: 42, height: 42)
                            .clipShape(Circle())
                    } else {
                        Circle()
                            .fill(palette.isWarm ? palette.brand.opacity(0.12) : palette.backgroundSecondary)
                            .frame(width: 42, height: 42)
                            .overlay {
                                Text(member.gender == 1 ? "👨" : (member.gender == 2 ? "👩" : "🧑"))
                                    .font(.system(size: 26))
                            }
                    }
                }
                .overlay(Circle().strokeBorder(genderColor.opacity(0.55), lineWidth: 1.5))
                .padding(.top, 9)
                .padding(.bottom, 2)

                Text(member.displayName)
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(palette.text)
                    .lineLimit(1)
                    .truncationMode(.tail)
                    .frame(maxWidth: 92)
                HStack(spacing: 3) {
                    if !member.birthYear.isEmpty {
                        Text(member.birthYear)
                            .font(.system(size: 10))
                            .foregroundStyle(palette.textTertiary)
                    }
                    if let userName = member.userName, !userName.isEmpty {
                        Text("· \(userName)")
                            .font(.system(size: 9))
                            .foregroundStyle(palette.textTertiary)
                            .lineLimit(1)
                    }
                }
                .frame(maxWidth: 94)
            }
            .frame(width: 108, height: 104, alignment: .top)
            .background(palette.card, in: shape)
            .overlay(alignment: .top) {
                UnevenRoundedRectangle(topLeadingRadius: 10, bottomLeadingRadius: 0, bottomTrailingRadius: 0, topTrailingRadius: 10)
                    .fill(genderColor)
                    .frame(height: 3)
            }
            .overlay(shape.strokeBorder(borderColor(isSelected: isSelected, isConnectSource: isConnectSource, isConnectTarget: isConnectTarget, isPathNode: isPathNode, palette: palette), lineWidth: isPathNode || isConnectTarget ? 3 : (isSelected ? 2 : 1)))
        }
        .frame(width: 108, height: 104, alignment: .topLeading)
        .overlay(alignment: .topTrailing) {
            Button {
                onEdit(member)
            } label: {
                Image(systemName: "pencil")
                    .font(.system(size: 9, weight: .semibold))
                    .foregroundStyle(palette.textSecondary)
                    .frame(width: 22, height: 22)
                    .background(palette.card.opacity(0.9), in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("编辑\(member.displayName)")
            .padding(2)
        }
        .overlay(alignment: .trailing) {
            if selectedIds.count < 2 || selectedIds.contains(member.id) || connectFrom != nil {
                linkHandle(member, palette: palette)
                    .offset(x: 11)
            }
        }
        .opacity(dimmed ? 0.42 : 1)
        .shadow(color: Color.black.opacity(palette.isWarm ? 0.10 : 0.14), radius: 5, x: 0, y: 3)
        .contentShape(Rectangle())
        .onTapGesture { handleNodeTap(member) }
        .contextMenu {
            Button {
                onEdit(member)
            } label: {
                Label("编辑资料", systemImage: "pencil")
            }
            Button {
                connectFrom = member.id
            } label: {
                Label("连接到…", systemImage: "link")
            }
            let links = TreeSupport.existingLinks(member)
            if !links.isEmpty {
                Menu {
                    ForEach(links) { link in
                        Button(link.label) { onUnlink(member) }
                    }
                } label: {
                    Label("解除关系", systemImage: "link.badge.minus")
                }
            }
            Divider()
            Button(role: .destructive) {
                onDelete(member)
            } label: {
                Label("删除成员", systemImage: "trash")
            }
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel("\(member.displayName)，\(member.genderLabel)，\(member.birthYear)")
    }

    private func borderColor(isSelected: Bool, isConnectSource: Bool, isConnectTarget: Bool, isPathNode: Bool, palette: ThemePalette) -> Color {
        if isConnectSource { return palette.accent }
        if isConnectTarget { return palette.brand }
        if isPathNode { return palette.accent }
        if isSelected { return palette.brand }
        return palette.border
    }

    private func linkHandle(_ member: TreeMemberRow, palette: ThemePalette) -> some View {
        let active = connectFrom == member.id || linkDragFrom == member.id
        return ZStack {
            Circle()
                .fill(palette.card)
                .frame(width: 24, height: 24)
                .overlay(Circle().strokeBorder(active ? palette.accent : palette.brand.opacity(0.55), lineWidth: 1.5))
            Image(systemName: active ? "link.circle.fill" : "link")
                .font(.system(size: 10, weight: .semibold))
                .foregroundStyle(active ? palette.accent : palette.brand)
        }
        .opacity(active || selectedIds.contains(member.id) || connectFrom != nil ? 0.95 : 0.4)
        .contentShape(Circle())
        .onTapGesture {
            if connectFrom == member.id {
                connectFrom = nil
            } else if connectFrom == nil {
                connectFrom = member.id
            }
        }
        .highPriorityGesture(
            DragGesture(minimumDistance: 5, coordinateSpace: .named("treeGraph"))
                .onChanged { value in
                    linkDragFrom = member.id
                    linkDragPoint = graphPoint(fromViewport: value.location)
                }
                .onEnded { value in
                    let point = graphPoint(fromViewport: value.location)
                    var target: TreeGraphNode?
                    for node in model.nodes where node.id != member.id {
                        if node.rect.insetBy(dx: -8, dy: -8).contains(point) {
                            target = node
                            break
                        }
                    }
                    linkDragFrom = nil
                    linkDragPoint = nil
                    if let target {
                        onRequestLink(member.id, target.id)
                    } else {
                        connectFrom = member.id
                    }
                }
        )
        .accessibilityLabel("拖动连接到其他成员")
    }

    // MARK: - 缩放控制

    private func zoomControls(palette: ThemePalette, viewport: CGSize) -> some View {
        VStack(spacing: 4) {
            graphControlButton("plus", label: "放大") {
                zoom(by: 1.2, viewport: viewport)
            }
            Text("\(Int(round(scale * 100)))%")
                .font(.system(size: 10, weight: .medium, design: .monospaced))
                .foregroundStyle(palette.textSecondary)
                .frame(width: 44, height: 22)
                .background(palette.card.opacity(0.85), in: RoundedRectangle(cornerRadius: 7))
                .overlay(RoundedRectangle(cornerRadius: 7).strokeBorder(palette.border, lineWidth: 1))
            graphControlButton("minus", label: "缩小") {
                zoom(by: 1 / 1.2, viewport: viewport)
            }
            graphControlButton("arrow.up.left.and.arrow.down.right", label: "适应屏幕") {
                fit(in: viewport, force: true)
            }
        }
    }

    private func graphControlButton(_ icon: String, label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon)
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(palette.textSecondary)
                .frame(width: 32, height: 30)
                .background(palette.card.opacity(0.9), in: RoundedRectangle(cornerRadius: 8))
                .overlay(RoundedRectangle(cornerRadius: 8).strokeBorder(palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }

    // MARK: - 手势与坐标换算

    private var panGesture: some Gesture {
        DragGesture(minimumDistance: 6, coordinateSpace: .named("treeGraph"))
            .onChanged { value in
                if panStart == nil { panStart = pan }
                let start = panStart ?? pan
                pan = CGSize(width: start.width + value.translation.width, height: start.height + value.translation.height)
            }
            .onEnded { _ in
                panStart = nil
            }
    }

    private func magnifyGesture(viewport: CGSize) -> some Gesture {
        MagnificationGesture()
            .onChanged { value in
                if scaleStart == nil { scaleStart = scale }
                let start = scaleStart ?? scale
                let next = min(maxScale, max(minScale, start * value))
                let anchor = CGPoint(x: min(viewport.width / 2, pan.width + model.size.width * scale / 2),
                                     y: min(viewport.height / 2, pan.height + model.size.height * scale / 2))
                let ratio = next / max(scale, 0.0001)
                let newPan = CGSize(
                    width: anchor.x - (anchor.x - pan.width) * ratio,
                    height: anchor.y - (anchor.y - pan.height) * ratio
                )
                scale = next
                pan = newPan
            }
            .onEnded { _ in
                scaleStart = nil
            }
    }

    private func graphPoint(fromViewport point: CGPoint) -> CGPoint {
        let x = (point.x - pan.width) / max(scale, 0.0001)
        let y = (point.y - pan.height) / max(scale, 0.0001)
        return CGPoint(x: x, y: y)
    }

    private func zoom(by factor: CGFloat, viewport: CGSize) {
        let next = min(maxScale, max(minScale, scale * factor))
        let ratio = next / max(scale, 0.0001)
        let anchor = CGPoint(x: viewport.width / 2, y: viewport.height / 2)
        let newPan = CGSize(
            width: anchor.x - (anchor.x - pan.width) * ratio,
            height: anchor.y - (anchor.y - pan.height) * ratio
        )
        withAnimation(.easeInOut(duration: 0.18)) {
            scale = next
            pan = newPan
        }
    }

    private func fit(in viewport: CGSize, force: Bool) {
        guard viewport.width > 10, viewport.height > 10, model.size.width > 0, model.size.height > 0 else { return }
        let key = "\(Int(model.size.width))x\(Int(model.size.height))-\(Int(viewport.width))x\(Int(viewport.height))"
        if !force && key == fitKey { return }
        fitKey = key
        let targetScale = min(maxScale, max(minScale, min((viewport.width - 24) / model.size.width, (viewport.height - 24) / model.size.height, 1)))
        scale = targetScale
        pan = CGSize(
            width: (viewport.width - model.size.width * targetScale) / 2,
            height: (viewport.height - model.size.height * targetScale) / 2
        )
    }

    private func handleNodeTap(_ member: TreeMemberRow) {
        if let source = connectFrom {
            if source == member.id {
                connectFrom = nil
            } else {
                onRequestLink(source, member.id)
            }
            return
        }
        if let index = selectedIds.firstIndex(of: member.id) {
            selectedIds.remove(at: index)
            return
        }
        selectedIds.append(member.id)
        if selectedIds.count > 2 {
            selectedIds = Array(selectedIds.suffix(2))
        }
    }
}
