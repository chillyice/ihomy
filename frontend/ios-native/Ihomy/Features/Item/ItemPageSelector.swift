import SwiftUI

struct ItemPageSelector: View {
    let image: UIImage
    @Binding var crop: CGRect
    @State private var dragStart: CGRect?
    @State private var scaleStart: CGRect?

    static func zoom(_ b: CGRect, _ factor: CGFloat) -> CGRect {
        let w = min(1,max(0.04,b.width*factor)), h = min(1,max(0.04,b.height*factor))
        return CGRect(x: min(1-w,max(0,b.midX-w/2)),y: min(1-h,max(0,b.midY-h/2)),width: w,height: h)
    }

    var body: some View {
        GeometryReader { geo in
            let k = min(geo.size.width/max(1,image.size.width),geo.size.height/max(1,image.size.height))
            let w = max(1,k*image.size.width), h = max(1,k*image.size.height)
            let box = CGRect(x: crop.minX*w,y: crop.minY*h,width: crop.width*w,height: crop.height*h)
            ZStack {
                Image(uiImage: image).resizable().accessibilityLabel("已选底图预览")
                Canvas { ctx, size in
                    var cover = Path(CGRect(origin: .zero,size: size))
                    cover.addRect(box)
                    ctx.fill(cover,with: .color(.black.opacity(0.4)),style: FillStyle(eoFill: true))
                    ctx.stroke(Path(box),with: .color(.accentColor),lineWidth: 2)
                    for x in [box.minX,box.maxX] {
                        for y in [box.minY,box.maxY] {
                            ctx.fill(Path(ellipseIn: CGRect(x: x-6,y: y-6,width: 12,height: 12)),with: .color(.accentColor))
                        }
                    }
                }
            }
            .frame(width: w,height: h).contentShape(Rectangle())
            .gesture(drag(w,h))
            .simultaneousGesture(MagnifyGesture().onChanged { m in
                if scaleStart == nil { scaleStart = crop }
                crop = Self.zoom(scaleStart ?? crop,1/max(0.01,m.magnification))
            }.onEnded { _ in scaleStart = nil; dragStart = nil })
            .frame(maxWidth: .infinity,maxHeight: .infinity)
        }
    }

    private func drag(_ w: CGFloat,_ h: CGFloat) -> some Gesture {
        DragGesture(minimumDistance: 3).onChanged { gesture in
            guard scaleStart == nil else { return }
            if dragStart == nil { dragStart = crop }
            let start = dragStart ?? crop
            let p = gesture.startLocation
            let left = p.x < start.midX*w, top = p.y < start.midY*h
            let dx = gesture.translation.width/w, dy = gesture.translation.height/h
            let x = left ? start.minX : start.maxX, y = top ? start.minY : start.maxY
            if hypot(x*w-p.x,y*h-p.y) < 28 {
                let a = left ? min(start.maxX-0.04,max(0,x+dx)) : start.minX
                let b = top ? min(start.maxY-0.04,max(0,y+dy)) : start.minY
                let u = left ? start.maxX : min(1,max(a+0.04,x+dx))
                let v = top ? start.maxY : min(1,max(b+0.04,y+dy))
                crop = CGRect(x: a,y: b,width: u-a,height: v-b)
            } else {
                crop.origin = CGPoint(x: min(1-start.width,max(0,start.minX+dx)),
                                      y: min(1-start.height,max(0,start.minY+dy)))
            }
        }.onEnded { _ in dragStart = nil }
    }
}
