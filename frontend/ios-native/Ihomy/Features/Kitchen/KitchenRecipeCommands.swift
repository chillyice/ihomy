import Foundation

struct KitchenTrial: Equatable {
    private(set) var round = 0
    private(set) var hits = 0
    private(set) var wrong = 0
    private(set) var misses = 0
    private(set) var ambient = 0
    var finished: Bool { round == 4 }

    mutating func record(_ command: KitchenCookCommand?) {
        guard !finished else { return }
        if round == 0 {
            if command == nil { round = 1 } else { ambient += 1 }
            return
        }
        let expected: [KitchenCookCommand] = [.next, .ingredients, .start(180)]
        if command == nil { misses += 1 }
        else if command == expected[round - 1] { hits += 1 }
        else { wrong += 1 }
        round += 1
    }
}

/// 仅保存本次跟做的上一个动作。没有置信度时仍按完整口令和时间间隔判断。
struct KitchenCommandFilter {
    private var last: KitchenCookCommand?
    private var acceptedAt: TimeInterval = 0

    private var lastRetry: TimeInterval?
    private(set) var retry = false

    mutating func accept(_ text: String, noisy: Bool, confidence: Float?, now: TimeInterval, alternatives: [String] = []) -> KitchenCookCommand? {
        retry = false
        guard text.count <= 80 else { return nil }
        func strip(_ value: String) -> String {
            value.replacingOccurrences(of: #"^\s*小\s*厨[\s，,。！？!、]*"#, with: "", options: .regularExpression)
        }
        let phrase = strip(text)
        if !noisy { return KitchenCookCommand.parse(phrase) }
        let addressed = phrase != text
        let body = addressed ? phrase : text.replacingOccurrences(of: #"^\s*小\s*[初出橱楚][\s，,。！？!、]*"#, with: "", options: .regularExpression)
        guard let command = KitchenCookCommand.parse(body) else { return nil }
        if command == .micOff { return KitchenCookCommand.parse(phrase) }
        guard body != text else { return nil }
        // 只允许候选印证称呼，不替换主结果的动作或数字。
        let veto = alternatives.prefix(2).contains { $0.count <= 80 && strip($0) != $0 && strip($0).hasPrefix("不") }
        let others = alternatives.prefix(2).compactMap { value -> KitchenCookCommand? in
            guard value.count <= 80 else { return nil }
            let candidate = strip(value)
            return candidate != value ? KitchenCookCommand.parse(candidate) : nil
        }
        guard addressed || others.contains(command) else { return nil }
        if command == last, now - acceptedAt < 1.8 { return nil }
        if (confidence.map { $0 > 0 && $0 < 0.55 } ?? false) || veto || others.contains(where: { $0 != command }) {
            if lastRetry.map({ now - $0 >= 8 }) ?? true {
                retry = true
                lastRetry = now
            }
            return nil
        }
        last = command
        acceptedAt = now
        return command
    }
}

/// 只处理完整口令，不从一句话中提取局部匹配，也不提交识别内容。
struct RecipeQuestion: Equatable {
    enum Kind { case preview, whenUsed, amount, total, current }
    let kind: Kind
    let name: String

    static func parse(_ text: String) -> Self? {
        let body = text.replacingOccurrences(of: #"^(?:请问|问一下|告诉我|问)?(?:那|那么)?(?:刚才说的|刚才说|刚才|刚刚说)?"#, with: "", options: .regularExpression)
            .replacingOccurrences(of: #"(?:呢|啊|呀|来着)$"#, with: "", options: .regularExpression)
        if body.range(of: #"^(?:(?:下一步|下1步|接下来|然后)(?:该|要)?(?:怎么做|做什么|干什么|怎么办|怎么弄)|后面怎么做)$"#, options: .regularExpression) != nil {
            return Self(kind: .preview, name: "")
        }
        let total = #"一共|总共|总量|整道菜"#
        let current = #"这一步|这步|本步|现在"#
        let kind: Kind = body.range(of: total, options: .regularExpression) != nil ? .total :
            body.range(of: current, options: .regularExpression) != nil ? .current : .amount
        let words = body.replacingOccurrences(of: total, with: "", options: .regularExpression)
            .replacingOccurrences(of: current, with: "", options: .regularExpression)
        if words.range(of: #"^(?:它)?(?:什么时候|第几步|哪一步)(?:放|加|用)$"#, options: .regularExpression) != nil {
            return Self(kind: .whenUsed, name: "")
        }
        if words.range(of: #"^(?:它)?(?:要|应该)?(?:放|用|加)?多少$"#, options: .regularExpression) != nil {
            return Self(kind: kind, name: "")
        }
        for (pattern, intent) in [(Self.whenPattern, Kind.whenUsed), (Self.amountPattern, kind)] {
            if let match = pattern?.firstMatch(in: words, range: NSRange(words.startIndex..., in: words)) {
                for i in 1...2 {
                    if let range = Range(match.range(at: i), in: words) {
                        return Self(kind: intent, name: String(words[range]))
                    }
                }
            }
        }
        return nil
    }

    private static let whenPattern = try? NSRegularExpression(pattern: #"^(?:([一-龥a-zA-Z0-9]{1,16}?)(?:要|应该|是)?(?:什么时候|何时|第几步|在哪一步|哪一步)(?:再)?(?:放入|加入|放|加|下锅|下|用)|(?:什么时候|何时|第几步|在哪一步|哪一步)(?:再)?(?:放入|加入|放|加|下)([一-龥a-zA-Z0-9]{1,16}))$"#)
    private static let amountPattern = try? NSRegularExpression(pattern: #"^(?:([一-龥a-zA-Z0-9]{1,16}?)(?:的用量是|的用量|需要|应该|要|得|该|用)?(?:放入|加入|放|加|用|准备)?(?:多少|几克|几个|几勺|几毫升)|(?:需要|应该|要|得|该)?(?:放入|加入|放|加|用|准备)?(?:多少|几克|几个|几勺|几毫升)([一-龥a-zA-Z0-9]{1,16}))$"#)
}

final class RecipeAnswers {
    private var last = ""
    func reset() { last = "" }

    func answer(_ q: RecipeQuestion, steps: [KitchenRecipeStep], index: Int, all: [KitchenRecipeIngredient]) -> String {
        if q.kind == .preview {
            reset()
            return steps.indices.contains(index + 1)
                ? KitchenPrompts.step(steps[index + 1], index: index + 1, total: steps.count) : "已经是最后一步"
        }
        let name = q.name.isEmpty ? last : q.name
        reset()
        guard !name.isEmpty else { return "想问哪种食材？请说出食材名" }
        func matches(_ item: KitchenRecipeIngredient) -> Bool {
            item.name.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() == name.lowercased()
        }
        let uses = steps.indices.filter { steps[$0].ingredients.contains(where: matches) }
        let totals = all.filter(matches)
        guard !uses.isEmpty || !totals.isEmpty else { return "用料表里没有找到这项食材" }
        last = name
        func hasAmount(_ item: KitchenRecipeIngredient) -> Bool {
            !item.quantity.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        }
        func amount(_ items: [KitchenRecipeIngredient]) -> String {
            items.filter(matches).map { hasAmount($0) ? $0.quantity + $0.unit : "用量未注明" }.joined(separator: "、")
        }
        if q.kind == .whenUsed {
            if !uses.isEmpty { return name + "，" + uses.map { "第\($0 + 1)步用到" }.joined(separator: "，") }
            let mentioned = steps.indices.filter { steps[$0].content.contains(name) }
            if mentioned.isEmpty { return "菜谱没写\(name)在哪一步放" }
            return name + "在" + mentioned.map { "第\($0 + 1)步" }.joined(separator: "、") + "的文字里提到"
        }
        if q.kind != .total, uses.contains(index), steps[index].ingredients.contains(where: { matches($0) && hasAmount($0) }) {
            return "本步用" + name + amount(steps[index].ingredients)
        }
        let total = totals.contains(where: hasAmount) ? "整道菜用" + name + amount(totals) : ""
        if q.kind == .total { return total.isEmpty ? "菜谱没写\(name)的总用量" : total }
        if q.kind == .current || uses.contains(index) {
            return "本步没写\(name)的用量" + (total.isEmpty ? "" : "。" + total)
        }
        if !total.isEmpty { return total }
        if uses.isEmpty { return "菜谱没写\(name)的总用量" }
        return name + "，" + uses.map { "第\($0 + 1)步，" + amount(steps[$0].ingredients) }.joined(separator: "，")
    }
}

enum KitchenCookCommand: Equatable {
    case ask(RecipeQuestion), progress, prepare, dishes, switchDish(String)
    case next, previous, step(Int), repeatStep, ingredients, all, audio, video
    case start(Int?), pause, resume, cancel, time, acknowledge, read, mute, micOff, help

    static func parse(_ transcript: String) -> Self? {
        guard transcript.count <= 80 else { return nil }
        var text = transcript.applyingTransform(.fullwidthToHalfwidth, reverse: false) ?? transcript
        guard text.range(of: #"[0-9][\s,，、､]+[0-9]"#, options: .regularExpression) == nil else { return nil }
        text = text.filter { !$0.isWhitespace && !"，,、､".contains($0) }
            .trimmingCharacters(in: CharacterSet(charactersIn: "。｡.！!？?；;"))
            .replacingOccurrences(of: #"^(?:请|麻烦)?(?:帮我|给我)?"#, with: "", options: .regularExpression)
        if text.hasSuffix("吧") { text.removeLast() }
        let prompt = text.replacingOccurrences(of: #"^问|(?:呢|呀|啊)$"#, with: "", options: .regularExpression)
        for prefix in ["切换到", "切到"] where prompt.hasPrefix(prefix) {
            let target = String(prompt.dropFirst(prefix.count))
            if (1...40).contains(target.count) { return .switchDish(target) }
        }
        if prompt.range(of: #"^(?:哪(?:个|道|些)菜(?:快好|快到时间|该处理|好|到时间)了?|(?:现在)?(?:有哪些菜在计时|所有计时|查看计时|几个菜在计时))$"#, options: .regularExpression) != nil { return .dishes }
        if prompt.range(of: #"^(?:(?:我)?(?:刚才|刚刚|现在|目前)?(?:我)?(?:已经)?(?:做到|到|做到了|到了)(?:哪|哪儿|哪里|哪步|哪一步|第几步)(?:了|啦)?|(?:我)?(?:现在|目前)(?:是|在)?(?:第几步|哪一步)(?:了)?|(?:当前|现在的|刚才的)?进度(?:怎么样了)?)$"#, options: .regularExpression) != nil { return .progress }
        if prompt.range(of: #"^(?:(?:下一步|下1步|接下来)(?:要|该|需要|得)?(?:提前)?(?:准备|备好|用)(?:什么|哪些)(?:食材|材料|用料)?)$"#, options: .regularExpression) != nil { return .prepare }
        if let q = RecipeQuestion.parse(text) { return .ask(q) }
        switch text {
        case "下一步", "下1步", "下步", "继续下一步", "下一个步骤": return .next
        case "上一步", "上1步", "上步", "回到上一步", "前一步": return .previous
        case "再来一遍", "再读一遍", "再读1遍", "再说一遍", "再听一遍", "重复", "重复这一步", "重读", "重听", "读这一步", "朗读这一步": return .repeatStep
        case "用料", "读用料", "本步用料", "读本步用料", "读材料", "需要什么材料", "需要哪些材料": return .ingredients
        case "全部用料", "读全部用料", "所有用料", "全部材料", "读全部材料": return .all
        case "播放原声", "播放语音", "播放录音", "播放讲解", "听原声": return .audio
        case "播放视频", "看视频": return .video
        case "开始计时", "开始倒计时", "计时": return .start(nil)
        case "暂停计时", "暂停倒计时": return .pause
        case "恢复计时", "继续计时", "继续倒计时": return .resume
        case "取消计时", "取消倒计时", "停止计时": return .cancel
        case "还剩多久", "还要多久", "还有多久", "还剩多少时间", "剩余时间": return .time
        case "知道了", "收到": return .acknowledge
        case "开启朗读", "继续朗读", "开始朗读", "朗读步骤": return .read
        case "关闭朗读", "暂停朗读", "停止朗读": return .mute
        case "关闭语音", "关闭麦克风", "关闭语音控制", "停止监听": return .micOff
        case "语音帮助", "口令帮助", "有哪些口令", "怎么说": return .help
        default: break
        }
        if let prefix = ["跳到第", "回到第", "转到第", "读第", "第"].first(where: { text.hasPrefix($0) }),
           text.hasSuffix("步"), let number = number(String(text.dropFirst(prefix.count).dropLast())) {
            return .step(number)
        }
        if let prefix = ["开始倒计时", "开始计时", "倒计时", "计时"].first(where: { text.hasPrefix($0) }) {
            let duration = String(text.dropFirst(prefix.count))
            if duration == "半分钟" { return .start(30) }
            if let unit = ["分钟", "秒钟", "秒"].first(where: { duration.hasSuffix($0) }),
               let amount = number(String(duration.dropLast(unit.count))) {
                let seconds = amount * (unit == "分钟" ? 60 : 1)
                return seconds < 86400 ? .start(seconds) : nil
            }
            let parts = duration.components(separatedBy: "分")
            guard parts.count == 2, let minutes = number(parts[0]), minutes < 1440 else { return nil }
            let rest = parts[1].hasPrefix("钟") ? String(parts[1].dropFirst()) : parts[1]
            if rest == "半" { return .start(minutes * 60 + 30) }
            guard let unit = ["秒钟", "秒"].first(where: { rest.hasSuffix($0) }),
                  let seconds = number(String(rest.dropLast(unit.count))), seconds < 60 else { return nil }
            return .start(minutes * 60 + seconds)
        }
        return nil
    }

    private static func number(_ text: String) -> Int? {
        guard !text.isEmpty, text.count <= 5 else { return nil }
        if text.allSatisfy({ $0.isASCII && $0.isNumber }), let n = Int(text), n > 0 { return n }
        let digits = ["一": 1, "二": 2, "三": 3, "四": 4, "五": 5, "六": 6, "七": 7, "八": 8, "九": 9]
        if text == "两" { return 2 }
        if let digit = digits[text] { return digit }
        let parts = text.components(separatedBy: "十")
        guard parts.count == 2, let tens = parts[0].isEmpty ? 1 : digits[parts[0]],
              let units = parts[1].isEmpty ? 0 : digits[parts[1]] else { return nil }
        return tens * 10 + units
    }
}

enum KitchenPrompts {
    static func preparationLead(_ seconds: Int) -> Int {
        seconds >= 60 ? 30 : seconds >= 30 ? 15 : 0
    }

    static func preparation(_ steps: [KitchenRecipeStep], after index: Int) -> String? {
        guard steps.indices.contains(index + 1) else { return nil }
        let items = steps[index + 1].ingredients.filter { !$0.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        guard !items.isEmpty else { return nil }
        let list = items.prefix(3).map { $0.name + ($0.quantity.isEmpty ? "" : $0.quantity + $0.unit) }.joined(separator: "、")
        return "下一步准备" + list + (items.count > 3 ? "等\(items.count)种食材" : "")
    }

    static func progress(_ steps: [KitchenRecipeStep], index: Int, owner: Int?, left: Int, running: Bool) -> String {
        var current = steps[index]
        if owner == index { current.timer_seconds = 0 }
        let detail = step(current, index: index, total: steps.count)
        guard owner != nil else { return detail }
        return timer(.time, suggested: 0, owner: owner, left: left, running: running).message + "。" + detail
    }

    static func duration(_ seconds: Int) -> String {
        var text = ""
        if seconds >= 3600 { text += "\(seconds / 3600)小时" }
        if seconds / 60 % 60 > 0 { text += "\(seconds / 60 % 60)分钟" }
        if seconds % 60 > 0 || seconds == 0 { text += "\(seconds % 60)秒" }
        return text
    }

    static func food(_ items: [KitchenRecipeIngredient], all: Bool) -> String {
        let title = all ? "全部用料" : "本步用料"
        if items.isEmpty { return "没有填写\(title)" }
        return title + "，" + items.map { $0.name + $0.quantity + $0.unit }.joined(separator: "，")
    }

    static func step(_ item: KitchenRecipeStep, index: Int, total: Int) -> String {
        var parts = ["第\(index + 1)步，共\(total)步"]
        if let heat = KitchenRecipeStep.heatNames[item.heat] { parts.append(heat) }
        if !item.ingredients.isEmpty { parts.append(food(item.ingredients, all: false)) }
        let content = item.content.trimmingCharacters(in: .whitespacesAndNewlines)
        if !content.isEmpty { parts.append(content.trimmingCharacters(in: CharacterSet(charactersIn: "。."))) }
        if item.timer_seconds > 0 { parts.append("建议计时\(duration(item.timer_seconds))") }
        if content.isEmpty {
            if !item.audio_url.isEmpty { parts.append("请听原声") }
            else if !item.video_url.isEmpty { parts.append("请看步骤视频") }
            else if !item.image_url.isEmpty { parts.append("请看步骤图片") }
        }
        return parts.joined(separator: "。")
    }

    // 重复的命令只播报状态，不能覆盖上一步的计时或把暂停误操作为继续。
    static func timer(_ command: KitchenCookCommand, suggested: Int, owner: Int?, left: Int,
                      running: Bool) -> (message: String, change: KitchenCookCommand?) {
        guard let owner else {
            guard case .start(let value) = command else { return ("还没有开始计时", nil) }
            let seconds = value ?? suggested
            if (1...86399).contains(seconds) { return ("开始计时\(duration(seconds))", .start(seconds)) }
            return ("本步没有设置时间，可以说，计时三分钟", nil)
        }
        let number = "第\(owner + 1)步"
        let remaining = "还剩\(duration(left))"
        if command == .acknowledge && left == 0 { return ("已关闭提醒", .cancel) }
        if command == .cancel { return ("计时已取消", .cancel) }
        if left == 0 { return ("\(number)时间到", nil) }
        if command == .pause && running { return ("计时已暂停，\(remaining)", .pause) }
        if command == .resume && !running { return ("继续计时，\(remaining)", .resume) }
        return (running ? "\(number)计时\(remaining)" : "\(number)计时已暂停，\(remaining)", nil)
    }
}
