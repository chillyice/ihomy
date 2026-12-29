import SwiftUI

// MARK: - 行内 Markdown(仅加粗 / 斜体 / 下划线 / 删除线，不产生 HTML)

enum ScheduleInlineMarkdown {
    static func render(_ raw: String, color: Color) -> Text {
        let tokens = ["**", "~~", "<u>", "*"]
        var result = Text("")
        var rest = raw[raw.startIndex...]
        while !rest.isEmpty {
            var earliest: String?
            var earliestRange: Range<String.Index>?
            for token in tokens {
                if let range = rest.range(of: token) {
                    if let current = earliestRange {
                        if range.lowerBound < current.lowerBound {
                            earliest = token
                            earliestRange = range
                        }
                    } else {
                        earliest = token
                        earliestRange = range
                    }
                }
            }
            guard let token = earliest, let range = earliestRange else {
                result = result + Text(String(rest))
                break
            }
            if range.lowerBound > rest.startIndex {
                result = result + Text(String(rest[rest.startIndex..<range.lowerBound]))
            }
            let closeToken: String
            switch token {
            case "**": closeToken = "**"
            case "~~": closeToken = "~~"
            case "<u>": closeToken = "</u>"
            default: closeToken = "*"
            }
            let afterOpen = rest[range.upperBound...]
            if let closeRange = afterOpen.range(of: closeToken), closeRange.lowerBound > afterOpen.startIndex || token == "**" || token == "~~" {
                let inner = String(afterOpen[afterOpen.startIndex..<closeRange.lowerBound])
                let innerText = render(inner, color: color)
                switch token {
                case "**": result = result + innerText.bold()
                case "~~": result = result + innerText.strikethrough(true, color: color)
                case "<u>": result = result + innerText.underline(true, color: color)
                default: result = result + innerText.italic()
                }
                rest = afterOpen[closeRange.upperBound...]
            } else {
                result = result + Text(token)
                rest = afterOpen
            }
        }
        return result
    }
}

/// 日程内容展示:普通文本 + 行内 Markdown + GFM 勾选行。
struct ScheduleContentTextView: View {
    @Environment(AppEnvironment.self) private var env
    let content: String?
    var interactive: Bool = false
    var onToggle: ((Int, String) -> Void)?

    private var lines: [ScheduleLogic.ScheduleContentLine] {
        ScheduleLogic.parseContent(content)
    }

    var body: some View {
        let palette = env.theme.palette
        let parsed = lines
        if parsed.isEmpty {
            EmptyView()
        } else {
            VStack(alignment: .leading, spacing: 0) {
                ForEach(parsed) { line in
                    if line.text.isEmpty && !line.isTask {
                        Color.clear.frame(height: 8)
                    } else {
                        HStack(alignment: .top, spacing: 8) {
                            if line.isTask {
                                Button {
                                    guard interactive else { return }
                                    onToggle?(line.id, ScheduleLogic.toggleContentTask(content, index: line.id))
                                } label: {
                                    Image(systemName: line.checked ? "checkmark.square.fill" : "square")
                                        .font(.system(size: 15, weight: .medium))
                                        .foregroundStyle(line.checked ? palette.brand : palette.textSecondary)
                                        .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                                .disabled(!interactive)
                                .padding(.top, 3)
                            }
                            ScheduleInlineMarkdown.render(line.text, color: palette.text)
                                .font(.system(size: 13))
                                .lineSpacing(5)
                                .strikethrough(line.isTask && line.checked, color: palette.textSecondary)
                                .foregroundStyle(line.checked ? palette.textSecondary : palette.text)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .textSelection(.enabled)
                        }
                        .padding(.vertical, 1)
                    }
                }
            }
        }
    }
}

/// 表单内轻量内容编辑器:多行输入 + 展开后的格式/勾选工具条。
struct ScheduleContentEditorView: View {
    @Environment(AppEnvironment.self) private var env
    @Binding var content: String
    var placeholder: String = "补充说明（可选）"
    var maxLength: Int = 500
    @State private var expanded = false
    @FocusState private var focused: Bool

    private var count: Int { content.count }
    private var overLimit: Bool { count > maxLength }

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 8) {
            if expanded {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        toolButton("B", weight: .bold, label: "加粗") { wrap(open: "**", close: "**") }
                        toolButton("I", italic: true, label: "斜体") { wrap(open: "*", close: "*") }
                        toolButton("U", underline: true, label: "下划线") { wrap(open: "<u>", close: "</u>") }
                        toolButton("S", strike: true, label: "删除线") { wrap(open: "~~", close: "~~") }
                        Button {
                            toggleLastTaskLine()
                        } label: {
                            HStack(spacing: 4) {
                                Image(systemName: "checkmark.square")
                                Text("勾选条目")
                            }
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(palette.leafInk)
                            .padding(.horizontal, 9)
                            .frame(height: 30)
                            .background(palette.leafWash, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.leaf, lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                        Text("\(count)/\(maxLength)")
                            .font(.system(size: 12).monospacedDigit())
                            .foregroundStyle(overLimit ? palette.danger : palette.textTertiary)
                        Button("收起") {
                            expanded = false
                            focused = false
                        }
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(palette.textSecondary)
                        .padding(.horizontal, 8)
                        .frame(height: 30)
                        .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
                        .buttonStyle(.plain)
                    }
                }
            }

            ZStack(alignment: .topLeading) {
                if content.isEmpty {
                    Text(placeholder)
                        .font(.system(size: expanded ? 15 : 14))
                        .foregroundStyle(palette.textTertiary)
                        .padding(.top, 8)
                        .padding(.leading, 5)
                        .allowsHitTesting(false)
                }
                TextEditor(text: $content)
                    .font(.system(size: expanded ? 15 : 14))
                    .lineSpacing(5)
                    .foregroundStyle(palette.text)
                    .scrollContentBackground(.hidden)
                    .frame(minHeight: expanded ? 144 : 64, maxHeight: expanded ? 240 : 110)
                    .focused($focused)
            }
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .background(palette.cardSecondary.opacity(palette.isWarm ? 0.45 : 0.6), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(overLimit ? palette.danger : palette.border, lineWidth: 1)
            )
            .overlay(alignment: .topTrailing) {
                if !expanded {
                    Button {
                        expanded = true
                        focused = true
                    } label: {
                        Image(systemName: "arrow.up.left.and.arrow.down.right")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(palette.textSecondary)
                            .frame(width: 30, height: 30)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("展开编辑")
                }
            }

            if expanded {
                Text("支持加粗、斜体、下划线与勾选条目；点击行首方框可勾选并划掉该行")
                    .font(.system(size: 12))
                    .foregroundStyle(palette.textSecondary)
            }
        }
    }

    private func toolButton(_ title: String, weight: Font.Weight = .regular, italic: Bool = false, underline: Bool = false, strike: Bool = false, label: String, action: @escaping () -> Void) -> some View {
        let palette = env.theme.palette
        return Button(action: action) {
            Text(title)
                .font(.system(size: 13, weight: weight))
                .italic(italic)
                .underline(underline)
                .strikethrough(strike)
                .foregroundStyle(palette.text)
                .frame(minWidth: 32, minHeight: 30)
                .background(palette.card, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }

    /// 无选区 API 的原生 TextEditor:作用于最后一行文本（便于直接添加勾选条目）。
    private func wrap(open: String, close: String) {
        guard !content.isEmpty else {
            content = "\(open)\(close)"
            return
        }
        content += "\(open)\(close)"
    }

    private func toggleLastTaskLine() {
        let parsed = ScheduleLogic.parseContent(content)
        guard !parsed.isEmpty else {
            if ScheduleLogic.isBlankContent(content) {
                content = "- [ ] "
            } else {
                content += "\n- [ ] "
            }
            return
        }
        let last = parsed[parsed.count - 1]
        var lines = parsed
        lines[parsed.count - 1] = .init(id: last.id, isTask: !last.isTask, checked: false, text: last.text)
        content = ScheduleLogic.serializeContent(lines)
    }
}

// MARK: - 行

struct ScheduleRowView: View {
    @Environment(AppEnvironment.self) private var env
    let item: ScheduleItem
    var hint: String = ""
    var recordReadOnly: Bool = false
    var canEdit: Bool = true
    var busy: Bool = false
    var onOpen: () -> Void
    var onEdit: (() -> Void)?
    var onDelete: (() -> Void)?
    var onToggle: (() -> Void)?

    private var done: Bool { item.isDone }

    private var readOnly: Bool {
        item.blocksWrite || recordReadOnly
    }

    private var checkable: Bool {
        canEdit && !readOnly && ["REMINDER", "TASK", "PLAN_TASK"].contains(item.kind)
    }

    private var editable: Bool {
        canEdit && !readOnly && ["REMINDER", "TASK", "ANNIVERSARY", "PLAN"].contains(item.kind)
    }

    private var deletable: Bool {
        canEdit && !readOnly && item.kind != "PLAN_TASK"
    }

    private var doneTag: String {
        guard done else { return "" }
        if item.kind == "TASK" && item.doneToday == true { return "今日已完成" }
        return "已完成"
    }

    private var badgeText: String {
        if item.isReadOnlySource { return ScheduleLogic.sourceLabel(item.sourceKey) }
        return ScheduleTypeName.label(ScheduleLogic.type(of: item.kind))
    }

    private var timeText: String {
        let raw = item.time ?? ""
        if raw.isEmpty { return "全天" }
        return String(raw.prefix(5))
    }

    var body: some View {
        let palette = env.theme.palette
        let shape = RoundedRectangle(cornerRadius: 10, style: .continuous)
        let badgeColor = ScheduleLogic.badgeColor(item.kind, sourceKey: item.isReadOnlySource ? item.sourceKey : "", palette: palette)

        // 即使是 iPad，日历右栏也可能比手机更窄。先按文字和操作的实际宽度试排。
        ViewThatFits(in: .horizontal) {
            if !env.layout.isMobileLayout {
                HStack(spacing: 8) {
                    openButton(badgeColor, palette: palette, compact: false)
                    if checkable || editable || deletable { actions(palette) }
                }
            }
            VStack(alignment: .leading, spacing: 2) {
                openButton(badgeColor, palette: palette, compact: true)
                if checkable || editable || deletable {
                    actions(palette).frame(maxWidth: .infinity, alignment: .trailing)
                }
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 4)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: shape)
        .overlay(
            shape.strokeBorder(
                palette.border,
                style: StrokeStyle(lineWidth: 1, dash: readOnly ? [4, 3] : [])
            )
        )
        .opacity(done ? 0.82 : 1)
        .contentShape(Rectangle())
        .contextMenu {
            if checkable, let onToggle {
                Button(done ? "取消完成" : "完成", action: onToggle)
            }
            if editable, let onEdit {
                Button("编辑", systemImage: "pencil", action: onEdit)
            }
            if deletable, let onDelete {
                Button("删除", systemImage: "trash", role: .destructive, action: onDelete)
            }
        }
    }

    private func badge(_ color: Color, _ palette: ThemePalette) -> some View {
        Text(badgeText)
            .font(.system(size: 11))
            .foregroundStyle(color)
            .lineLimit(1)
            .padding(.horizontal, 8)
            .padding(.vertical, 1)
            .background(color.opacity(0.16), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
            .fixedSize(horizontal: true, vertical: false)
    }

    private func timeLabel(_ palette: ThemePalette) -> some View {
        Text(timeText)
            .font(.system(size: 13).monospacedDigit())
            .foregroundStyle(palette.brand)
            .lineLimit(1)
            .frame(minWidth: 40, alignment: .leading)
            .fixedSize(horizontal: true, vertical: false)
    }

    private func openButton(_ color: Color, palette: ThemePalette, compact: Bool) -> some View {
        Button(action: onOpen) {
            HStack(spacing: 9) {
                if item.kind == "ANNIVERSARY" || item.isReadOnlySource || item.kind == "RECORD" {
                    badge(color, palette)
                } else {
                    timeLabel(palette)
                }
                titleLabel(palette, compact: compact)
            }
            .fixedSize(horizontal: !compact, vertical: true)
            .frame(minWidth: compact ? 0 : 128, maxWidth: .infinity, minHeight: 44, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel([badgeText, timeText, item.displayTitle, hint, doneTag].filter { !$0.isEmpty }.joined(separator: "，"))
        .accessibilityIdentifier("schedule-row-open-\(item.identity)")
    }

    private func titleLabel(_ palette: ThemePalette, compact: Bool) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(item.displayTitle)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(palette.text)
                .strikethrough(done)
                .lineLimit(compact ? 2 : 1)
            if !hint.isEmpty || !doneTag.isEmpty || (item.isReadOnlySource && item.time?.isEmpty == false) || item.kind == "RECORD" {
                HStack(spacing: 6) {
                    if item.kind == "RECORD" || (item.isReadOnlySource && item.time?.isEmpty == false) {
                        Text(timeText).monospacedDigit()
                    }
                    if !hint.isEmpty { Text(hint).lineLimit(1) }
                    if !doneTag.isEmpty { Text(doneTag).foregroundStyle(palette.leafInk) }
                }
                .font(.caption)
                .foregroundStyle(palette.textSecondary)
            }
        }
        .frame(maxWidth: env.layout.isMobileLayout ? .infinity : nil, alignment: .leading)
    }

    @ViewBuilder
    private func actions(_ palette: ThemePalette) -> some View {
        HStack(spacing: 2) {
            if checkable {
                Button {
                    onToggle?()
                } label: {
                    Image(systemName: done ? "checkmark.square.fill" : "square")
                        .font(.system(size: 16, weight: .medium))
                        .foregroundStyle(done ? palette.brand : palette.textSecondary)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(busy)
                .accessibilityLabel(done ? "取消完成" : "完成")
                .accessibilityHint(item.displayTitle)
                .accessibilityIdentifier("schedule-row-toggle-\(item.identity)")
            }
            if checkable && editable {
                Button {
                    onEdit?()
                } label: {
                    Image(systemName: "pencil")
                        .font(.system(size: 14))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("编辑")
                .accessibilityHint(item.displayTitle)
                .accessibilityIdentifier("schedule-row-edit-\(item.identity)")
            }
            if checkable && deletable {
                Button {
                    onDelete?()
                } label: {
                    Image(systemName: "trash")
                        .font(.system(size: 14))
                        .foregroundStyle(palette.danger)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("删除")
                .accessibilityHint(item.displayTitle)
                .accessibilityIdentifier("schedule-row-delete-\(item.identity)")
            }
            if !checkable && (editable || deletable) {
                IhomyMenu("日程操作") {
                    if editable, let onEdit {
                        IhomyMenuButton("编辑", systemImage: "pencil", action: onEdit)
                    }
                    if deletable, let onDelete {
                        IhomyMenuButton("删除", systemImage: "trash", role: .destructive, action: onDelete)
                    }
                } label: {
                    Image(systemName: "ellipsis.circle")
                        .font(.body)
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .accessibilityLabel("更多")
                .disabled(busy)
            }
        }
        .fixedSize(horizontal: true, vertical: false)
    }
}

// MARK: - 月历

struct ScheduleCalendarView: View {
    @Environment(AppEnvironment.self) private var env
    let cells: [ScheduleCalendarCell]
    let calendarDays: [String: ScheduleCalendarDay]
    let eventsDays: [String: [ScheduleItem]]
    let sourcePrefs: [String: Bool]
    let selected: String
    let title: String
    let onShift: (Int) -> Void
    let onToday: () -> Void
    let onSelect: (String) -> Void

    private let weekdays = ["一", "二", "三", "四", "五", "六", "日"]

    var body: some View {
        let palette = env.theme.palette
        let mobile = env.layout.isMobileLayout
        CardBox(padding: mobile ? 12 : 16) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: mobile ? 4 : 12) {
                    HStack(spacing: mobile ? 4 : 8) {
                        arrowButton("chevron.left", label: cells.count == 7 ? "上一周" : "上一月", palette: palette) { onShift(-1) }
                        Text(title)
                            .font(.system(size: mobile ? 15 : 16, weight: .semibold))
                            .foregroundStyle(palette.text)
                            .frame(minWidth: mobile ? 0 : 110, alignment: .center)
                            .lineLimit(1)
                        arrowButton("chevron.right", label: cells.count == 7 ? "下一周" : "下一月", palette: palette) { onShift(1) }
                    }
                    Spacer(minLength: 0)
                    Button(action: onToday) { Text("今天").frame(minHeight: 32) }
                        .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                }
                .padding(.bottom, 4)

                HStack(spacing: 4) {
                    ForEach(weekdays, id: \.self) { day in
                        Text(day)
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                            .frame(maxWidth: .infinity)
                    }
                }
                .padding(.bottom, 6)

                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 4), count: 7), spacing: 4) {
                    ForEach(cells) { cell in
                        cellView(cell, palette: palette, mobile: mobile)
                    }
                }
            }
        }
    }

    private func arrowButton(_ icon: String, label: String, palette: ThemePalette, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: icon)
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(palette.textSecondary)
                .frame(width: 28, height: 28)
                .overlay(
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .strokeBorder(palette.border, lineWidth: 1)
                )
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }

    private func cellView(_ cell: ScheduleCalendarCell, palette: ThemePalette, mobile: Bool) -> some View {
        let info = calendarDays[cell.date]
        let hasSchedule = (eventsDays[cell.date] ?? []).contains {
            ScheduleLogic.marksCalendar($0, prefs: sourcePrefs)
        }
        let occasion = info?.festivals?.first ?? info?.term ?? ""
        let isToday = cell.date == ScheduleLogic.todayString()
        let isSelected = cell.date == selected
        let lunar = info.map { ($0.lunarDay == 1 ? ($0.lunarMonthText ?? "") : ($0.lunarText ?? "")) } ?? ""
        let shape = RoundedRectangle(cornerRadius: 10, style: .continuous)

        return Button {
            onSelect(cell.date)
        } label: {
            ZStack(alignment: .topTrailing) {
                VStack(spacing: 1) {
                    Text("\(cell.day)")
                        .font(.system(size: mobile ? 14 : 15, weight: .semibold).monospacedDigit())
                        .foregroundStyle(isToday ? palette.card : palette.text)
                        .frame(width: 23, height: 23)
                        .background(isToday ? palette.leafInk : Color.clear, in: Circle())
                    Text(occasion.isEmpty ? lunar : String(occasion.prefix(3)))
                        .font(.system(size: mobile ? 10 : 11))
                        .foregroundStyle(occasion.isEmpty ? palette.textSecondary : (palette.accent == .clear ? palette.danger : palette.accent))
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                        .frame(height: 14)
                    Circle().fill(hasSchedule ? palette.leaf : Color.clear).frame(width: 5, height: 5)
                }
                .frame(maxWidth: .infinity)
                .frame(minHeight: mobile ? 48 : 62, alignment: .top)
                .padding(.top, mobile ? 4 : 6)
                .padding(.horizontal, mobile ? 1 : 2)
                .padding(.bottom, mobile ? 2 : 4)

                if let holiday = info?.holiday {
                    let rest = holiday.type == "HOLIDAY"
                    Text(rest ? "休" : "班")
                        .font(.system(size: 10))
                        .foregroundStyle(rest ? (palette.accent == .clear ? palette.danger : palette.accent) : palette.textSecondary)
                        .padding(.horizontal, 3)
                        .frame(height: 14)
                        .background((rest ? (palette.accent == .clear ? palette.danger : palette.accent) : palette.textSecondary).opacity(0.14), in: RoundedRectangle(cornerRadius: 4, style: .continuous))
                        .padding(.top, 3)
                        .padding(.trailing, 3)
                }
            }
            .frame(maxWidth: .infinity, minHeight: mobile ? 48 : 62)
            .background(isSelected ? palette.leafWash : Color.clear, in: shape)
            .overlay(
                shape.strokeBorder(isSelected ? palette.leaf : Color.clear, lineWidth: 1)
            )
            .contentShape(shape)
            .opacity(cell.inMonth ? 1 : 0.6)
        }
        .buttonStyle(.plain)
        .accessibilityLabel([cell.date, occasion.isEmpty ? lunar : occasion, isToday ? "今天" : "",
                             info?.holiday == nil ? "" : (info?.holiday?.type == "HOLIDAY" ? "休息" : "上班"),
                             hasSchedule ? "有安排" : ""].filter { !$0.isEmpty }.joined(separator: "，"))
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }
}

// MARK: - 近期提醒条

struct ScheduleUpcomingView: View {
    @Environment(AppEnvironment.self) private var env
    let items: [ScheduleItem]
    let onPick: (ScheduleItem) -> Void

    var body: some View {
        let palette = env.theme.palette
        if !items.isEmpty {
            CardBox(padding: 10) {
                HStack(alignment: .center, spacing: 8) {
                    HStack(spacing: 4) {
                        Image(systemName: "bell")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.brand)
                        Text("未来 7 天")
                            .font(.system(size: 13))
                            .foregroundStyle(palette.textSecondary)
                            .fixedSize(horizontal: true, vertical: false)
                    }
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(items) { item in
                                Button {
                                    onPick(item)
                                } label: {
                                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                                        Text(dateLabel(item.date))
                                            .font(.system(size: 13).monospacedDigit())
                                            .foregroundStyle(palette.brand)
                                        Text(item.time?.isEmpty == false ? String((item.time ?? "").prefix(5)) : "全天")
                                            .font(.system(size: 13).monospacedDigit())
                                            .foregroundStyle(palette.textSecondary)
                                        Text(item.displayTitle)
                                            .font(.system(size: 13))
                                            .foregroundStyle(palette.text)
                                            .lineLimit(1)
                                            .frame(maxWidth: 160, alignment: .leading)
                                    }
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 3)
                                    .background(Color.clear, in: Capsule())
                                    .overlay(Capsule().strokeBorder(palette.border, lineWidth: 1))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }
            }
        }
    }

    private func dateLabel(_ date: String?) -> String {
        guard let date, !date.isEmpty else { return "" }
        let today = ScheduleLogic.todayString()
        if date == today { return "今天" }
        if date == ScheduleLogic.addDays(today, 1) { return "明天" }
        return String(date.suffix(5))
    }
}

// MARK: - 当日详情

struct ScheduleDayPanelView: View {
    @Environment(AppEnvironment.self) private var env
    let date: String
    let items: [ScheduleItem]
    let info: ScheduleCalendarDay?
    let isLoggedIn: Bool
    let canShowEmpty: Bool
    let onAlmanac: () -> Void
    let onCreate: () -> Void
    let onRecord: () -> Void
    let hintProvider: (ScheduleItem) -> String
    let recordReadOnlyProvider: (ScheduleItem) -> Bool
    let busyIds: Set<String>
    let onOpen: (ScheduleItem) -> Void
    let onEdit: (ScheduleItem) -> Void
    let onDelete: (ScheduleItem) -> Void
    let onToggle: (ScheduleItem) -> Void

    @State private var recordsExpanded = false
    @State private var anniversariesExpanded = false
    @State private var completedExpanded = false
    @State private var expiryExpanded = false
    @AppStorage("ihomy.schedule.hideRecordCount") private var hideCount = false

    private var lunarText: String {
        guard let info else { return "" }
        return "农历\(info.lunarMonthText ?? "")\(info.lunarText ?? "")"
    }

    private struct CalendarNote: Identifiable {
        let id: String
        let label: String
        let title: String
        let isWorkday: Bool
    }

    private var calendarRows: [CalendarNote] {
        guard let info else { return [] }
        var rows: [CalendarNote] = []
        var seen = Set<String>()
        func push(_ key: String, _ label: String, _ title: String, workday: Bool = false) {
            guard !title.isEmpty, !seen.contains(title) else { return }
            seen.insert(title)
            rows.append(CalendarNote(id: key, label: label, title: title, isWorkday: workday))
        }
        for (index, name) in (info.festivals ?? []).enumerated() {
            push("festival-\(index)", "节日", name)
        }
        push("term", "节气", info.term ?? "")
        if let holiday = info.holiday {
            let rest = holiday.type == "HOLIDAY"
            push("holiday", rest ? "节日" : "上班", holiday.name ?? "", workday: !rest)
        }
        return rows
    }

    var body: some View {
        let palette = env.theme.palette
        let groups = ScheduleLogic.sections(items, signedIn: isLoggedIn)
        return CardBox(padding: 16) {
            VStack(alignment: .leading, spacing: 10) {
                dayHeader(palette)
                Divider()
                if !isLoggedIn {
                    HStack {
                        Text("登录后即可查看和安排家庭日程").font(.subheadline)
                        Spacer(minLength: 0)
                        Button("去登录") { env.router.openMobile(.web(path: "/login", title: "登录")) }
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    }
                }
                if let first = groups.anniversaries.first { row(first) }
                if groups.anniversaries.count > 1 {
                    DisclosureGroup("另有 \(groups.anniversaries.count - 1) 个纪念日", isExpanded: $anniversariesExpanded) {
                        ForEach(Array(groups.anniversaries.dropFirst())) { row($0) }
                    }
                }
                ForEach(groups.scheduled) { row($0) }
                if isLoggedIn && canShowEmpty && groups.scheduled.isEmpty && groups.anniversaries.isEmpty &&
                    groups.expiring.isEmpty && groups.completed.isEmpty {
                    HStack {
                        Text("这天没有安排").foregroundStyle(palette.textSecondary)
                        Spacer()
                        Button("新建日程", action: onCreate)
                            .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                    }
                }
                if let first = groups.expiring.first {
                    DisclosureGroup(isExpanded: $expiryExpanded) {
                        ForEach(groups.expiring) { row($0) }
                    } label: {
                        Text("到期提醒 · \(groups.expiring.count)　\(first.displayTitle)").lineLimit(1)
                    }
                }
                if !groups.completed.isEmpty {
                    DisclosureGroup("已完成 · \(groups.completed.count)", isExpanded: $completedExpanded) {
                        ForEach(groups.completed) { row($0) }
                    }
                }
                if isLoggedIn && date <= ScheduleLogic.todayString() {
                    privateRecords(groups.records, palette)
                }
            }
            .font(.subheadline)
            .foregroundStyle(palette.text)
            .tint(palette.leafInk)
        }
        .onChange(of: date) { _, _ in
            recordsExpanded = false
            anniversariesExpanded = false
            completedExpanded = false
            expiryExpanded = false
        }
        .onChange(of: env.session.familyScopeKey) { _, _ in recordsExpanded = false }
    }

    private func dayHeader(_ palette: ThemePalette) -> some View {
        HStack(spacing: 12) {
            Text(String(date.suffix(2)))
                .font(.system(size: 46, weight: .medium).monospacedDigit())
                .foregroundStyle(palette.leafInk)
            VStack(alignment: .leading, spacing: 2) {
                Text("\(ScheduleLogic.monthOf(date)) 月 · \(ScheduleLogic.weekdayLabel(date))")
                    .font(.headline)
                if ToolsAlmanacEngine.supports(date) {
                    Button(action: onAlmanac) {
                        HStack(spacing: 3) {
                            Text(lunarText.isEmpty ? "老黄历" : "\(lunarText) · 老黄历")
                            Image(systemName: "chevron.right").font(.caption2)
                        }
                        .foregroundStyle(palette.leafInk)
                        .frame(minHeight: 32)
                    }
                    .buttonStyle(.plain)
                } else if !lunarText.isEmpty {
                    Text(lunarText).foregroundStyle(palette.textSecondary)
                }
                if !calendarRows.isEmpty {
                    Text(calendarRows.map { $0.isWorkday ? "调休上班 · \($0.title)" : $0.title }.joined(separator: " · "))
                        .font(.caption).foregroundStyle(palette.accent == .clear ? palette.danger : palette.accent)
                }
            }
            Spacer(minLength: 0)
            Image(systemName: "leaf.fill")
                .font(.largeTitle).foregroundStyle(palette.leaf.opacity(0.36)).accessibilityHidden(true)
        }
    }

    private func privateRecords(_ records: [ScheduleItem], _ palette: ThemePalette) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Divider()
            HStack(spacing: 8) {
                if !records.isEmpty {
                    Button {
                        recordsExpanded.toggle()
                    } label: {
                        Label(hideCount ? "我的记录" : "我的记录 · \(records.count) 次",
                              systemImage: recordsExpanded ? "chevron.down" : "chevron.right")
                    }
                    .accessibilityValue(recordsExpanded ? "已展开" : "已收起")
                    Button { hideCount.toggle() } label: {
                        Image(systemName: hideCount ? "eye.slash" : "eye")
                            .frame(width: 32, height: 40)
                    }
                    .accessibilityLabel(hideCount ? "显示次数" : "隐藏次数")
                } else {
                    Label("我的记录", systemImage: "lock")
                }
                Spacer(minLength: 0)
                Button(date == ScheduleLogic.todayString() ? "记一笔" : "补记当天", action: onRecord)
                    .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
            }
            if recordsExpanded { ForEach(records) { row($0) } }
        }
    }

    private func row(_ item: ScheduleItem) -> some View {
        ScheduleRowView(item: item, hint: hintProvider(item), recordReadOnly: recordReadOnlyProvider(item),
                        canEdit: isLoggedIn, busy: busyIds.contains("toggle-\(item.identity)"),
                        onOpen: { onOpen(item) }, onEdit: { onEdit(item) },
                        onDelete: { onDelete(item) }, onToggle: { onToggle(item) })
    }
}

// MARK: - 待安排

struct ScheduleUndatedView: View {
    @Environment(AppEnvironment.self) private var env
    let items: [UndatedItem]
    var highlightedRow: String? = nil
    let onArrange: (UndatedItem) -> Void
    let onEdit: (UndatedItem) -> Void
    let onDelete: (UndatedItem) -> Void
    let onToggle: (UndatedItem) -> Void
    let onOpenPlan: (UndatedItem) -> Void

    var body: some View {
        let palette = env.theme.palette
        if !items.isEmpty {
            CardBox(padding: 16) {
                VStack(alignment: .leading, spacing: 10) {
                    Text("待安排（\(items.count)）")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(palette.textSecondary)
                    VStack(alignment: .leading, spacing: 6) {
                        ForEach(items) { item in
                            undatedRow(item, palette: palette)
                                .background(item.id == highlightedRow ? palette.brand.opacity(0.14) : Color.clear,
                                            in: RoundedRectangle(cornerRadius: 10))
                                .id(item.id)
                        }
                    }
                }
            }
        }
    }

    private func undatedRow(_ item: UndatedItem, palette: ThemePalette) -> some View {
        let isTask = item.kind == "PLAN_TASK"
        let done = item.done == true
        return ViewThatFits(in: .horizontal) {
            if !env.layout.isMobileLayout {
                HStack(spacing: 8) {
                    toggle(item, done: done, palette: palette)
                    rowText(item, isTask: isTask, done: done, palette: palette, compact: false)
                    rowActions(item, isTask: isTask, palette: palette)
                }
            }
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 8) {
                    toggle(item, done: done, palette: palette)
                    rowText(item, isTask: isTask, done: done, palette: palette, compact: true)
                }
                rowActions(item, isTask: isTask, palette: palette)
                    .frame(maxWidth: .infinity, alignment: .trailing)
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 4)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(palette.card, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).strokeBorder(palette.border, lineWidth: 1))
    }

    private func toggle(_ item: UndatedItem, done: Bool, palette: ThemePalette) -> some View {
        Button {
            onToggle(item)
        } label: {
            Image(systemName: done ? "checkmark.square.fill" : "square")
                .font(.system(size: 16, weight: .medium))
                .foregroundStyle(done ? palette.brand : palette.textSecondary)
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(done ? "取消完成" : "完成")
        .accessibilityHint(item.title ?? "")
        .accessibilityIdentifier("schedule-undated-toggle-\(item.id)")
    }

    private func rowText(_ item: UndatedItem, isTask: Bool, done: Bool, palette: ThemePalette, compact: Bool) -> some View {
        let layout = compact ? AnyLayout(VStackLayout(alignment: .leading, spacing: 3))
                             : AnyLayout(HStackLayout(spacing: 8))
        return layout {
            Text(item.title ?? "")
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(palette.text)
                .strikethrough(done)
                .lineLimit(compact ? 2 : 1)
                .opacity(done ? 0.82 : 1)
            Text(isTask ? "属于「\(item.planTitle ?? "")」" : "创建于 \(item.createdAt ?? "—")")
                .font(.system(size: 12))
                .foregroundStyle(palette.textSecondary)
                .lineLimit(compact ? 2 : 1)
        }
        .fixedSize(horizontal: !compact, vertical: true)
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func rowActions(_ item: UndatedItem, isTask: Bool, palette: ThemePalette) -> some View {
        HStack(spacing: 2) {
            if !isTask {
                Button {
                    onArrange(item)
                } label: {
                    Text("安排日期").frame(minHeight: 32).contentShape(Rectangle())
                }
                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                .accessibilityHint(item.title ?? "")
                .accessibilityIdentifier("schedule-undated-arrange-\(item.id)")
            }
            if isTask {
                Button {
                    onOpenPlan(item)
                } label: {
                    Image(systemName: "eye")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("查看计划")
                .accessibilityHint(item.title ?? "")
                .accessibilityIdentifier("schedule-undated-open-\(item.id)")
            } else {
                Button {
                    onEdit(item)
                } label: {
                    Image(systemName: "pencil")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("编辑")
                .accessibilityHint(item.title ?? "")
                .accessibilityIdentifier("schedule-undated-edit-\(item.id)")
            }
            Button {
                onDelete(item)
            } label: {
                Image(systemName: "trash")
                    .font(.system(size: 13))
                    .foregroundStyle(palette.danger)
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("删除")
            .accessibilityHint(item.title ?? "")
            .accessibilityIdentifier("schedule-undated-delete-\(item.id)")
        }
        .fixedSize(horizontal: true, vertical: false)
    }
}

// MARK: - 清单列表

struct ScheduleListModeView: View {
    @Environment(AppEnvironment.self) private var env
    let groups: [DayGroup]
    var highlightedRow: String? = nil
    let loading: Bool
    let isLoggedIn: Bool
    let hintProvider: (ScheduleItem) -> String
    let recordReadOnlyProvider: (ScheduleItem) -> Bool
    let busyIds: Set<String>
    let onOpen: (ScheduleItem) -> Void
    let onEdit: (ScheduleItem) -> Void
    let onDelete: (ScheduleItem) -> Void
    let onToggle: (ScheduleItem) -> Void

    var body: some View {
        let palette = env.theme.palette
        VStack(alignment: .leading, spacing: 14) {
            if groups.isEmpty && !loading {
                CardBox(padding: 28) {
                    Text("这段时间还没有日程")
                        .font(.system(size: 13))
                        .foregroundStyle(palette.textSecondary)
                        .frame(maxWidth: .infinity)
                }
            }
            ForEach(groups) { group in
                VStack(alignment: .leading, spacing: 8) {
                    HStack(alignment: .firstTextBaseline, spacing: 10) {
                        Text(groupTitle(group.date))
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(palette.text)
                        Text("\(group.items.count)")
                            .font(.system(size: 12))
                            .foregroundStyle(palette.textSecondary)
                        Spacer(minLength: 0)
                    }
                    .padding(.leading, 10)
                    .overlay(alignment: .leading) {
                        Rectangle()
                            .fill(palette.accent == .clear ? palette.danger : palette.accent)
                            .frame(width: 3)
                    }
                    VStack(alignment: .leading, spacing: 8) {
                        ForEach(group.items) { item in
                            ScheduleRowView(
                                item: item,
                                hint: hintProvider(item),
                                recordReadOnly: recordReadOnlyProvider(item),
                                canEdit: isLoggedIn,
                                busy: busyIds.contains("toggle-\(item.identity)"),
                                onOpen: { onOpen(item) },
                                onEdit: { onEdit(item) },
                                onDelete: { onDelete(item) },
                                onToggle: { onToggle(item) }
                            )
                            .overlay {
                                if item.id == highlightedRow {
                                    RoundedRectangle(cornerRadius: 10).stroke(palette.brand, lineWidth: 2)
                                        .allowsHitTesting(false)
                                }
                            }
                            .id(item.id)
                        }
                    }
                }
            }
        }
    }

    private func groupTitle(_ date: String) -> String {
        let parts = date.split(separator: "-")
        let month = parts.count > 1 ? (Int(parts[1]) ?? 0) : 0
        let day = parts.count > 2 ? (Int(parts[2]) ?? 0) : 0
        return "\(month) 月 \(day) 日 \(ScheduleLogic.weekdayLabel(date))"
    }
}

// MARK: - 桌面浮层轻提示

struct ScheduleToastOverlay: ViewModifier {
    @Environment(AppEnvironment.self) private var env
    let text: String?
    let style: MobileToastStyle

    func body(content: Content) -> some View {
        content.overlay(alignment: .top) {
            if let text, !env.layout.isMobileLayout {
                let palette = env.theme.palette
                let tint: Color = {
                    switch style {
                    case .success: return palette.green
                    case .warning: return palette.warning
                    case .error: return palette.danger
                    default: return palette.textSecondary
                    }
                }()
                Text(text)
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(palette.text)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 9)
                    .background(palette.card, in: Capsule())
                    .overlay(Capsule().strokeBorder(tint.opacity(0.5), lineWidth: 1))
                    .shadow(color: Color.black.opacity(0.12), radius: 12, y: 4)
                    .padding(.top, 8)
                    .transition(.opacity)
            }
        }
    }
}

extension View {
    func scheduleToast(_ text: String?, style: MobileToastStyle = .normal) -> some View {
        modifier(ScheduleToastOverlay(text: text, style: style))
    }
}
