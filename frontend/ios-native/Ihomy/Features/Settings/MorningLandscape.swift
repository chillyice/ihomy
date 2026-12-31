import SwiftUI

struct MorningLandscape: View {
    let condition: String
    let hour: Int
    let seed: Int

    private var night: Bool { hour < 5 || hour >= 19 }
    private var sky: [Color] {
        let tones: [UInt32]
        switch hour {
        case 5..<8: tones = [0xCFDDF9, 0xFFD1AB]
        case 8..<12: tones = [0xBCE7FF, 0xFFF4DC]
        case 12..<17: tones = [0x93D6FF, 0xDEF4FF]
        case 17..<19: tones = [0xE2C7EE, 0xFFA779]
        default: tones = [0x101D3D, 0x49577E]
        }
        return tones.map { Color(hex: $0) }
    }

    var body: some View {
        let asset = "Morning" + condition.prefix(1).uppercased() + String(condition.dropFirst()) + (night ? "Night" : "Day")
        ZStack {
            LinearGradient(colors: sky, startPoint: .top, endPoint: .bottom)
            GeometryReader { proxy in
                Image(asset).resizable().scaledToFill()
                    .frame(width: proxy.size.width, height: proxy.size.height, alignment: .top)
                    .clipped()
                    .opacity(0.52)
                    .mask(LinearGradient(colors: [.white, .white, .clear, .clear], startPoint: .top, endPoint: .bottom))
            }
            Canvas { context, size in
                draw(in: &context, size: size)
            }
            LinearGradient(stops: [
                .init(color: sky[0].opacity(0.84), location: 0),
                .init(color: sky[0].opacity(0.68), location: 0.4),
                .init(color: .clear, location: 0.69)
            ], startPoint: .top, endPoint: .bottom)
        }
    }

    private func draw(in context: inout GraphicsContext, size: CGSize) {
        let w = size.width
        let h = size.height
        guard w > 0, h > 0 else { return }
        let unit = min(w / 390, h / 660)
        let ink = Color(hex: night ? 0x101F38 : 0x255263)
        let leaf = condition == "snow" ? Color(hex: 0xE4F4FA) : Color(hex: night ? 0x284759 : 0x599487)
        let city = seed.isMultiple(of: 2)
        let window = seed % 4 >= 2
        let horizon = h * 0.83
        func rect(_ x: CGFloat, _ y: CGFloat, _ width: CGFloat, _ height: CGFloat, _ color: Color) {
            context.fill(Path(CGRect(x: x, y: y, width: width, height: height)), with: .color(color))
        }
        func oval(_ x: CGFloat, _ y: CGFloat, _ rx: CGFloat, _ ry: CGFloat, _ color: Color) {
            context.fill(Path(ellipseIn: CGRect(x: x-rx, y: y-ry, width: rx*2, height: ry*2)), with: .color(color))
        }

        if condition == "clear" || condition == "cloud" {
            let x = w * (seed % 8 < 4 ? 0.24 : 0.76)
            let r = 34 * unit
            oval(x, h * 0.63, r*1.6, r*1.6, .white.opacity(0.16))
            oval(x, h * 0.63, r, r, night ? .white : Color(hex: 0xFFF4C7))
        }

        // Two ridgelines recede behind the nearer skyline or park.
        for layer in 0...1 {
            var ridge = Path()
            ridge.move(to: CGPoint(x: 0, y: h))
            for i in 0...12 {
                let t = CGFloat(i) / 12
                let height = CGFloat((seed + i * 31 + layer * 7) % 17) / 220
                let base: CGFloat = layer == 0 ? 0.72 : 0.79
                let y = h * (base - height + 0.08 * sin(t * .pi))
                ridge.addLine(to: CGPoint(x: t*w, y: y))
            }
            ridge.addLine(to: CGPoint(x: w, y: h))
            ridge.closeSubpath()
            context.fill(ridge, with: .color(ink.opacity(layer == 0 ? 0.24 : 0.43)))
        }

        if city {
            let step = 32 * unit
            for i in 0...Int(w / step) {
                let x = CGFloat(i) * step
                let rows = 3 + (seed / 4 + i * 7) % 11
                let roof = horizon - CGFloat(rows) * 10 * unit
                rect(x, roof, step-2, horizon-roof, ink.opacity(i.isMultiple(of: 2) ? 0.88 : 0.64))
                for row in 0..<rows {
                    for col in 0..<3 where (row + col + i) % 3 != 0 {
                        let light = Color(hex: night ? 0xFFD98C : 0xC5EBF6)
                        rect(x + CGFloat(5+col*8)*unit, roof + CGFloat(4+row*10)*unit, 4*unit, 5*unit, light.opacity(0.68))
                    }
                }
            }
        }
        rect(0, horizon, w, h-horizon, ink)
        for i in 0..<32 {
            let x = CGFloat((i*37 + seed) % 100)/100 * w
            rect(x, horizon + CGFloat(i)*4*unit, CGFloat(10+i%6*7)*unit, unit, .white.opacity(0.19))
        }

        if condition == "fog" {
            let mist = Gradient(colors: [.clear, sky[0].opacity(0.62), .clear])
            context.fill(Path(CGRect(origin: .zero, size: size)), with: .linearGradient(
                mist, startPoint: CGPoint(x: 0, y: h*0.53), endPoint: CGPoint(x: 0, y: h)
            ))
        }
        if ["rain", "snow", "thunder"].contains(condition) {
            for i in 0..<150 {
                let x = CGFloat((i*73+seed)%157)/157 * w
                let y = CGFloat((i*i*13+i+seed)%211)/211 * h
                if condition == "snow" {
                    let r = CGFloat(i%3+1)*unit
                    oval(x, y, r, r, .white.opacity(0.88))
                } else {
                    var drop = Path()
                    drop.move(to: CGPoint(x: x, y: y))
                    drop.addLine(to: CGPoint(x: x-4*unit, y: y+14*unit))
                    context.stroke(drop, with: .color(.white.opacity(0.48)), lineWidth: unit)
                }
            }
        }

        if window {
            let sill = h - 46*unit
            rect(w*0.96, 0, 9*unit, sill, ink.opacity(0.65))
            rect(0, sill, w, h-sill, Color(hex: night ? 0x594549 : 0xBB805D))
            rect(0, sill, w, 7*unit, Color(hex: 0xF5CCA1))
            let x = w*0.18
            for i in -2...2 {
                let dx = CGFloat(i)*15*unit
                oval(x+dx, sill-56*unit+abs(dx)*0.6, 12*unit, 35*unit, i.isMultiple(of: 2) ? Color(hex: 0x408878) : Color(hex: 0x83B874))
            }
            rect(x-26*unit, sill-36*unit, 52*unit, 38*unit, Color(hex: 0xCE7352))
            rect(x-30*unit, sill-42*unit, 60*unit, 10*unit, Color(hex: 0xFFAD79))
        } else {
            oval(0, h, w*0.8, h*0.12, leaf)
            oval(w, h, w*0.55, h*0.07, leaf)
            for i in 0...4 {
                let x = w * CGFloat([0.04, 0.16, 0.25, 0.9, 0.99][i])
                let y = h * (i < 3 ? 0.93 : 0.97)
                let r = CGFloat(24+(seed+i*17)%22)*unit
                rect(x-3*unit, y-r*2, 6*unit, r*2, ink)
                oval(x, y-r*2, r, r*1.3, ink)
                oval(x-r*0.17, y-r*2.35, r*0.86, r, leaf)
            }
        }
    }
}
