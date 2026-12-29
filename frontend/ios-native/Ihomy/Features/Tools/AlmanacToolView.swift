import SwiftUI

/// 老黄历:农历、四柱干支、建除、值神、冲煞、纳音、彭祖百忌、宜忌与时辰吉凶。
/// 数据表与推算口径逐条对齐 Web `utils/tools/almanac.js`。
struct AlmanacToolView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.scenePhase) private var phase
    @State private var dateText: String
    @State private var today = ToolsAlmanacEngine.todayDate()
    @State private var currentHour = Calendar.current.component(.hour, from: Date())
    @State private var showPicker = false
    @State private var allYi = false
    @State private var allJi = false
    @State private var pickedHour: Int?
    var onSchedule: ((String, Bool) -> Void)?

    init(initialDate: String? = nil, onSchedule: ((String, Bool) -> Void)? = nil) {
        let start = initialDate.flatMap { ScheduleLogic.isDateString($0) ? $0 : nil } ?? ToolsAlmanacEngine.todayDate()
        _dateText = State(initialValue: start)
        self.onSchedule = onSchedule
    }

    private var almanac: ToolsAlmanac? {
        ToolsAlmanacEngine.supports(dateText) ? ToolsAlmanacEngine.build(dateText) : nil
    }

    private var currentIndex: Int? {
        dateText == today ? ToolsAlmanacEngine.hourIndex(currentHour) : nil
    }

    private func refreshClock() {
        let now = Date()
        let next = ToolsAlmanacEngine.text(from: now)
        if dateText == today { dateText = next }
        today = next
        currentHour = Calendar.current.component(.hour, from: now)
    }

    private func openSchedule(create: Bool) {
        if let onSchedule {
            onSchedule(dateText, create)
        } else {
            env.handle(link: "/plan?date=\(dateText)" + (create ? "&new=1" : ""))
        }
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(spacing: 16) {
                navBar(palette)
                if let almanac {
                    content(almanac, palette: palette)
                } else {
                    EmptyStateView(icon: "calendar.badge.exclamationmark", title: "日期超出范围", message: "支持 1900-01-01 至 2100-12-31")
                }
            }
            .padding(.horizontal, env.layout.isMobileLayout ? 14 : 22)
            .padding(.top, 10)
            .padding(.bottom, 30)
            .frame(maxWidth: 1020)
            .frame(maxWidth: .infinity)
        }
        .background { background(palette) }
        .navigationTitle("老黄历")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $showPicker) { pickerSheet(palette) }
        .onChange(of: dateText) { _, _ in
            pickedHour = nil
            allYi = false
            allJi = false
        }
        .task(id: phase) {
            guard phase == .active else { return }
            while !Task.isCancelled {
                refreshClock()
                do { try await Task.sleep(for: .seconds(60 - Calendar.current.component(.second, from: Date()))) }
                catch { return }
            }
        }
    }

    @ViewBuilder
    private func background(_ palette: ThemePalette) -> some View {
        if palette.isWarm {
            if env.layout.isMobileLayout {
                WarmStudioPaperBackground(palette: palette).ignoresSafeArea()
            } else {
                WarmPaperBackground(palette: palette)
            }
        } else {
            palette.background.ignoresSafeArea()
        }
    }

    private func navBar(_ palette: ThemePalette) -> some View {
        HStack(spacing: 4) {
            Button { step(-1) } label: {
                Image(systemName: "chevron.left").frame(width: 44, height: 44)
            }
            .disabled(dateText == ToolsAlmanacEngine.minDateText)
            .accessibilityLabel("前一天")
            Button { showPicker = true } label: {
                ViewThatFits(in: .horizontal) {
                    Label(dateText, systemImage: "calendar")
                        .labelStyle(.titleAndIcon)
                        .fixedSize()
                    Text(dateText).lineLimit(1).minimumScaleFactor(0.72)
                }
                .font(.subheadline.monospacedDigit())
                .frame(minHeight: 44)
            }
            .accessibilityLabel("选择日期，\(dateText)")
            Button { step(1) } label: {
                Image(systemName: "chevron.right").frame(width: 44, height: 44)
            }
            .disabled(dateText == ToolsAlmanacEngine.maxDateText)
            .accessibilityLabel("后一天")
            Spacer(minLength: 0)
            if !env.layout.isMobileLayout && env.layout.isWide {
                Text("本地推算，可离线查阅").font(.caption).foregroundStyle(palette.textSecondary)
                Spacer(minLength: 8)
            }
            Button("今天") { dateText = today }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .fixedSize(horizontal: true, vertical: false)
                .frame(minWidth: 44, minHeight: 44)
                .disabled(dateText == today)
        }
        .tint(palette.leafInk)
        .warmPageToolbar(palette)
    }

    private func step(_ days: Int) {
        dateText = ToolsAlmanacEngine.clampDate(ToolsAlmanacEngine.shift(dateText, days: days))
    }

    private func pickerSheet(_ palette: ThemePalette) -> some View {
        let current = ScheduleLogic.parseLocal(ToolsAlmanacEngine.clampDate(dateText)) ?? Date()
        return NavigationStack {
            VStack(spacing: 12) {
                DatePicker(
                    "选择日期",
                    selection: Binding(
                        get: { current },
                        set: { newDate in
                            let text = ToolsAlmanacEngine.text(from: newDate)
                            dateText = ToolsAlmanacEngine.clampDate(text)
                        }
                    ),
                    in: ToolsAlmanacEngine.minDate...ToolsAlmanacEngine.maxDate,
                    displayedComponents: .date
                )
                .datePickerStyle(.graphical)
                .environment(\.locale, Locale(identifier: "zh_CN"))
                .tint(palette.brand)
                .padding(.horizontal, 8)
                Spacer(minLength: 0)
            }
            .padding(.top, 8)
            .background(palette.card)
            .navigationTitle("选择日期")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { showPicker = false }
                        .foregroundStyle(palette.brand)
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    private func content(_ a: ToolsAlmanac, palette p: ThemePalette) -> some View {
        let selected = pickedHour ?? currentIndex
        let hour = selected.map { a.hours[$0] }
        let wide = env.layout.isWide && onSchedule == nil
        let columns = wide ? AnyLayout(HStackLayout(alignment: .top, spacing: 20)) :
            AnyLayout(VStackLayout(alignment: .leading, spacing: 16))
        return CardBox(padding: wide ? 22 : 14) {
            columns {
                daySummary(a, hour: hour, palette: p)
                    .frame(maxWidth: .infinity, alignment: .leading)
                if !wide { Divider() }
                timePanel(a, selected: selected, palette: p)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .foregroundStyle(p.text)
            .tint(p.leafInk)
        }
    }

    private func daySummary(_ a: ToolsAlmanac, hour: ToolsAlmanacHour?, palette p: ThemePalette) -> some View {
        let accent = p.accent == .clear ? p.danger : p.accent
        let occasions = ([a.term] + a.festivals).filter { !$0.isEmpty }.joined(separator: " · ")
        let pillars = "\(a.pillars.year)年 \(a.pillars.month)月 \(a.pillars.day)日" + (hour.map { " \($0.ganZhi)时" } ?? "")
        return VStack(alignment: .leading, spacing: 13) {
            HStack(spacing: 14) {
                Text(String(dateText.suffix(2)))
                    .font(.system(size: 54, weight: .medium).monospacedDigit())
                    .foregroundStyle(p.leafInk)
                VStack(alignment: .leading, spacing: 4) {
                    Text(a.lunar.monthText + a.lunar.dayText).font(.title3.weight(.semibold))
                    Text("\(ScheduleLogic.weekdayLabel(dateText)) · \(a.lunar.yearGanZhi)\(a.lunar.zodiac)年")
                        .foregroundStyle(p.textSecondary)
                    if !occasions.isEmpty { Text(occasions).foregroundStyle(accent) }
                }
                Spacer(minLength: 0)
                Image(systemName: "leaf.fill").font(.largeTitle).foregroundStyle(p.leaf.opacity(0.36)).accessibilityHidden(true)
            }
            Divider()
            VStack(alignment: .leading, spacing: 5) {
                Text((hour == nil ? "年月日干支　" : "四柱干支　") + pillars)
                Text("冲\(a.chongZodiac)（\(a.chongBranch)）· 煞\(a.sha)").foregroundStyle(p.textSecondary)
                if let term = a.nextTerm {
                    Text("下一节气　\(term.name) · \(term.date)").foregroundStyle(p.textSecondary)
                }
            }
            Divider()
            fortune("宜", words: a.yi, color: p.leafInk, expanded: $allYi)
            Divider()
            fortune("忌", words: a.ji, color: accent, expanded: $allJi)
            Divider()
            Text("宜忌仅供民俗参考，请勿据此作医疗或安全决定。")
                .font(.caption).foregroundStyle(p.textSecondary)
        }
        .font(.subheadline)
    }

    private func fortune(_ seal: String, words: [String], color: Color, expanded: Binding<Bool>) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Text(seal).font(.headline).foregroundStyle(color).frame(width: 32, height: 32)
                .overlay(RoundedRectangle(cornerRadius: 7).strokeBorder(color, lineWidth: 1.4))
            ToolsFlowLayout(spacing: 12, lineSpacing: 0) {
                ForEach(Array(words.prefix(expanded.wrappedValue ? words.count : 5)), id: \.self) {
                    Text($0).frame(minHeight: 32)
                }
                if words.count > 5 {
                    Button(expanded.wrappedValue ? "收起" : "余 \(words.count - 5) 项") {
                        expanded.wrappedValue.toggle()
                    }
                    .font(.subheadline.weight(.medium)).frame(minHeight: 32)
                }
            }
        }
    }

    private func timePanel(_ a: ToolsAlmanac, selected: Int?, palette p: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("十二时辰").font(.headline)
                Spacer()
                if let currentIndex {
                    Button("此刻 · \(a.hours[currentIndex].label)") { pickedHour = nil }
                        .font(.subheadline)
                        .accessibilityHint("跟随当前时辰")
                }
            }
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 5), count: 6), spacing: 6) {
                ForEach(a.hours.indices, id: \.self) { i in
                    hourButton(a.hours[i], index: i, selected: selected == i, palette: p)
                }
            }
            Group {
                if let selected {
                    let h = a.hours[selected]
                    Text("\(h.label)  \(h.range)\(selected == 0 ? "（跨零点）" : "")　\(h.ganZhi) · \(h.god)")
                } else {
                    Text("点选时辰，查看时段、干支与值神")
                }
            }
            .font(.subheadline.monospacedDigit())
            .foregroundStyle(p.leafInk)
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(p.leafWash, in: RoundedRectangle(cornerRadius: 10))
            Divider()
            DisclosureGroup("历法详情") {
                VStack(alignment: .leading, spacing: 9) {
                    Text("建除　\(a.jianchu)日　　值神　\(a.dayGodName) · \(a.dayGodAuspicious ? "黄道" : "黑道")")
                    Text("纳音　\(a.nayin)")
                    Text("彭祖百忌　" + a.pengzu.joined(separator: "，"))
                    Text("生肖按春节更替，干支年以立春为界。月柱随节气中的“节”变化，时柱随所选时辰变化。")
                        .foregroundStyle(p.textSecondary)
                    Text("建除是按节气月和日支轮转的十二种日名，宜忌据此推算。值神是传统历书按日或时辰排定的十二神。纳音是六十甲子两两配对的五行名称，彭祖百忌是与当天干支相配的民俗口诀。")
                        .foregroundStyle(p.textSecondary)
                }
                .padding(.top, 8)
                .font(.subheadline)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            ToolsFlowLayout {
                Button("查看当天日程") { openSchedule(create: false) }
                    .buttonStyle(WarmGhostButtonStyle(palette: p, compact: true))
                if env.session.isLoggedIn {
                    Button("安排这一天") { openSchedule(create: true) }
                        .buttonStyle(WarmPrimaryButtonStyle(palette: p, compact: true))
                }
            }
        }
    }

    private func hourButton(_ h: ToolsAlmanacHour, index: Int, selected: Bool, palette p: ThemePalette) -> some View {
        let accent = p.accent == .clear ? p.danger : p.accent
        let outline = RoundedRectangle(cornerRadius: 9)
        return Button {
            pickedHour = index
        } label: {
            VStack(spacing: 4) {
                Text(h.id).font(.headline)
                Text(h.lucky ? "吉" : "凶").font(.caption).foregroundStyle(h.lucky ? p.leafInk : accent)
            }
            .frame(maxWidth: .infinity, minHeight: 58)
            .background(selected ? p.leafWash : p.leaf.opacity(0.06), in: outline)
            .overlay(outline.strokeBorder(selected ? p.leaf : Color.clear, lineWidth: 1.5))
            .overlay(alignment: .topTrailing) {
                if currentIndex == index { Circle().fill(p.leaf).frame(width: 5, height: 5).padding(5) }
            }
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(h.label)，\(h.range)，\(h.lucky ? "吉" : "凶")")
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

// MARK: - FlowLayout

/// 自动换行的标签流式布局。
struct ToolsFlowLayout: Layout {
    var spacing: CGFloat = 8
    var lineSpacing: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.width ?? 320
        var x: CGFloat = 0
        var y: CGFloat = 0
        var lineHeight: CGFloat = 0
        var maxWidth: CGFloat = 0
        for view in subviews {
            let size = view.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > width {
                x = 0
                y += lineHeight + lineSpacing
                lineHeight = 0
            }
            x += size.width + spacing
            lineHeight = max(lineHeight, size.height)
            maxWidth = max(maxWidth, x - spacing)
        }
        return CGSize(width: proposal.width ?? maxWidth, height: y + lineHeight)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var x = bounds.minX
        var y = bounds.minY
        var lineHeight: CGFloat = 0
        for view in subviews {
            let size = view.sizeThatFits(.unspecified)
            if x > bounds.minX && x + size.width > bounds.maxX {
                x = bounds.minX
                y += lineHeight + lineSpacing
                lineHeight = 0
            }
            view.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(size))
            x += size.width + spacing
            lineHeight = max(lineHeight, size.height)
        }
    }
}

private typealias FlowLayout = ToolsFlowLayout

// MARK: - 算法引擎

struct ToolsAlmanacLunar: Hashable {
    let year: Int
    let yearGanZhi: String
    let month: Int
    let day: Int
    let leap: Bool
    let monthText: String
    let dayText: String
    let fullText: String
    let zodiac: String
}

struct ToolsAlmanacPillars: Hashable {
    let year: String
    let month: String
    let day: String
}

struct ToolsAlmanacHour: Identifiable, Hashable {
    let id: String
    let label: String
    let range: String
    let ganZhi: String
    let god: String
    let lucky: Bool
}

struct ToolsAlmanac: Hashable {
    let date: String
    let solar: (year: Int, month: Int, day: Int)
    let lunar: ToolsAlmanacLunar
    let pillars: ToolsAlmanacPillars
    let jianchu: String
    let dayGodName: String
    let dayGodAuspicious: Bool
    let yi: [String]
    let ji: [String]
    let chongZodiac: String
    let chongBranch: String
    let sha: String
    let nayin: String
    let pengzu: [String]
    let term: String
    let festivals: [String]
    let nextTerm: (name: String, date: String)?
    let hours: [ToolsAlmanacHour]

    var pillarsText: String { "\(pillars.year)年 \(pillars.month)月 \(pillars.day)日" }
    var dayGod: (name: String, auspicious: Bool) { (dayGodName, dayGodAuspicious) }
    var chong: (zodiac: String, branch: String) { (chongZodiac, chongBranch) }

    static func == (lhs: ToolsAlmanac, rhs: ToolsAlmanac) -> Bool {
        lhs.date == rhs.date
    }

    func hash(into hasher: inout Hasher) { hasher.combine(date) }
}

enum ToolsAlmanacEngine {
    static let minDateText = "1900-01-01"
    static let maxDateText = "2100-12-31"
    static let stems = ["甲", "乙", "丙", "丁", "戊", "己", "庚", "辛", "壬", "癸"]
    static let branches = ["子", "丑", "寅", "卯", "辰", "巳", "午", "未", "申", "酉", "戌", "亥"]
    static let zodiac = ["鼠", "牛", "虎", "兔", "龙", "蛇", "马", "羊", "猴", "鸡", "狗", "猪"]
    static let lunarMonthText = ["", "正月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "冬月", "腊月"]
    static let lunarDayDigits = ["", "一", "二", "三", "四", "五", "六", "七", "八", "九", "十"]
    static let solarTerms = ["小寒", "大寒", "立春", "雨水", "惊蛰", "春分", "清明", "谷雨", "立夏", "小满", "芒种", "夏至", "小暑", "大暑", "立秋", "处暑", "白露", "秋分", "寒露", "霜降", "立冬", "小雪", "大雪", "冬至"]
    static let termInfo: [Int] = [0, 21208, 42467, 63836, 85337, 107014, 128867, 150921, 173149, 195551, 218072, 240693, 263343, 285989, 308563, 331033, 353350, 375494, 397447, 419210, 440795, 462224, 483532, 504758]
    static let jianchu = ["建", "除", "满", "平", "定", "执", "破", "危", "成", "收", "开", "闭"]
    static let jianchuYiji: [(yi: [String], ji: [String])] = [
        (["出行", "上任", "会友", "上书", "见工"], ["动土", "开仓", "嫁娶", "安葬"]),
        (["除服", "疗病", "出行", "拆卸", "入宅"], ["求官", "上任", "开张", "搬家", "探病"]),
        (["祈福", "祭祀", "结亲", "开市", "交易"], ["服药", "求医", "栽种", "动土", "迁移"]),
        (["祭祀", "嫁娶", "修造", "动土", "涂泥"], ["祈福", "求嗣", "赴任", "开市", "安葬"]),
        (["祭祀", "祈福", "嫁娶", "造屋", "装修", "修路", "开市", "入学", "上任", "入宅"], ["诉讼", "出行", "交涉"]),
        (["祈福", "祭祀", "求子", "结婚", "立约"], ["搬家", "远行"]),
        (["破屋", "坏垣", "求医", "治病"], ["嫁娶", "开市", "交易", "安葬", "出行"]),
        (["祭祀", "祈福", "安床", "拆卸", "破土"], ["登山", "乘船", "出行", "嫁娶", "造葬", "迁徙"]),
        (["结婚", "开市", "修造", "动土", "安床", "破土", "安葬", "搬迁", "交易", "求财", "出行", "立契", "竖柱", "栽种", "牧养"], ["诉讼"]),
        (["祭祀", "求财", "签约", "嫁娶", "订盟"], ["开市", "安床", "安葬", "入宅", "破土"]),
        (["疗病", "结婚", "交易", "入仓", "求职", "祭祀", "祈福", "开市", "出行", "求财", "手术", "修造"], ["安葬"]),
        (["祭祀", "交易", "收敛", "埋穴", "造葬", "填坑", "补垣"], ["开市", "出行", "求医", "手术", "嫁娶"]),
    ]
    static let dayGods = ["青龙", "明堂", "天刑", "朱雀", "金匮", "天德", "白虎", "玉堂", "天牢", "玄武", "司命", "勾陈"]
    static let auspiciousGodIndexes: Set<Int> = [0, 1, 4, 5, 7, 10]
    static let nayin = ["海中金", "炉中火", "大林木", "路旁土", "剑锋金", "山头火", "涧下水", "城头土", "白蜡金", "杨柳木", "泉中水", "屋上土", "霹雳火", "松柏木", "长流水", "沙中金", "山下火", "平地木", "壁上土", "金箔金", "覆灯火", "天河水", "大驿土", "钗钏金", "桑柘木", "大溪水", "沙中土", "天上火", "石榴木", "大海水"]
    static let pengzuStem = ["甲不开仓财物耗散", "乙不栽植千株不长", "丙不修灶必见灾殃", "丁不剃头头必生疮", "戊不受田田主不祥", "己不破券二比并亡", "庚不经络织机虚张", "辛不合酱主人不尝", "壬不汲水更难提防", "癸不词讼理弱敌强"]
    static let pengzuBranch = ["子不问卜自惹祸殃", "丑不冠带主不还乡", "寅不祭祀神鬼不尝", "卯不穿井水泉不香", "辰不哭泣必主重丧", "巳不远行财物伏藏", "午不苫盖屋主更张", "未不服药毒气入肠", "申不安床鬼祟入房", "酉不会客醉坐颠狂", "戌不吃犬作怪上床", "亥不嫁娶不利新郎"]
    static let hoursBase: [(branch: String, label: String, range: String)] = [
        ("子", "子时", "23:00-01:00"), ("丑", "丑时", "01:00-03:00"), ("寅", "寅时", "03:00-05:00"), ("卯", "卯时", "05:00-07:00"),
        ("辰", "辰时", "07:00-09:00"), ("巳", "巳时", "09:00-11:00"), ("午", "午时", "11:00-13:00"), ("未", "未时", "13:00-15:00"),
        ("申", "申时", "15:00-17:00"), ("酉", "酉时", "17:00-19:00"), ("戌", "戌时", "19:00-21:00"), ("亥", "亥时", "21:00-23:00"),
    ]
    static let lunarFestivals: [String: String] = [
        "1-1": "春节", "1-15": "元宵节", "2-2": "龙抬头", "5-5": "端午节", "7-7": "七夕",
        "7-15": "中元节", "8-15": "中秋节", "9-9": "重阳节", "12-8": "腊八节", "12-23": "小年",
    ]
    static let solarFestivals: [String: String] = [
        "1-1": "元旦", "2-14": "情人节", "3-8": "妇女节", "3-12": "植树节", "4-1": "愚人节",
        "5-1": "劳动节", "5-4": "青年节", "6-1": "儿童节", "7-1": "建党节", "8-1": "建军节",
        "9-10": "教师节", "10-1": "国庆节", "12-24": "平安夜", "12-25": "圣诞节",
    ]
    static let weekdayFestivals: [(month: Int, weekday: Int, nth: Int, name: String)] = [
        (5, 0, 2, "母亲节"), (6, 0, 3, "父亲节"), (11, 4, 4, "感恩节"),
    ]

    // MARK: 日期工具

    static var minDate: Date { ScheduleLogic.parseLocal(minDateText) ?? Date() }
    static var maxDate: Date { ScheduleLogic.parseLocal(maxDateText) ?? Date() }

    static func hourIndex(_ hour: Int) -> Int { ((hour + 1) / 2) % 12 }

    static func supports(_ date: String) -> Bool {
        (minDateText...maxDateText).contains(date) && ScheduleLogic.isDateString(date)
    }

    static func mod(_ n: Int, _ base: Int) -> Int {
        ((n % base) + base) % base
    }

    static func todayDate() -> String {
        text(from: Date())
    }

    static func text(from date: Date) -> String {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = .current
        let c = cal.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", c.year ?? 2026, c.month ?? 1, c.day ?? 1)
    }

    static func date(from text: String) -> Date? {
        let parts = text.split(separator: "-")
        guard parts.count == 3, let y = Int(parts[0]), let m = Int(parts[1]), let d = Int(parts[2]) else { return nil }
        return utcDate(y: y, m: m, d: d, hour: 12)
    }

    static func weekdayText(_ date: Date) -> String {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC") ?? .current
        let w = cal.component(.weekday, from: date)
        return ["星期日", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六"][max(0, min(6, w - 1))]
    }

    static func utcDate(y: Int, m: Int, d: Int, hour: Int = 0, minute: Int = 0) -> Date? {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC") ?? .current
        var comps = DateComponents()
        comps.year = y
        comps.month = m
        comps.day = d
        comps.hour = hour
        comps.minute = minute
        return cal.date(from: comps)
    }

    static func utcMillis(y: Int, m: Int, d: Int) -> Double {
        (utcDate(y: y, m: m, d: d) ?? Date(timeIntervalSince1970: 0)).timeIntervalSince1970 * 1000
    }

    static func parseYmd(_ text: String) -> (y: Int, m: Int, d: Int)? {
        let matched = text.split(separator: "-")
        guard matched.count == 3, let y = Int(matched[0]), let m = Int(matched[1]), let d = Int(matched[2]) else { return nil }
        guard let probe = utcDate(y: y, m: m, d: d) else { return nil }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC") ?? .current
        let c = cal.dateComponents([.year, .month, .day], from: probe)
        guard c.year == y, c.month == m, c.day == d else { return nil }
        return (y, m, d)
    }

    static func shift(_ text: String, days: Int) -> String {
        guard let p = parseYmd(text), let base = utcDate(y: p.y, m: p.m, d: p.d) else { return text }
        let next = base.addingTimeInterval(Double(days) * 86_400)
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC") ?? .current
        let c = cal.dateComponents([.year, .month, .day], from: next)
        return String(format: "%04d-%02d-%02d", c.year ?? p.y, c.month ?? 1, c.day ?? 1)
    }

    static func clampDate(_ text: String) -> String {
        if text < minDateText { return minDateText }
        if text > maxDateText { return maxDateText }
        return text
    }

    // MARK: 节气

    static func solarTermDate(year: Int, index: Int) -> (name: String, year: Int, month: Int, day: Int, num: Int, date: String) {
        let base = utcMillis(y: 1900, m: 1, d: 6) + (2 * 3600 + 5 * 60) * 1000
        let ms = 31_556_925_974.7 * Double(year - 1900) + Double(termInfo[index]) * 60_000 + base
        let month = index / 2 + 1
        let dt = Date(timeIntervalSince1970: ms / 1000)
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC") ?? .current
        let day = cal.component(.day, from: dt)
        return (solarTerms[index], year, month, day, year * 10000 + month * 100 + day, String(format: "%04d-%02d-%02d", year, month, day))
    }

    static func solarMonthOf(y: Int, m: Int, d: Int) -> (branch: Int, num: Int) {
        let num = y * 10000 + m * 100 + d
        var best: (branch: Int, num: Int)?
        for year in [y - 1, y] {
            var i = 0
            while i < 24 {
                let term = solarTermDate(year: year, index: i)
                if term.num <= num && (best == nil || term.num > best!.num) {
                    best = ((i / 2 + 1) % 12, term.num)
                }
                i += 2
            }
        }
        return best ?? (0, 0)
    }

    // MARK: 农历

    static func lunarOf(y: Int, m: Int, d: Int) -> ToolsAlmanacLunar? {
        guard let date = utcDate(y: y, m: m, d: d, hour: 4) else { return nil }
        var cal = Calendar(identifier: .chinese)
        cal.timeZone = TimeZone(identifier: "Asia/Shanghai") ?? .current
        let comps = cal.dateComponents([.year, .month, .day], from: date)
        guard let month = comps.month, let day = comps.day else { return nil }
        let leap = comps.isLeapMonth ?? false
        // 农历年:公历 1/2 月且仍处农历十一月、十二月时属上一农历年。
        var lunarYear = y
        if m <= 2 && month >= 11 { lunarYear = y - 1 }
        let cycle = mod(lunarYear - 4, 60)
        let yearGanZhi = stems[cycle % 10] + branches[cycle % 12]
        let monthText = (leap ? "闰" : "") + (lunarMonthText.indices.contains(month) ? lunarMonthText[month] : "")
        let dayText = lunarDayText(day)
        let branchChar = String(yearGanZhi.suffix(1))
        let branchIndex = branches.firstIndex(of: branchChar) ?? 0
        return ToolsAlmanacLunar(
            year: lunarYear,
            yearGanZhi: yearGanZhi,
            month: month,
            day: day,
            leap: leap,
            monthText: monthText,
            dayText: dayText,
            fullText: "\(yearGanZhi)年\(monthText)\(dayText)",
            zodiac: zodiac[branchIndex]
        )
    }

    static func lunarDayText(_ day: Int) -> String {
        if day <= 10 { return "初" + (lunarDayDigits.indices.contains(day) ? lunarDayDigits[day] : "") }
        if day < 20 { return "十" + (lunarDayDigits.indices.contains(day - 10) ? lunarDayDigits[day - 10] : "") }
        if day == 20 { return "二十" }
        if day < 30 { return "廿" + (lunarDayDigits.indices.contains(day - 20) ? lunarDayDigits[day - 20] : "") }
        return "三十"
    }

    // MARK: 主算法

    static func build(_ dateStr: String) -> ToolsAlmanac? {
        let text = clampDate(dateStr)
        guard text >= minDateText, text <= maxDateText, let p = parseYmd(text) else { return nil }
        let y = p.y, m = p.m, d = p.d
        let num = y * 10000 + m * 100 + d
        guard let lunar = lunarOf(y: y, m: m, d: d) else { return nil }

        let monthTerm = solarMonthOf(y: y, m: m, d: d)
        let monthBranch = monthTerm.branch

        let lichun = solarTermDate(year: y, index: 2)
        let pillarYear = num >= lichun.num ? y : y - 1
        let yearCycle = mod(pillarYear - 4, 60)
        let yearPillar = stems[yearCycle % 10] + branches[yearCycle % 12]
        let yearStem = yearCycle % 10
        let monthOrder = mod(monthBranch - 2, 12)
        let monthStem = ((yearStem % 5) * 2 + monthOrder + 2) % 10
        let monthPillar = stems[monthStem] + branches[monthBranch]

        let days = floor(utcMillis(y: y, m: m, d: d) / 86_400_000.0)
        let dayCycle = mod(Int(days) + 2_440_588 + 49, 60)
        let dayStem = dayCycle % 10
        let dayBranch = dayCycle % 12
        let dayPillar = stems[dayStem] + branches[dayBranch]

        let jianchuIndex = mod(dayBranch - monthBranch, 12)
        let jianchu = jianchu[jianchuIndex]
        let yiJi = jianchuYiji[jianchuIndex]

        let godStart = mod((monthBranch - 2) * 2, 12)
        let godIndex = mod(dayBranch - godStart, 12)
        let god = dayGods[godIndex]
        let auspicious = auspiciousGodIndexes.contains(godIndex)

        let chongBranch = (dayBranch + 6) % 12
        let sha = [8, 0, 4].contains(dayBranch) ? "南" : [2, 6, 10].contains(dayBranch) ? "北" : [5, 9, 1].contains(dayBranch) ? "东" : "西"

        var term = ""
        var nextTerm: (name: String, date: String)?
        for year in [y, y + 1] {
            for i in 0..<24 {
                let item = solarTermDate(year: year, index: i)
                if item.num == num { term = item.name }
                if item.num > num && nextTerm == nil { nextTerm = (item.name, item.date) }
            }
        }

        var festivals: [String] = []
        let nextText = shift(text, days: 1)
        if let np = parseYmd(nextText), let nextLunar = lunarOf(y: np.y, m: np.m, d: np.d),
           nextLunar.month == 1, nextLunar.day == 1, !nextLunar.leap {
            festivals.append("除夕")
        }
        if !lunar.leap, let name = lunarFestivals["\(lunar.month)-\(lunar.day)"] { festivals.append(name) }
        if let name = solarFestivals["\(m)-\(d)"] { festivals.append(name) }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC") ?? .current
        let weekday = cal.component(.weekday, from: utcDate(y: y, m: m, d: d) ?? Date()) - 1
        let nthWeekday = (d - 1) / 7 + 1
        for item in weekdayFestivals {
            if item.month == m && item.weekday == weekday && item.nth == nthWeekday { festivals.append(item.name) }
        }

        // 日值神按月支起，时值神按日支起，与 Web 的 buildHours 保持一致。
        let hourGodStart = mod((dayBranch - 2) * 2, 12)
        let hours: [ToolsAlmanacHour] = hoursBase.enumerated().map { index, hour in
            let stem = ((dayStem % 5) * 2 + index) % 10
            let gIndex = mod(index - hourGodStart, 12)
            return ToolsAlmanacHour(
                id: hour.branch,
                label: hour.label,
                range: hour.range,
                ganZhi: stems[stem] + branches[index],
                god: dayGods[gIndex],
                lucky: auspiciousGodIndexes.contains(gIndex)
            )
        }

        return ToolsAlmanac(
            date: text,
            solar: (y, m, d),
            lunar: lunar,
            pillars: ToolsAlmanacPillars(year: yearPillar, month: monthPillar, day: dayPillar),
            jianchu: jianchu,
            dayGodName: god,
            dayGodAuspicious: auspicious,
            yi: yiJi.yi,
            ji: yiJi.ji,
            chongZodiac: zodiac[chongBranch],
            chongBranch: branches[chongBranch],
            sha: sha,
            nayin: nayin[dayCycle / 2],
            pengzu: [pengzuStem[dayStem], pengzuBranch[dayBranch]],
            term: term,
            festivals: festivals,
            nextTerm: nextTerm,
            hours: hours
        )
    }
}
