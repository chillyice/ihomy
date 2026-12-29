import Foundation

/// 仅供手表应用和表盘使用的本机容器。没有手机端共享存储，也不保存任何页面或操作。
enum WristGlanceStore {
    static let kind = "IhomyWatchGlance"
    private static let key = "ihomy.glance.v1"
    private static var store: UserDefaults? { UserDefaults(suiteName: "group.top.ihomy.app.watch") }

    static var latest: WristUpdate? {
        guard let data = store?.data(forKey: key) else { return nil }
        return try? JSONDecoder().decode(WristUpdate.self, from: data)
    }

    static func accept(_ data: Data, now: Date) -> WristUpdate? {
        guard data.count <= 512, let update = try? JSONDecoder().decode(WristUpdate.self, from: data),
              update.supersedes(latest, at: now), let store else { return nil }
        store.set(data, forKey: key)
        return update
    }
}
