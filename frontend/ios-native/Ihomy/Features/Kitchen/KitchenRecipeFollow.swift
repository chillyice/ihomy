import AudioToolbox
import AVFoundation
import Combine
import SwiftUI

struct KitchenGuideStart: Identifiable {
    let index: Int
    var media: String?
    var restored: CookingState?
    var readOnStart = false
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
    private let recipeId: Int64
    private let dishScope: String
    private let switchDish: ((String) -> Bool)?
    private let resumeMic: Bool
    @State private var readOnAppear: Bool
    private let onSave: (CookingState) -> Void
    private let restoredStep: Int?
    @State private var index: Int
    @State private var active: String?
    @StateObject private var speech = KitchenRecipeSpeech()
    @StateObject private var probe = KitchenRecipeSpeech()
    @State private var answers = RecipeAnswers()
    @State private var output = false
    @State private var playID = UUID()
    @State private var help = false
    @State private var explained = false
    @State private var enableAfterHelp = false
    @State private var large = false
    @State private var showList = false
    @State private var zoom = false
    @State private var checked: Set<Int> = []
    @State private var layoutOwner = UUID()
    @State private var originalIdle: Bool?
    @State private var confirmExit = false
    @State private var timerIndex: Int?
    @State private var prepLead = 0
    @State private var deadline: Date?
    @State private var left = 0

    init(recipeId: Int64, scope: String, name: String, steps: [KitchenRecipeStep], ingredients: [KitchenRecipeIngredient],
         equipment: [KitchenRecipeEquipment], start: KitchenGuideStart, onSave: @escaping (CookingState) -> Void,
         resumeMic: Bool = false, switchDish: ((String) -> Bool)? = nil) {
        self.resumeMic = resumeMic
        _readOnAppear = State(initialValue: start.readOnStart)
        self.switchDish = switchDish
        self.onSave = onSave
        restoredStep = start.restored?.step
        if let state = start.restored {
            _checked = State(initialValue: Set(state.checked))
            _timerIndex = State(initialValue: state.owner >= 0 ? state.owner : nil)
            _prepLead = State(initialValue: state.lead)
            let end = Date(timeIntervalSince1970: Double(state.end) / 1000)
            let seconds = state.end > 0 ? kitchenStepTimeLeft(end, now: Date()) : state.left
            _left = State(initialValue: seconds)
            _deadline = State(initialValue: state.end > 0 && seconds > 0 ? end : nil)
        }
        self.recipeId = recipeId
        dishScope = scope
        self.name = name
        self.steps = steps
        self.ingredients = ingredients
        self.equipment = equipment
        _index = State(initialValue: steps.indices.contains(start.index) ? start.index : 0)
        _active = State(initialValue: start.media)
        _output = State(initialValue: start.media != nil)
    }

    private var palette: ThemePalette { env.theme.palette }
    private var snapshot: CookingState {
        CookingState(step: index, checked: checked.sorted(), owner: timerIndex ?? -1,
                     end: deadline.map { Int64(($0.timeIntervalSince1970 * 1000).rounded()) } ?? 0,
                     left: deadline == nil ? left : 0, lead: prepLead)
    }

    private var step: KitchenRecipeStep { steps[index] }
    private var hasList: Bool { !ingredients.isEmpty || !equipment.isEmpty }

    var body: some View {
        GeometryReader { proxy in
            let short = proxy.size.height < 500
            let wide = proxy.size.width >= 720 && !short
            let inline = proxy.size.width >= 680 || (short && proxy.size.width >= 500)
            let replaceTitle = short && inline && proxy.size.width < 740
            let pad: CGFloat = wide ? 22 : 12
            ZStack {
                VStack(spacing: short ? 3 : 12) {
                    header(wide, inline: inline, replaceTitle: replaceTitle)
                    if !inline { voiceControls }
                    if !speech.notice.isEmpty {
                        Text(speech.notice).font(.subheadline.weight(.medium)).foregroundStyle(palette.leafInk)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    HStack(alignment: .top, spacing: pad) {
                        if hasList && (wide || showList) {
                            prepList.frame(maxWidth: wide ? min(340, max(215, proxy.size.width * 0.30)) : .infinity)
                        }
                        if wide || !showList {
                            VStack(spacing: short ? 4 : 12) {
                                progress
                                content(short: short, height: proxy.size.height, wide: wide)
                                    .id(playID)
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
        #if IHOMY_WATCH
        .onChange(of: snapshot, initial: true) { _, _ in publishGuide() }
        .onChange(of: watchAvailable) { _, _ in publishGuide() }
        .onDisappear { FamilyWatchLink.shared.leaveGuide(layoutOwner) }
        #endif
        .onChange(of: snapshot) { old, state in
            if old.end > 0, state.end == 0, state.left == 0, old.owner == state.owner,
               old.checked == state.checked, old.step == state.step { return }
            onSave(state)
        }
        .onAppear {
            if resumeMic && phase == .active { speech.startMic() }
            if (restoredStep ?? 0) != index { onSave(snapshot) }
            if phase == .active { speech.resume(); probe.resume() }
            updateBlock()
            readTaggedStepIfReady()
            env.layout.holdRecipeShell(layoutOwner)
            if originalIdle == nil { originalIdle = UIApplication.shared.isIdleTimerDisabled }
            UIApplication.shared.isIdleTimerDisabled = true
        }
        .onDisappear {
            probe.release()
            speech.release()
            active = nil
            env.layout.releaseRecipeShell(layoutOwner)
            if let originalIdle { UIApplication.shared.isIdleTimerDisabled = originalIdle }
            originalIdle = nil
        }
        .task {
            var announced = Set<String>()
            while !Task.isCancelled {
                do { try await Task.sleep(for: .seconds(1)) } catch { return }
                guard phase == .active, speech.canPrompt else { continue }
                let now = KitchenDishTasks.now
                guard let due = KitchenDishTasks.list(dishScope, now: now).first(where: {
                    $0.id != recipeId && (now - 60000...now).contains($0.end) && !announced.contains($0.notificationID)
                }) else { continue }
                announced.insert(due.notificationID)
                speech.message(due.label(now))
                if speech.reading || speech.microphone { speech.say(due.label(now)) }
            }
        }
        .task(id: deadline) {
            guard let end = deadline else { return }
            while !Task.isCancelled, deadline == end {
                tick(allowPreparation: true)
                if left == 0 { break }
                try? await Task.sleep(for: .milliseconds(250))
            }
        }
        .onChange(of: phase) { _, next in
            if next == .active {
                speech.resume()
                probe.resume()
                tick()
                readTaggedStepIfReady()
            } else {
                probe.leaveForeground(background: next == .background)
                speech.leaveForeground(background: next == .background)
            }
        }
        .onChange(of: index) { _, _ in answers.reset() }
        .onChange(of: speech.microphone) { _, _ in answers.reset() }
        .onChange(of: speech.event) { _, event in
            if let event, speech.microphone, phase == .active, !output, !zoom, !help, !confirmExit { handle(event.command) }
        }
        .onChange(of: zoom || help || confirmExit) { _, _ in updateBlock() }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.interruptionNotification)) { note in
            if let type = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
               type == AVAudioSession.InterruptionType.began.rawValue {
                probe.stopMic()
                speech.stopMic()
                speech.stopSpeech()
            }
        }
        .sheet(isPresented: $help, onDismiss: {
            probe.stopMic()
            updateBlock()
            if enableAfterHelp {
                enableAfterHelp = false
                explained = true
                speech.startMic()
            }
        }) { voiceHelp }
        .alert("计时还未结束", isPresented: $confirmExit) {
            Button("继续跟做", role: .cancel) {}
            Button("完成并结束计时", role: .destructive) { finish() }
        }
    }

    private func header(_ wide: Bool, inline: Bool, replaceTitle: Bool) -> some View {
        HStack(spacing: 8) {
            action("暂离") { close() }
            if !replaceTitle {
                Text(name).font(wide ? .title2.bold() : .headline).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
            }
            if inline { voiceControls.frame(maxWidth: replaceTitle ? .infinity : 340) }
            action(large ? "标准" : "大字", selected: large) { large.toggle() }
            if hasList && !wide {
                action(showList ? "回到步骤" : "用料", selected: showList) {
                    if !showList { play(nil) }
                    showList.toggle()
                }
            }
        }
    }

    private var voiceControls: some View {
        HStack(spacing: 8) {
            let reading = speech.reading || speech.speaking
            let readTitle = speech.speaking ? "朗读中" : speech.reading ? "朗读已开" : "朗读步骤"
            let micTitle = speech.listening ? (speech.noisy ? "小厨在听" : "正在听") : speech.microphone ? "语音已开" : speech.requesting ? "授权中" : "语音控制"
            voiceButton(readTitle, icon: "speaker.wave.2", selected: reading) {
                if reading {
                    speech.reading = false
                    speech.stopSpeech()
                } else { handle(.read) }
            }
            .accessibilityLabel(reading ? "停止朗读" : "朗读步骤")
            voiceButton(micTitle, icon: speech.microphone ? "mic.fill" : "mic", selected: speech.microphone) {
                if speech.microphone { speech.stopMic() }
                else {
                    play(nil)
                    if explained { speech.startMic() } else { help = true }
                }
            }
            .disabled(speech.requesting)
            .accessibilityLabel(speech.microphone ? "关闭麦克风" : "语音控制")
            .accessibilityValue(micTitle)
            action("口令") { play(nil); help = true }
        }
    }

    private func voiceButton(_ title: String, icon: String, selected: Bool, perform: @escaping () -> Void) -> some View {
        Button(action: perform) {
            Label(title, systemImage: icon)
                .font(.system(size: 16, weight: .semibold)).lineLimit(1).minimumScaleFactor(0.75)
                .frame(maxWidth: .infinity, minHeight: 46)
                .foregroundStyle(selected ? palette.leafInk : palette.text)
                .background(selected ? palette.leafWash : palette.backgroundSecondary, in: RoundedRectangle(cornerRadius: 14))
        }
        .buttonStyle(.plain)
    }

    private var testing: Bool { probe.requesting || probe.microphone }

    @ViewBuilder private var trialPanel: some View {
        if testing, let sample = probe.trial, !sample.finished {
            Text(!probe.listening ? "准备收音…" : sample.round == 0 ? "先保持安静 6 秒，让厨房声音继续" : "第 \(sample.round) / 3 句，照着说")
            if sample.round > 0 {
                Text((probe.noisy ? "小厨，" : "") + ["", "下一步", "读用料", "计时三分钟"][sample.round])
                    .font(.title.bold()).foregroundStyle(palette.leafInk)
            }
            Text("只做识别，不会翻步或计时。试音结束自动关麦。")
        } else {
            if let sample = probe.trial, sample.finished {
                Text("试音完成 · \(probe.noisy ? "嘈杂模式" : "普通模式")\n正确 \(sample.hits)/3　听错 \(sample.wrong)　未识别 \(sample.misses)　环境误触 \(sample.ambient)")
                    .font(.headline).foregroundStyle(palette.leafInk)
                if sample.hits < 3 || sample.ambient > 0 { Text("靠近设备，避开风口和水槽，再试一次。") }
            }
            if !probe.notice.isEmpty { Text(probe.notice) }
            action(probe.trial?.finished == true ? "重新试音" : "厨房试音 · 3 句", expanded: true) {
                probe.startTrial(withPrefix: speech.noisy)
            }
        }
    }

    private var voiceHelp: some View {
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Label("语音跟做", systemImage: "mic.fill").font(.title2.bold())
                    if !testing { Toggle("嘈杂模式", isOn: $speech.noisy).font(.headline) }
                    if !speech.microphone { trialPanel }
                    if !testing {
                        Text(speech.noisy
                             ? "听到朗读结束后说“小厨，下一步”。关闭语音不用加“小厨”。"
                             : "看到“正在听”就能说口令。厨房嘈杂时可开启嘈杂模式。")
                        VStack(alignment: .leading, spacing: 8) {
                            Text("上一步　下一步　再读一遍")
                            Text("读用料　计时三分钟　关闭语音")
                            DisclosureGroup("更多口令") {
                                VStack(alignment: .leading, spacing: 8) {
                                    Text("刚才做到哪一步了？　下一步准备什么？")
                                    Text("盐放多少？　鸡蛋什么时候放？")
                                    Text("下一步怎么做？（只预读）　跳到第三步")
                                    Text("全部用料　播放原声　播放视频")
                                    Text("开始计时　还剩多久　暂停计时")
                                    Text("继续计时　取消计时　停止朗读　继续朗读")
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(.top, 8)
                            }
                        }
                        .font(.body.weight(.semibold))
                        .padding(12).frame(maxWidth: .infinity, alignment: .leading)
                        .foregroundStyle(palette.leafInk)
                        .background(palette.leafWash, in: RoundedRectangle(cornerRadius: 14))
                        Text("播放时暂停收音，切到后台或 3 分钟无口令后关麦。")
                            .font(.subheadline).foregroundStyle(palette.textSecondary)
                    }
                    Text("语音服务可能联网。ihomy 不保存口令，单独朗读无需开麦。")
                        .font(.subheadline).foregroundStyle(palette.textSecondary)
                }
                .padding(22)
            }
            HStack {
                if testing { action("结束试音") { probe.stopMic() } }
                else { action(speech.microphone ? "回到跟做" : "暂不开启") { help = false } }
                if !speech.microphone && !testing {
                    action("开启语音控制", prominent: true) { enableAfterHelp = true; help = false }
                }
            }
            .frame(maxWidth: .infinity, alignment: .trailing).padding(14)
        }
        .background(palette.card.ignoresSafeArea())
        .foregroundStyle(palette.text)
        .presentationDetents([.height(580), .large])
        .presentationDragIndicator(.visible)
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
                    let textFirst = height <= 700 && !step.visualOnly && active != step.video_url
                    VStack(alignment: .leading, spacing: 16) {
                        if textFirst { directions(wide) }
                        if visual { visuals(imageHeight) }
                        if !textFirst { directions(wide) }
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
                    play(nil)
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
                playback(path: step.video_url, video: true, height: height)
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
                playback(path: step.audio_url, video: false, height: 0)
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
                    changeTimer(.start(step.timer_seconds))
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
                    changeTimer(deadline == nil ? .resume : .pause)
                }
            }
            action(left == 0 ? "知道了" : "取消", selected: true) {
                changeTimer(.cancel)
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

    private func updateBlock() {
        speech.block(output || zoom || help || confirmExit)
    }

    private func play(_ path: String?) {
        if path != nil && (active == path || path == step.video_url) { playID = UUID() }
        active = path
        output = path != nil
        updateBlock()
    }

    private func playback(path: String, video: Bool, height: CGFloat) -> some View {
        KitchenStepPlayback(path: path, video: video, active: Binding(get: { active }, set: { play($0) }),
                            height: height, onOutput: { playing in
            guard active == path else { return }
            output = playing
            updateBlock()
        })
    }

    // A cold launch from the system banner can present the guide before the scene is active.
    private func readTaggedStepIfReady() {
        guard readOnAppear, phase == .active, !resumeMic else { return }
        readOnAppear = false
        speech.reading = true
        readStep()
    }

    private func readStep() {
        showList = false
        play(nil)
        let current = step
        speech.say(KitchenPrompts.step(current, index: index, total: steps.count)) {
            if current.content.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !current.audio_url.isEmpty {
                self.play(current.audio_url)
            }
        }
    }

    private func handle(_ command: KitchenCookCommand) {
        if case .ask(let question) = command {
            speech.say(answers.answer(question, steps: steps, index: index, all: ingredients))
            return
        }
        answers.reset()
        switch command {
        case .ask: break
        case .switchDish(let target):
            if switchDish?(target) != true { speech.say("请说出今日菜单中的完整菜名") }
        case .dishes:
            let now = KitchenDishTasks.now
            let rows = KitchenDishTasks.list(dishScope, now: now)
            speech.say(rows.isEmpty ? "没有菜品在计时" : rows.prefix(3).map { $0.label(now, spoken: true) }.joined(separator: "。"))
        case .progress:
            let remaining = deadline.map { kitchenStepTimeLeft($0, now: Date()) } ?? left
            speech.say(KitchenPrompts.progress(steps, index: index, owner: timerIndex, left: remaining, running: deadline != nil))
        case .prepare:
            speech.say(KitchenPrompts.preparation(steps, after: index)
                       ?? (index == steps.count - 1 ? "已经是最后一步" : "下一步没有单独列出食材"))
        case .next:
            if index == steps.count - 1 { speech.say("已经是最后一步") } else { move(1) }
        case .previous:
            if index == 0 { speech.say("已经是第一步") } else { move(-1) }
        case .step(let number):
            if (1...steps.count).contains(number) { move(number - 1 - index) }
            else { speech.say("这道菜共有\(steps.count)步") }
        case .read:
            speech.reading = true
            readStep()
        case .repeatStep: readStep()
        case .ingredients, .all:
            let all = command == .all || step.ingredients.isEmpty
            speech.say(KitchenPrompts.food(all ? ingredients : step.ingredients, all: all))
        case .audio, .video:
            let video = command == .video
            let path = video ? step.video_url : step.audio_url
            if path.isEmpty { speech.say(video ? "本步没有视频" : "本步没有录音") }
            else {
                showList = false
                play(path)
            }
        case .mute:
            speech.reading = false
            speech.say("已关闭自动朗读")
        case .micOff:
            speech.stopMic()
            speech.say("麦克风已关闭")
        case .help:
            speech.say(speech.noisy ? "可以问，小厨哪个菜快好了，小厨刚才做到哪一步了，小厨下一步准备什么，小厨盐放多少，小厨鸡蛋什么时候放，小厨下一步怎么做。说小厨下一步才会翻步。关闭语音可以直接说。" : "可以说，上一步，下一步，再读一遍，读用料，开始计时，还剩多久，或者关闭语音")
        case .start, .pause, .resume, .cancel, .time, .acknowledge:
            let wasRunning = deadline != nil
            tick()
            if wasRunning && left == 0 { return }
            let reply = KitchenPrompts.timer(command, suggested: step.timer_seconds, owner: timerIndex,
                                              left: left, running: deadline != nil)
            if let change = reply.change { changeTimer(change) }
            speech.say(reply.message)
        }
    }

    #if IHOMY_WATCH
    private var watchAvailable: Bool {
        FamilyWatchLink.shared.enabled && phase == .active && !help && !zoom && !confirmExit &&
        !output && KitchenDishTasks.scope(env) == dishScope &&
        !env.appLock.requiresLock(for: env.session.user?.id)
    }

    private func publishGuide() {
        let link = FamilyWatchLink.shared
        guard watchAvailable else { link.leaveGuide(layoutOwner); return }
        let original = snapshot
        let text = step.content.trimmingCharacters(in: .whitespacesAndNewlines)
        let guide = WristKitchen(name: String(name.prefix(48)), step: index + 1, total: steps.count,
                                 instruction: text.isEmpty ? "请在手机查看图文步骤" : String(text.prefix(240)),
                                 timerStep: timerIndex.map { $0 + 1 }, end: deadline,
                                 paused: deadline == nil && left > 0 ? left : nil)
        link.follow(FamilyWatchGuide(owner: layoutOwner, content: guide) { action in
            guard watchAvailable, original == snapshot, guide.accepts(action, now: Date()) else { return false }
            switch action {
            case .previous: move(-1)
            case .next: move(1)
            case .cancel: changeTimer(.cancel)
            case .extend:
                guard timerIndex != nil else { return false }
                if let end = deadline {
                    guard end.timeIntervalSinceNow > 0, end.timeIntervalSinceNow <= 21_540 else { return false }
                    deadline = end.addingTimeInterval(60)
                    tick()
                } else {
                    guard (1...21_540).contains(left) else { return false }
                    left += 60
                }
            default: return false
            }
            return true
        }, env: env)
    }
    #endif

    private func changeTimer(_ command: KitchenCookCommand) {
        switch command {
        case .start(let seconds):
            timerIndex = index
            left = seconds ?? step.timer_seconds
            prepLead = KitchenPrompts.preparationLead(left)
            deadline = Date().addingTimeInterval(Double(left))
        case .pause:
            tick()
            deadline = nil
        case .resume:
            deadline = Date().addingTimeInterval(Double(left))
        case .cancel:
            prepLead = 0
            timerIndex = nil
            deadline = nil
            left = 0
        default: break
        }
    }

    private func tick(allowPreparation: Bool = false) {
        guard let deadline else { return }
        left = kitchenStepTimeLeft(deadline, now: Date())
        if allowPreparation, left >= 10, left <= prepLead, timerIndex == index, speech.canPrompt {
            prepLead = 0
            if let prep = KitchenPrompts.preparation(steps, after: index) {
                let hint = "还剩\(KitchenPrompts.duration(left))，\(prep)"
                speech.message(hint)
                if speech.reading { speech.say(hint) }
            }
        }
        if left == 0 {
            self.deadline = nil
            showList = false
            zoom = false
            confirmExit = false
            enableAfterHelp = false
            help = false
            play(nil)
            AudioServicesPlayAlertSound(1005)
            if let timerIndex, speech.reading || speech.microphone {
                speech.say("\(name)，第\(timerIndex + 1)步，时间到")
            }
        }
    }

    private func close() {
        dismiss()
    }

    private func finish() {
        onSave(CookingState(step: -1))
        dismiss()
    }

    private func move(_ by: Int) {
        if index + by == steps.count {
            if timerIndex != nil && left > 0 { play(nil); confirmExit = true } else { finish() }
            return
        }
        guard steps.indices.contains(index + by) else { return }
        speech.block(true)
        showList = false
        play(nil)
        index += by
        playID = UUID()
        if speech.reading { readStep() }
    }
}
