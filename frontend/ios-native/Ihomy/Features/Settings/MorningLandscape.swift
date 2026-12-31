import SwiftUI
import UIKit

struct MorningLandscape: View {
    let condition: String
    let hour: Int
    let seed: Int

    private var night: Bool { hour < 5 || hour >= 19 }
    @State private var photo: UIImage?

    private var vista: String {
        switch condition {
        case "snow": return night ? "city" : "alpine"
        case "rain", "thunder": return night || seed.isMultiple(of: 2) ? "canal" : "tea"
        case "fog", "overcast": return night ? "canal" : "tea"
        default:
            if night { return "beacon" }
            if hour < 8 || hour >= 17 { return "coast" }
            return seed.isMultiple(of: 2) ? "lake" : "rail"
        }
    }

    var body: some View {
        let asset = "Morning" + condition.prefix(1).uppercased() + String(condition.dropFirst()) + (night ? "Night" : "Day")
        let shade = Color(hex: night ? 0x061328 : (hour < 8 || hour >= 17 ? 0x352439 : 0x09233B))
        ZStack {
            shade
            GeometryReader { proxy in
                let background = photo.map { Image(uiImage: $0) } ?? Image(asset)
                background.resizable().scaledToFill()
                    .frame(width: proxy.size.width, height: proxy.size.height)
                    .clipped()
            }
            if night && vista == "canal" { Color(hex: 0x061535).opacity(0.35) }
            if ["rain", "snow", "thunder"].contains(condition) {
                Canvas { context, size in
                    drawPrecipitation(in: &context, size: size)
                }
            }
            LinearGradient(stops: [
                .init(color: shade.opacity(0.76), location: 0),
                .init(color: shade.opacity(0.65), location: 0.39),
                .init(color: .clear, location: 0.61)
            ], startPoint: .top, endPoint: .bottom)
        }
        .task(id: vista) {
            let path = Bundle.main.path(forResource: vista, ofType: "webp", inDirectory: "vistas")
            photo = path.flatMap { UIImage(contentsOfFile: $0) }
        }
    }

    private func drawPrecipitation(in context: inout GraphicsContext, size: CGSize) {
        let unit = min(size.width / 390, size.height / 660)
        for i in 0..<150 {
            let x = CGFloat((i * 73 + seed) % 157) / 157 * size.width
            let y = CGFloat((i * i * 13 + i + seed) % 211) / 211 * size.height
            if condition == "snow" {
                let r = CGFloat(i % 3 + 1) * unit
                let flake = CGRect(x: x - r, y: y - r, width: r * 2, height: r * 2)
                context.fill(Path(ellipseIn: flake), with: .color(.white.opacity(0.72)))
            } else {
                var drop = Path()
                drop.move(to: CGPoint(x: x, y: y))
                drop.addLine(to: CGPoint(x: x - 4 * unit, y: y + 14 * unit))
                context.stroke(drop, with: .color(.white.opacity(0.4)), lineWidth: unit)
            }
        }
    }
}
