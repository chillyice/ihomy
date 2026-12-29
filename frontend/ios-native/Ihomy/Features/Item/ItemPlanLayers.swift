import SwiftUI

struct ItemPlanLayers: Codable {
    var style = 0
    var labels = true
    var furniture = true
    var captions = false
    var background = true
    var measurements = true
    var overview = true

    static func load(key: String) -> ItemPlanLayers {
        guard let data = UserDefaults.standard.data(forKey: key),
              let layers = try? JSONDecoder().decode(Self.self,from: data) else { return Self() }
        return layers
    }

    func save(key: String) {
        if let data = try? JSONEncoder().encode(self) { UserDefaults.standard.set(data,forKey: key) }
    }
}

struct ItemPlanLayerMenu: View {
    @Environment(AppEnvironment.self) private var env
    @Bindable var store: ItemStore
    let onOpenScene: () -> Void

    var body: some View {
        let palette = env.theme.palette
        HStack(spacing: 0) {
            if !store.editMode && store.floorReady {
                Button(action: onOpenScene) {
                    Label("实景 3D", systemImage: "cube")
                        .padding(.horizontal, 12).frame(minHeight: 44)
                }
            }
            IhomyMenu("图层") {
                ForEach(0..<(store.editMode ? 2 : 3), id: \.self) { index in
                    IhomyMenuButton { store.layers.style = index } label: {
                        let name = ["自然", "素描", "手绘"][index]
                        if store.layers.style == index { Label(name, systemImage: "checkmark") }
                        else { Text(name) }
                    }
                }
                layerOption("房间名称", $store.layers.labels)
                layerOption("家具名称", $store.layers.captions)
                if !store.editMode {
                    layerOption("家具", $store.layers.furniture)
                    layerOption("面积", $store.layers.measurements)
                }
                layerOption("参考底图", $store.layers.background)
                layerOption("缩略图", $store.layers.overview)
            } label: {
                Image(systemName: "square.3.layers.3d")
                    .frame(width: 44,height: 44).contentShape(Rectangle())
            }
            .accessibilityLabel("图层")
        }
        .font(.subheadline.weight(.semibold))
        .foregroundStyle(palette.brand)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(palette.border,lineWidth: 1))
    }

    private func layerOption(_ name: String, _ enabled: Binding<Bool>) -> some View {
        IhomyMenuButton {
            enabled.wrappedValue.toggle()
        } label: {
            Label(name, systemImage: enabled.wrappedValue ? "checkmark.square.fill" : "square")
        }
        .accessibilityAddTraits(enabled.wrappedValue ? .isSelected : [])
    }
}
