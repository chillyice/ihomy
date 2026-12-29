import SwiftUI

enum ItemPlanArt {
    // 在轮廓内按实际比例铺板或分砖。只处理当前屏幕相交的段。
    static func finish(_ context: GraphicsContext, _ path: Path, _ material: String, _ ppm: CGFloat, _ dark: Bool, _ size: CGSize) {
        let tone: Color
        switch material {
        case "stone": tone = Color(hex: dark ? 0x505A61 : 0xDCE2E2)
        case "tile": tone = Color(hex: dark ? 0x52605B : 0xE6E2D6)
        case "walnut": tone = Color(hex: dark ? 0x674B3C : 0xD2AA88)
        case "linen": tone = Color(hex: dark ? 0x61614F : 0xE3DEC9)
        default: tone = Color(hex: dark ? 0x705A48 : 0xF0DFC5)
        }
        let frame = path.boundingRect
        let box = frame.intersection(CGRect(origin: .zero, size: size))
        guard !box.isNull, !box.isEmpty else { return }
        var c = context
        c.fill(path, with: .color(tone))
        let stone = material == "stone" || material == "tile"
        let pitch: CGFloat = ppm * (stone ? 0.6 : 0.24)
        guard pitch.isFinite, pitch >= 4, material != "linen" else { return }
        let joint: CGFloat = stone ? pitch : pitch * 5
        let first = floor((box.minY - frame.minY) / pitch)
        let rows = Int(ceil(box.height / pitch)) + 1
        let cols = Int(ceil(box.width / joint)) + 1
        let ink = dark ? Color.white : Color(hex: 0x643D27)
        c.clip(to: path)
        var seams = Path()
        for i in 0...rows {
            let row = first + CGFloat(i)
            let y = frame.minY + row * pitch
            let shift: CGFloat = stone ? 0 : row.truncatingRemainder(dividingBy: 3) * joint / 3
            let x0 = frame.minX + shift
            let start = x0 + floor((box.minX - x0) / joint) * joint
            seams.move(to: CGPoint(x: box.minX, y: y))
            seams.addLine(to: CGPoint(x: box.maxX, y: y))
            for j in 0...cols {
                let x = start + CGFloat(j) * joint
                seams.move(to: CGPoint(x: x, y: y))
                seams.addLine(to: CGPoint(x: x, y: y + pitch))
            }
        }
        c.stroke(seams, with: .color(ink.opacity(stone ? 0.15 : 0.1)), lineWidth: 0.58)
    }

    /// 外框和触控仍使用同一家具矩形，彩色细节在局部坐标中旋转。
    static func natural(_ context: GraphicsContext, _ f: ItemFurniture, _ rect: CGRect) -> Bool {
        guard min(rect.width, rect.height) >= 4 else { return false }
        let d = f.rotation ?? 0
        let w = d % 180 == 0 ? rect.width : rect.height
        let h = d % 180 == 0 ? rect.height : rect.width
        let radius = min(w, h)
        let cream = Color(hex: 0xFFF3DC), wood = Color(hex: 0xD3A375), oak = Color(hex: 0xB07C56)
        let leaf = Color(hex: 0x658469), moss = Color(hex: 0xA8BA96), chalk = Color(hex: 0xE0D2B9)
        let iron = Color(hex: 0x49514F), orange = Color(hex: 0xCD8057)
        var c = context
        c.translateBy(x: rect.midX, y: rect.midY)
        c.rotate(by: .degrees(Double(d)))
        func at(_ u: CGFloat, _ v: CGFloat) -> CGPoint { CGPoint(x: (u-0.5)*w, y: (v-0.5)*h) }
        func box(_ x: CGFloat, _ y: CGFloat, _ a: CGFloat, _ b: CGFloat, _ tone: Color, _ fillet: CGFloat = 0.08) {
            let frame = CGRect(origin: at(x,y), size: CGSize(width: w*a,height: h*b))
            let p = Path(roundedRect: frame, cornerRadius: min(min(w*a,h*b)*fillet,5))
            c.fill(p, with: .color(tone))
            c.stroke(p, with: .color(Color(hex: 0x39281D).opacity(0.27)), lineWidth: min(0.65,radius*0.07))
        }
        func dot(_ x: CGFloat, _ y: CGFloat, _ r: CGFloat, _ tone: Color) {
            let center = at(x,y)
            let s = r * radius
            let circle = CGRect(x: center.x-s,y: center.y-s,width: 2*s,height: 2*s)
            c.fill(Path(ellipseIn: circle), with: .color(tone))
        }
        switch f.type {
        case "床", "双人床":
            box(0,0,1,1,wood)
            box(0.05,0.06,0.9,0.89,cream)
            box(0.09,0.09,0.38,0.17,.white,0.29)
            box(0.53,0.09,0.38,0.17,.white,0.29)
            box(0.05,0.32,0.9,0.63,moss)
            box(0.05,0.28,0.9,0.11,chalk)
            box(0.62,0.39,0.075,0.55,cream.opacity(0.45))
        case "沙发", "单椅", "椅子":
            let sofa = f.type == "沙发"
            let tone = sofa ? chalk : Color(hex: 0xDA9669)
            box(0,0,1,1,tone,0.22)
            box(0.03,0.03,0.94,0.22,tone,0.24)
            box(0.025,0.24,0.13,0.72,tone,0.32)
            box(0.845,0.24,0.13,0.72,tone,0.32)
            let n = sofa ? 3 : 1
            for i in 0..<n {
                let dx: CGFloat = 0.16 + 0.685 * CGFloat(i) / CGFloat(n)
                box(dx,0.255,0.677/CGFloat(n),0.7,sofa ? cream : Color(hex: 0xEDB489),0.17)
            }
            if sofa {
                box(0.195,0.3,0.11,0.32,leaf)
                box(0.685,0.3,0.11,0.32,orange)
            }
        case "书桌":
            box(0,0,1,1,wood)
            box(0.15,0.08,0.52,0.18,iron)
            box(0.3,0.4,0.3,0.15,cream)
            box(0.73,0.52,0.18,0.31,moss)
            dot(0.86,0.2,0.09,cream)
        case "餐桌":
            for x: CGFloat in [0.12,0.4,0.68] { for y: CGFloat in [0.01,0.75] { box(x,y,0.2,0.24,oak,0.33) } }
            box(0.035,0.165,0.93,0.67,wood,0.27)
            for x: CGFloat in [0.235,0.765] { for y: CGFloat in [0.36,0.64] { dot(x,y,0.107,cream) } }
            dot(0.5,0.5,0.096,leaf)
        case "茶几":
            box(0,0,1,1,wood,0.42)
            box(0.21,0.31,0.29,0.42,moss)
            dot(0.73,0.45,0.13,cream)
        case "电视柜":
            box(0,0,1,1,wood)
            box(0.1,0.24,0.8,0.14,iron)
            box(0.4,0.4,0.2,0.12,iron)
        case "地毯":
            box(0.01,0.01,0.98,0.98,Color(hex: 0xE7D8BF),0.05)
            box(0.055,0.065,0.89,0.87,Color(hex: 0xD7C8B2))
        case "衣柜","收纳柜","边柜","玄关柜","鞋柜","床头柜","柜子":
            box(0,0,1,1,wood)
            let n = w>1.8*h ? 3 : 2
            for i in 0..<n {
                box((CGFloat(i)+0.04)/CGFloat(n),0.05,0.92/CGFloat(n),0.9,chalk,0.03)
                dot((CGFloat(i)+0.5)/CGFloat(n),0.78,0.04,iron)
            }
            if f.type == "床头柜" { dot(0.5,0.44,0.24,cream) }
        case "书柜","书架":
            box(0,0,1,1,oak)
            let inks = [cream,moss,orange,wood,leaf]
            for i in 0..<8 { box(0.03+CGFloat(i)*0.118,0.11,0.112,0.76,inks[i%5]) }
        case "冰箱":
            box(0,0,1,1,Color(hex: 0xADB8B9))
            box(0.02,0.025,0.96,0.29,Color(hex: 0xCED8D4))
            box(0.08,0.41,0.05,0.26,iron)
        case "绿植":
            dot(0.5,0.5,0.32,oak)
            for i in 0..<7 {
                let leafRect = CGRect(x: -radius*0.105,y: -radius*0.49,width: radius*0.21,height: radius*0.48)
                c.fill(Path(ellipseIn: leafRect),with: .color(i%2==0 ? leaf : moss))
                c.rotate(by: .degrees(360.0/7))
            }
        case "厨房台面","橱柜":
            box(0,0,1,1,Color(hex: 0xD9DBCF))
            box(0.05,0.14,0.38,0.72,iron)
            for x: CGFloat in [0.15,0.325] { dot(x,0.5,0.145,Color(hex: 0x83898A)) }
            box(0.55,0.13,0.38,0.74,Color(hex: 0xACBDBB))
            dot(0.74,0.5,0.07,iron)
        default: return false
        }
        return true
    }

    static func furniture(_ context: GraphicsContext, _ f: ItemFurniture, _ rect: CGRect, _ color: Color) {
        guard min(rect.width,rect.height) >= 12 else { return }
        var c = context
        let d = f.rotation ?? 0
        let w = d % 180 == 0 ? rect.width : rect.height
        let h = d % 180 == 0 ? rect.height : rect.width
        c.translateBy(x: rect.midX,y: rect.midY)
        c.rotate(by: .degrees(Double(d)))
        let ink = GraphicsContext.Shading.color(color.opacity(0.7))
        func at(_ u: CGFloat,_ v: CGFloat) -> CGPoint { CGPoint(x: (u-0.5)*w, y: (v-0.5)*h) }
        func line(_ x: CGFloat,_ y: CGFloat,_ u: CGFloat,_ v: CGFloat) {
            var path = Path()
            path.move(to: at(x,y))
            path.addLine(to: at(u,v))
            c.stroke(path,with: ink,lineWidth: 0.95)
        }
        func box(_ x: CGFloat,_ y: CGFloat,_ a: CGFloat,_ b: CGFloat) {
            let frame = CGRect(origin: at(x,y),size: CGSize(width: w*a,height: h*b))
            c.stroke(Path(roundedRect: frame,cornerRadius: min(3,min(w*a,h*b)*0.2)),with: ink,lineWidth: 0.95)
        }
        switch f.type {
        case "床","双人床":
            box(0.06,0.06,0.41,0.19); box(0.53,0.06,0.41,0.19)
            line(0.04,0.32,0.96,0.32); line(0.04,0.39,0.96,0.39)
        case "沙发","单椅","椅子":
            box(0.03,0.06,0.94,0.22); box(0.04,0.28,0.11,0.65); box(0.85,0.28,0.11,0.65)
            if f.type == "沙发" { line(0.39,0.28,0.39,0.92); line(0.61,0.28,0.61,0.92) }
        case "书桌":
            box(0.22,0.07,0.54,0.18); box(0.33,0.36,0.34,0.13); box(0.76,0.72,0.16,0.19)
        case "餐桌":
            box(0.07,0.22,0.86,0.56)
            for x: CGFloat in [0.16,0.61] { for y: CGFloat in [0.02,0.8] { box(x,y,0.23,0.18) } }
        case "茶几": box(0.07,0.1,0.86,0.8); box(0.13,0.24,0.24,0.52)
        case "电视柜": box(0.1,0.22,0.8,0.14); line(0.4,0.42,0.6,0.42)
        case "衣柜":
            line(0.03,0.12,0.97,0.12); line(0.5,0.12,0.5,0.94)
            for x: CGFloat in [0.04,0.53] { line(x,0.9,x+0.21,0.18); line(x+0.21,0.18,x+0.42,0.9) }
        case "书架","书柜":
            for i in 1...6 { line(CGFloat(i)/7,0.08,CGFloat(i)/7,0.92) }
        case "冰箱": line(0.04,0.31,0.96,0.31); line(0.1,0.4,0.1,0.73)
        case "地毯": box(0.06,0.06,0.88,0.88); box(0.12,0.12,0.76,0.76)
        case "绿植":
            let r = min(w,h)
            c.stroke(Path(ellipseIn: CGRect(x: -r*0.24,y: -r*0.24,width: r*0.48,height: r*0.48)),with: ink)
            for _ in 0..<6 {
                c.rotate(by: .degrees(60))
                c.stroke(Path(ellipseIn: CGRect(x: -r*0.103,y: -r*0.44,width: r*0.206,height: r*0.42)),with: ink)
            }
        case "厨房台面","橱柜": box(0.09,0.12,0.34,0.74); box(0.53,0.12,0.36,0.74)
        default:
            line(0.5,0.04,0.5,0.96); line(0.37,0.8,0.44,0.8); line(0.56,0.8,0.63,0.8)
        }
    }

    static func openings(_ context: GraphicsContext, _ finish: ItemRoomFinish, _ path: [CGPoint],
                         _ ppm: CGFloat, _ ink: Color, _ paper: Color) {
        guard !finish.openings.isEmpty, finish.review != true else { return }
        for o in finish.openings where path.indices.contains(o.edge) {
            let a = path[o.edge], b = path[(o.edge+1) % path.count]
            let len = hypot(b.x-a.x,b.y-a.y)
            guard len > 0, (o.offset+o.width) * ppm <= len + 0.02 else { continue }
            let angle = atan2(b.y-a.y,b.x-a.x)
            let width = o.width*ppm
            var c = context
            c.translateBy(x: a.x,y: a.y)
            c.rotate(by: .radians(angle))
            c.translateBy(x: o.offset*ppm,y: 0)
            func line(_ x: CGFloat,_ y: CGFloat,_ u: CGFloat,_ v: CGFloat,_ color: Color,_ weight: CGFloat = 1.3) {
                var p = Path()
                p.move(to: CGPoint(x: x,y: y))
                p.addLine(to: CGPoint(x: u,y: v))
                c.stroke(p,with: .color(color),lineWidth: weight)
            }
            line(0,0,width,0,paper,4)
            for x in [0,width] { line(x,-2.6,x,2.6,ink) }
            if o.type == "window" {
                for y: CGFloat in [-1.3,1.3] { line(0,y,width,y,ink) }
            } else if o.type == "door" {
                line(0,0,0,width*CGFloat(o.swing),ink)
                var arc = Path()
                arc.addArc(center: .zero,radius: width,startAngle: .zero,
                           endAngle: .degrees(90*Double(o.swing)),clockwise: o.swing == -1)
                c.stroke(arc,with: .color(ink),lineWidth: 0.9)
            }
        }
    }
}
