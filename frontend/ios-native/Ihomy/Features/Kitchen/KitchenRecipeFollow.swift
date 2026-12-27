import AudioToolbox
import SwiftUI

struct KitchenGuideStart: Identifiable {
    let index: Int
    var media: String?
    var id: Int { index }
}

/// 手机打开清单时保留勾选和计时，平板常驻清单，横屏短窗口左右排列图片与做法。
struct KitchenRecipeFollow: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var phase
    let name: String
    let steps: [KitchenRecipeStep]
    let ingredients: [KitchenRecipeIngredient]
    let equipment: [KitchenRecipeEquipment]
    @State private var index: Int
    @State private var active: String?
    @State private var large = false
    @State private var showList = false
    @State private var zoom = false
    @State private var checked: Set<Int> = []
    @State private var layoutOwner = UUID()
    @State private var originalIdle: Bool?
    @State private var confirmExit = false
    @State private var timerIndex: Int?
    @State private var deadline: Date?
    @State private var left = 0

    init(name: String, steps: [KitchenRecipeStep], ingredients: [KitchenRecipeIngredient],
         equipment: [KitchenRecipeEquipment], start: KitchenGuideStart) {
        self.name = name
        self.steps = steps
        self.ingredients = ingredients
        self.equipment = equipment
        _index = State(initialValue: steps.indices.contains(start.index) ? start.index : 0)
        _active = State(initialValue: start.media)
    }

    private var palette: ThemePalette { env.theme.palette }
    private var step: KitchenRecipeStep { steps[index] }
    private var hasList: Bool { !ingredients.isEmpty || !equipment.isEmpty }

    var body: some View {
        GeometryReader { proxy in
            let short = proxy.size.height < 500
            let wide = proxy.size.width >= 720 && !short
            let pad: CGFloat = wide ? 22 : 12
            ZStack {
                VStack(spacing: short ? 3 : 12) {
                    header(wide)
                    HStack(alignment: .top, spacing: pad) {
                        if hasList && (wide || showList) {
                            prepList.frame(maxWidth: wide ? min(340, max(215, proxy.size.width * 0.30)) : .infinity)
                        }
                        if wide || !showList {
                            VStack(spacing: short ? 4 : 12) {
                                progress
                                content(short: short, height: proxy.size.height, wide: wide)
                                    .id(index)
                                if let timerIndex { countdown(timerIndex) }
                                controls
                            }
                            .frame(maxWidth: .infinity)
                        }
                    }
                }
                .padding(.horizontal, pad)
                .padding(.vertical, short ? 2 : 10)
                if zoom { enlargedPhoto }
            }
            .onChange(of: wide) { _, isWide in if isWide { showList = false } }
        }
        .background(palette.card.ignoresSafeArea())
        .foregroundStyle(palette.text)
        .onAppear {
            env.layout.holdRecipeShell(layoutOwner)
            if originalIdle == nil { originalIdle = UIApplication.shared.isIdleTimerDisabled }
            UIApplication.shared.isIdleTimerDisabled = true
        }
        .onDisappear {
            active = nil
            env.layout.releaseRecipeShell(layoutOwner)
            if let originalIdle { UIApplication.shared.isIdleTimerDisabled = originalIdle }
            originalIdle = nil
        }
        .task(id: deadline) {
            guard let end = deadline else { return }
            while !Task.isCancelled, deadline == end {
                tick()
                if left == 0 { break }
                try? await Task.sleep(for: .milliseconds(250))
            }
        }
        .onChange(of: phase) { _, next in if next == .active { tick() } }
        .alert("计时还未结束", isPresented: $confirmExit) {
            Button("继续跟做", role: .cancel) {}
            Button("结束计时并退出", role: .destructive) { dismiss() }
        }
    }

    private func header(_ wide: Bool) -> some View {
        HStack(spacing: 8) {
            action("退出") { close() }
            Text(name).font(wide ? .title2.bold() : .headline).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
            action(large ? "标准" : "大字", selected: large) { large.toggle() }
            if hasList && !wide {
                action(showList ? "回到步骤" : "用料", selected: showList) {
                    if !showList { active = nil }
                    showList.toggle()
                }
            }
        }
    }

    private var progress: some View {
        HStack(spacing: 12) {
            Text("第 \(index + 1) / \(steps.count) 步").font(.headline)
            ProgressView(value: Double(index + 1), total: Double(steps.count))
                .tint(palette.leafInk)
            if let heat = KitchenRecipeStep.heatNames[step.heat] {
                Label(heat, systemImage: "flame.fill").font(.headline)
                    .foregroundStyle(palette.isWarm ? palette.accent : palette.brand)
            }
        }
    }

    @ViewBuilder
    private func content(short: Bool, height: CGFloat, wide: Bool) -> some View {
        let visual = !step.image_url.isEmpty || !step.video_url.isEmpty
        if step.visualOnly && (step.image_url.isEmpty || step.video_url.isEmpty) {
            GeometryReader { area in
                visuals(area.size.height)
                    .frame(width: area.size.width, height: area.size.height)
            }
        } else {
            let imageHeight: CGFloat = min(420, max(118, height * (short ? 0.44 : 0.34)))
            ScrollView {
                if short && visual && !step.visualOnly {
                    HStack(alignment: .top, spacing: 16) {
                        visuals(imageHeight).frame(maxWidth: .infinity)
                        directions(wide).frame(maxWidth: .infinity, alignment: .leading)
                    }
                } else {
                    VStack(alignment: .leading, spacing: 16) {
                        if visual { visuals(imageHeight) }
                        directions(wide)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.vertical, 8)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private func visuals(_ height: CGFloat) -> some View {
        VStack(spacing: 10) {
            if !step.image_url.isEmpty {
                Button {
                    active = nil
                    zoom = true
                } label: {
                    RemoteImage(path: step.image_url, contentMode: .fit, thumbnail: false)
                        .frame(maxWidth: .infinity).frame(height: height)
                        .clipped()
                        .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 16))
                        .overlay(alignment: .bottomTrailing) {
                            Image(systemName: "arrow.up.left.and.arrow.down.right").padding(10)
                                .background(palette.card, in: Circle()).padding(8)
                        }
                }
                .buttonStyle(.plain)
                .accessibilityLabel("放大第 \(index + 1) 步照片")
            }
            if !step.video_url.isEmpty {
                KitchenStepPlayback(path: step.video_url, video: true, active: $active, height: height)
            }
        }
    }

    private var enlargedPhoto: some View {
        ZStack(alignment: .topTrailing) {
            palette.card.ignoresSafeArea()
            RemoteImage(path: step.image_url, contentMode: .fit, thumbnail: false)
                .frame(maxWidth: .infinity, maxHeight: .infinity).clipped()
                .accessibilityLabel("第 \(index + 1) 步照片")
                .onTapGesture { zoom = false }
            action("收起大图", selected: true) { zoom = false }.padding()
        }
    }

    private func directions(_ wide: Bool) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            if !step.content.isEmpty {
                Text(step.content).font(.system(size: large ? (wide ? 38 : 32) : (wide ? 29 : 23), weight: .semibold))
                    .lineSpacing(7)
                    .fixedSize(horizontal: false, vertical: true)
            }
            KitchenStepNotes(step: step, cooking: true, large: large)
            if !step.audio_url.isEmpty {
                KitchenStepPlayback(path: step.audio_url, video: false, active: $active)
            }
        }
    }

    private var prepList: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    Text("备料清单").font(.title3.bold())
                    Spacer()
                    Text("\(checked.count) / \(ingredients.count + equipment.count)").foregroundStyle(palette.textSecondary)
                }
                if !ingredients.isEmpty { Text("用料总量").font(.headline) }
                ForEach(Array(ingredients.enumerated()), id: \.offset) { i, item in
                    prepRow(i, name: item.name, amount: item.quantity + item.unit,
                            highlight: step.ingredients.contains { $0.name == item.name })
                }
                if !equipment.isEmpty { Text("厨具").font(.headline).padding(.top, 6) }
                ForEach(Array(equipment.enumerated()), id: \.offset) { i, item in
                    prepRow(ingredients.count + i, name: item.name)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(12)
        }
        .background(palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 18))
    }

    private func prepRow(_ i: Int, name: String, amount: String = "", highlight: Bool = false) -> some View {
        let done = checked.contains(i)
        return Button {
            if done { checked.remove(i) } else { checked.insert(i) }
        } label: {
            HStack(spacing: 8) {
                Image(systemName: done ? "checkmark.circle.fill" : "circle")
                Text(name).strikethrough(done)
                Spacer(minLength: 0)
                Text(amount).fontWeight(.semibold)
            }
            .font(.system(size: large ? 21 : 17))
            .foregroundStyle(highlight || done ? palette.leafInk : palette.text)
            .padding(.horizontal, 10)
            .frame(maxWidth: .infinity, minHeight: 50)
            .background(highlight ? palette.leafWash : palette.card, in: RoundedRectangle(cornerRadius: 12))
        }
        .buttonStyle(.plain)
        .accessibilityValue(done ? "已备好" : "未备好")
    }

    private var controls: some View {
        HStack(spacing: 8) {
            action("上一步", expanded: true) { move(-1) }
                .disabled(index == 0).opacity(index == 0 ? 0.45 : 1)
            if step.timer_seconds > 0 && timerIndex == nil {
                action("计时 " + kitchenStepClock(step.timer_seconds), selected: true, expanded: true) {
                    timerIndex = index
                    left = step.timer_seconds
                    deadline = Date().addingTimeInterval(Double(left))
                }
            }
            action(index + 1 < steps.count ? "下一步" : "做好了", prominent: true, expanded: true) { move(1) }
        }
    }

    private func countdown(_ owner: Int) -> some View {
        HStack(spacing: 6) {
            Text("第 \(owner + 1) 步" + (left == 0 ? "时间到" : ""))
                .font(.headline).foregroundStyle(palette.leafInk)
            Spacer(minLength: 0)
            if left > 0 {
                action((deadline == nil ? "继续 " : "暂停 ") + kitchenStepClock(left), selected: true) {
                    if deadline == nil { deadline = Date().addingTimeInterval(Double(left)) }
                    else { tick(); deadline = nil }
                }
            }
            action(left == 0 ? "知道了" : "取消", selected: true) {
                timerIndex = nil
                deadline = nil
                left = 0
            }
        }
        .padding(.horizontal, 8)
        .background(palette.leafWash, in: RoundedRectangle(cornerRadius: 14))
    }

    private func action(_ title: String, selected: Bool = false, prominent: Bool = false, expanded: Bool = false,
                        perform: @escaping () -> Void) -> some View {
        Button(action: perform) {
            Text(title)
                .font(.system(size: expanded ? 18 : 16, weight: .semibold)).monospacedDigit()
                .minimumScaleFactor(0.82)
                .padding(.horizontal, 9)
                .frame(minWidth: 44, maxWidth: expanded ? .infinity : nil, minHeight: expanded ? 56 : 46)
                .foregroundStyle(prominent ? palette.brandText : selected ? palette.leafInk : palette.text)
                .background(prominent ? palette.brand : selected ? palette.leafWash : palette.backgroundSecondary,
                            in: RoundedRectangle(cornerRadius: 14))
        }
        .buttonStyle(.plain)
    }

    private func tick() {
        guard let deadline else { return }
        left = kitchenStepTimeLeft(deadline, now: Date())
        if left == 0 {
            self.deadline = nil
            showList = false
            zoom = false
            confirmExit = false
            active = nil
            AudioServicesPlayAlertSound(1005)
        }
    }

    private func close() {
        if timerIndex != nil && left > 0 { confirmExit = true } else { dismiss() }
    }

    private func move(_ by: Int) {
        if index + by == steps.count { close(); return }
        guard steps.indices.contains(index + by) else { return }
        active = nil
        index += by
    }
}
