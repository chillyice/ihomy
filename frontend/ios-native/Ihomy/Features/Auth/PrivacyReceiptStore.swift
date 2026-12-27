import Foundation

/// 注销回执按部署与账号隔离。未登录时只允许查询本机最近保存的回执。
struct PrivacyReceiptStore {
    let defaults: UserDefaults
    let origin: URL

    init(defaults: UserDefaults = .standard, origin: URL = AppConfig.serverOrigin) {
        self.defaults = defaults
        self.origin = origin
    }

    private var receiptPrefix: String { "ihomy.store.receipt.v2.\(origin.absoluteString)." }
    private var pointer: String { receiptPrefix + "last" }

    func key(for userID: Int64) -> String { receiptPrefix + String(userID) }

    var latestKey: String? {
        if let latest = defaults.string(forKey: pointer), latest.hasPrefix(receiptPrefix),
           latest != pointer, defaults.string(forKey: latest) != nil { return latest }
        // 旧版本没有记录服务器和账号，保留主站登录页查询，禁止带到其他部署。
        let legacy = "ihomy.store.receipt"
        if origin.host == "ihomy.top", origin.scheme == "https", origin.port == nil,
           defaults.string(forKey: legacy) != nil { return legacy }
        return nil
    }

    func read(_ key: String?) -> String {
        guard let key else { return "" }
        return defaults.string(forKey: key) ?? ""
    }

    func write(_ value: String, key: String) {
        guard key.hasPrefix(receiptPrefix), !value.isEmpty else { return }
        defaults.set(value, forKey: key)
        defaults.set(key, forKey: pointer)
    }

    func remove(_ key: String?, matching value: String) {
        guard let key, !value.isEmpty, read(key) == value else { return }
        defaults.removeObject(forKey: key)
        if defaults.string(forKey: pointer) == key { defaults.removeObject(forKey: pointer) }
    }

    static func rejected(_ error: Error) -> Bool {
        guard let failure = error as? APIError else { return false }
        switch failure {
        case .business: return true
        case .http(let status, _): return (400..<500).contains(status) && status != 408
        default: return false
        }
    }
}
