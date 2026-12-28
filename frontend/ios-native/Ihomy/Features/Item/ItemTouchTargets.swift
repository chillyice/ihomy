import SwiftUI

struct ItemTouchOption: Identifiable {
    let id = UUID()
    let label: String
    var point: CGPoint?
    let apply: () -> Void
}

struct ItemTouchRequest: Identifiable {
    let id = UUID()
    let title: String
    let options: [ItemTouchOption]
    var center: CGPoint?
    var radius: CGFloat = 0
    var paths: [[CGPoint]] = []
}

struct ItemTouchPicker: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    let request: ItemTouchRequest
    let choose: (ItemTouchOption) -> Void

    private var points: [CGPoint] {
        var unique: [CGPoint] = []
        for option in request.options {
            if let p = option.point, !unique.contains(p) { unique.append(p) }
        }
        return unique
    }

    var body: some View {
        let p = env.theme.palette
        let dots = points
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                Text(request.title).font(.headline)
                Spacer()
                Button("取消") { dismiss() }.frame(minWidth: 44, minHeight: 44)
            }.padding(.horizontal, 16).padding(.top, 10)
            ScrollView {
                VStack(spacing: 4) {
                    if let center = request.center, request.radius > 0 {
                        Canvas { context, size in
                            let k = min(size.width, size.height) * 0.36 / request.radius
                            func screen(_ v: CGPoint) -> CGPoint {
                                CGPoint(x: size.width / 2 + (v.x - center.x) * k, y: size.height / 2 + (v.y - center.y) * k)
                            }
                            for shape in request.paths where shape.count >= 3 {
                                var path = Path()
                                path.addLines(shape.map(screen))
                                path.closeSubpath()
                                context.stroke(path, with: .color(p.textSecondary), lineWidth: 1.5)
                            }
                            for (i, dot) in dots.enumerated() {
                                let v = screen(dot)
                                let mark = Path(ellipseIn: CGRect(x: v.x - 11, y: v.y - 11, width: 22, height: 22))
                                context.fill(mark, with: .color(p.brand))
                                context.stroke(mark, with: .color(p.card), lineWidth: 1.5)
                                let text = Text(String(i + 1)).font(.caption.bold()).foregroundColor(p.brandText)
                                context.draw(text, at: v)
                            }
                        }
                        .frame(height: 154).background(p.card).clipShape(RoundedRectangle(cornerRadius: 12))
                        .accessibilityLabel("点按处的局部放大图")
                    }
                    ForEach(request.options) { option in
                        Button {
                            choose(option)
                            dismiss()
                        } label: {
                            HStack {
                                if let point = option.point, let i = dots.firstIndex(of: point) {
                                    Text(String(i + 1)).font(.caption.bold()).frame(width: 24, height: 24)
                                        .foregroundStyle(p.brandText).background(p.brand, in: Circle())
                                }
                                Text(option.label).multilineTextAlignment(.leading)
                                Spacer()
                            }.frame(minHeight: 46).contentShape(Rectangle())
                        }.buttonStyle(.plain)
                        Divider()
                    }
                }.padding(16)
            }
        }
        .background(p.background).foregroundStyle(p.text).tint(p.brand)
        .presentationDetents([.medium, .large]).presentationDragIndicator(.visible)
    }
}
