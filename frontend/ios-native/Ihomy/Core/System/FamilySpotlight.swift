import CoreSpotlight
import UniformTypeIdentifiers
import Foundation

/// 搜索索引只有固定工具名，不含家庭、用户、照片、事项、查询词或健康内容。
@MainActor
enum FamilySpotlight {
    private static let domain = "top.ihomy.app.family-tools"
    private static let tools = [
        ("scan", "扫一扫", "家庭标签与物品查找"),
        ("timer", "厨房计时", "设置倒计时"),
        ("today", "今日安排", "查看家庭日程"),
        ("shopping", "购物清单", "查看家庭采购项")
    ]
    private static var pending: Task<Void, Never>?

    static func update(_ env: AppEnvironment) {
        let context = try? FamilyActions(env)
        let previous = pending
        // 同一域的清空和建立按顺序进行，切家后的清理不能被迟到的建立覆盖。
        pending = Task {
            await previous?.value
            guard CSSearchableIndex.isIndexingAvailable() else { return }
            let index = CSSearchableIndex.default()
            do {
                try await index.deleteSearchableItems(withDomainIdentifiers: [domain])
                guard let context else { return }
                try context.verify()
                let entries = tools.map { key, title, caption in
                    let attributes = CSSearchableItemAttributeSet(contentType: .item)
                    attributes.title = title
                    attributes.contentDescription = caption
                    return CSSearchableItem(uniqueIdentifier: domain + "." + key, domainIdentifier: domain,
                                            attributeSet: attributes)
                }
                try await index.indexSearchableItems(entries)
            } catch {
                // Spotlight 被关闭时不影响应用内入口。
            }
        }
    }

    static func open(_ activity: NSUserActivity) async {
        guard let id = activity.userInfo?[CSSearchableItemActivityIdentifier] as? String,
              let target = tools.first(where: { id == domain + "." + $0.0 }),
              let env = try? await FamilyShortcut.ready(), (try? FamilyActions(env)) != nil else { return }
        switch target.0 {
        case "scan": env.quickTool = .scan
        case "timer": env.quickTool = .timer
        case "today": env.handle(link: "/plan?date=\(IhomyDate.string(Date()))")
        case "shopping": env.router.open(.wish)
        default: break
        }
    }
}
