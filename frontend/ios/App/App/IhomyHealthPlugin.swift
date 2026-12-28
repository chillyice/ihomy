import Foundation
#if canImport(Capacitor)
import Capacitor
#endif
import Security
import HealthKit
import UIKit

enum HealthFailure: String, Error {
    case unavailable = "UNAVAILABLE"
    case unsupported = "UNSUPPORTED"
    case entitlement = "MISSING_ENTITLEMENT"
    case permission = "AUTH_REQUIRED"
    case login = "LOGIN_REQUIRED"
    case failed = "SYNC_FAILED"
    case network = "NETWORK"
    case busy = "BUSY"

    static func classify(_ error: Error) -> HealthFailure {
        if let failure = error as? HealthFailure { return failure }
        if error is URLError { return .network }
        let ns = error as NSError
        if ns.domain == HKErrorDomain {
            if ns.code == HKError.Code.errorAuthorizationNotDetermined.rawValue { return .permission }
            if ns.localizedDescription.lowercased().contains("entitlement") { return .entitlement }
            return .unavailable
        }
        return .failed
    }
}

/// 仅保存限权的 hk_ 令牌。登录凭证只用于当次前台同步，锁屏时不访问钥匙串。
private enum HealthKeychain {
    static let query: [String: Any] = [
        kSecClass as String: kSecClassGenericPassword,
        kSecAttrService as String: "top.ihomy.health.auto",
        kSecAttrAccount as String: "ingest"
    ]

    static func erase() {
        SecItemDelete(query as CFDictionary)
    }

    static func store(_ token: String, owner: String, id: String) throws {
        let bytes = try JSONSerialization.data(withJSONObject: ["owner": owner, "id": id, "token": token])
        let attrs: [String: Any] = [kSecValueData as String: bytes,
                                    kSecAttrAccessible as String: kSecAttrAccessibleWhenUnlockedThisDeviceOnly]
        let code = SecItemUpdate(query as CFDictionary, attrs as CFDictionary)
        if code == errSecItemNotFound {
            let item = query.merging(attrs) { _, rhs in rhs }
            guard SecItemAdd(item as CFDictionary, nil) == errSecSuccess else { throw HealthFailure.failed }
        } else if code != errSecSuccess {
            throw HealthFailure.failed
        }
    }

    static func read(owner: String, id: String) -> String? {
        var request = query
        request[kSecReturnData as String] = true
        var item: CFTypeRef?
        guard SecItemCopyMatching(request as CFDictionary, &item) == errSecSuccess,
              let data = item as? Data,
              let values = try? JSONSerialization.jsonObject(with: data) as? [String: String],
              values["owner"] == owner, values["id"] == id,
              let token = values["token"], token.hasPrefix("hk_") else { return nil }
        return token
    }
}

/// 不跟随跳转，防止把健康数据或凭证发送到其他地址。
private final class HealthTransport: NSObject, URLSessionTaskDelegate {
    static let shared = HealthTransport()
    private let session = URLSession(configuration: .ephemeral)

    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
        completionHandler(nil)
    }

    func send(token: String, body: [String: Any]? = nil) async throws -> [String: Any] {
        let endpoint = body == nil ? "/health/ping" : "/health/ingest"
        #if canImport(Capacitor)
        guard let url = URL(string: IhomyAPI.base + endpoint), url.scheme == "https",
              url.host == "ihomy.top" else { throw HealthFailure.failed }
        #else
        let url = AppConfig.apiBaseURL.appendingPathComponent(String(endpoint.dropFirst()))
        guard url.scheme == "https", AppConfig.isSameOrigin(url) else { throw HealthFailure.failed }
        #endif
        var request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 20)
        request.httpShouldHandleCookies = false
        request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        if let body {
            request.httpMethod = "POST"
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
            request.httpBody = try JSONSerialization.data(withJSONObject: body)
        }
        let (bytes, response) = try await session.data(for: request, delegate: self)
        guard let http = response as? HTTPURLResponse else { throw HealthFailure.network }
        if [401, 403].contains(http.statusCode) { throw HealthFailure.login }
        guard http.statusCode == 200,
              let json = try JSONSerialization.jsonObject(with: bytes) as? [String: Any],
              json["code"] as? Int == 0, let data = json["data"] as? [String: Any] else {
            throw HealthFailure.failed
        }
        return data
    }

    func verify(token: String, owner: String) async throws {
        let data = try await send(token: token)
        guard IhomyHealthBatch.ownerMatches(data["userId"], owner) else { throw HealthFailure.login }
    }
}

actor IhomyHealthSync {
    static let shared = IhomyHealthSync()
    private let prefs = UserDefaults.standard
    private enum Key {
        static let owner = "health.ios.owner"
        static let asked = "health.ios.requested"
        static let tokenID = "health.ios.tokenId"
        static let last = "health.ios.last"
        static let lastTry = "health.ios.lastAttempt"
    }
    private var owner: String { prefs.string(forKey: Key.owner) ?? "" }
    private var tokenID: String { prefs.string(forKey: Key.tokenID) ?? "" }
    private var asked: Bool { prefs.bool(forKey: Key.asked) }
    private var foregroundReady = false
    private var generation = 0
    private var syncing = false

    private func check(_ account: String, _ revision: Int? = nil) throws {
        guard !account.isEmpty, account == owner, revision == nil || generation == revision else {
            throw HealthFailure.login
        }
        try Task.checkCancellation()
    }

    private func disable() {
        generation += 1
        prefs.removeObject(forKey: Key.tokenID)
        prefs.removeObject(forKey: Key.lastTry)
        HealthKeychain.erase()
    }

    func setAccount(_ account: String) {
        if owner != account || account.isEmpty {
            disable()
            prefs.removeObject(forKey: Key.asked)
            prefs.removeObject(forKey: Key.last)
            prefs.set(account, forKey: Key.owner)
        }
        foregroundReady = !account.isEmpty
    }

    func status(_ account: String) throws -> [String: Any] {
        try check(account)
        var data = prefs.dictionary(forKey: Key.last) ?? ["at": 0, "ok": false]
        data["auto"] = !tokenID.isEmpty
        data["syncing"] = syncing
        data["requested"] = asked
        if !tokenID.isEmpty { data["tokenId"] = tokenID }
        return data
    }

    func request(_ account: String) async throws {
        try check(account)
        guard HKHealthStore.isHealthDataAvailable() else { throw HealthFailure.unsupported }
        let revision = generation
        try await IhomyHealthReader.shared.requestAuthorization()
        try check(account, revision)
        // iOS 为保护隐私不会告知哪些读取选项被拒绝。
        prefs.set(true, forKey: Key.asked)
    }

    func enable(_ account: String, token: String, id: String) async throws {
        try check(account)
        guard asked else { throw HealthFailure.permission }
        guard token.hasPrefix("hk_"), !id.isEmpty else { throw HealthFailure.login }
        let revision = generation
        try await HealthTransport.shared.verify(token: token, owner: account)
        try check(account, revision)
        try HealthKeychain.store(token, owner: account, id: id)
        generation += 1
        prefs.set(id, forKey: Key.tokenID)
        prefs.removeObject(forKey: Key.lastTry)
    }

    func clear(_ account: String) throws -> [String: Any] {
        try check(account)
        let previous = tokenID
        disable()
        return ["ownerId": account, "tokenId": previous, "auto": false]
    }

    func refreshIfNeeded(background: Bool = false, expectedOwner: String? = nil) async {
        let revision = generation
        guard expectedOwner == nil || owner == expectedOwner else { return }
        guard background || foregroundReady, !syncing, asked, !owner.isEmpty, !tokenID.isEmpty,
              HKHealthStore.isHealthDataAvailable(),
              await MainActor.run(body: { UIApplication.shared.isProtectedDataAvailable }) else { return }
        let now = Date().timeIntervalSince1970
        guard !Task.isCancelled, generation == revision, !syncing, asked, !owner.isEmpty, !tokenID.isEmpty,
              IhomyHealthBatch.shouldRefresh(now: now, lastAttempt: prefs.double(forKey: Key.lastTry)),
              let token = HealthKeychain.read(owner: owner, id: tokenID) else { return }
        _ = try? await sync(owner, token: token, days: 7, automatic: true)
    }

    func sync(_ account: String, token: String, days: Int, automatic: Bool = false) async throws -> [String: Any] {
        try check(account)
        guard !syncing else { throw HealthFailure.busy }
        guard asked else { throw HealthFailure.permission }
        guard !token.isEmpty, automatic == token.hasPrefix("hk_") else { throw HealthFailure.login }
        guard HKHealthStore.isHealthDataAvailable() else { throw HealthFailure.unsupported }
        syncing = true
        defer { syncing = false }
        let revision = generation
        prefs.set(Date().timeIntervalSince1970, forKey: Key.lastTry)
        var summary: [String: Any] = ["at": Date().timeIntervalSince1970 * 1000, "message": "", "ok": false]
        do {
            let result = try await IhomyHealthReader.shared.read(days: min(7, max(1, days)))
            try check(account, revision)
            var skipped = result.skippedCount
            let batches = IhomyHealthBatch.make(samples: result.samples, sleep: result.sleep,
                                                workouts: result.workouts, timezone: result.timezone, skipped: &skipped)
            var totals = ["accepted": 0, "duplicated": 0, "rejected": 0, "skipped": skipped]
            summary["failedCount"] = result.failedCount
            summary["metricCount"] = result.metricCount
            summary["requests"] = 0
            if !batches.isEmpty {
                try await HealthTransport.shared.verify(token: token, owner: account)
            }
            for (index, batch) in batches.enumerated() {
                try check(account, revision)
                let response = try await HealthTransport.shared.send(token: token, body: batch)
                try check(account, revision)
                for key in ["accepted", "duplicated", "rejected", "skipped"] {
                    totals[key, default: 0] += response[key] as? Int ?? 0
                }
                summary["requests"] = index + 1
            }
            for (key, value) in totals { summary[key] = value }
            summary["ok"] = totals["rejected"] == 0 && result.failedCount == 0
            prefs.set(summary, forKey: Key.last)
            var completed = try status(account)
            completed["syncing"] = false
            return completed
        } catch {
            if generation == revision && account == owner && !Task.isCancelled {
                let reason = HealthFailure.classify(error)
                summary["message"] = reason.rawValue
                prefs.set(summary, forKey: Key.last)
                if automatic && reason == .login { disable() }
            }
            throw error
        }
    }
}

#if canImport(Capacitor)
@objc(IhomyHealthPlugin)
class IhomyHealthPlugin: CAPPlugin, CAPBridgedPlugin {
    let identifier = "IhomyHealthPlugin"
    let jsName = "HealthData"
    let pluginMethods: [CAPPluginMethod] = [
        "setAccount", "isAvailable", "requestPermissions", "lastSync", "sync", "setAutoSync", "clearAutoSync"
    ].map { CAPPluginMethod(name: $0, returnType: CAPPluginReturnPromise) }

    private func performHealth(_ call: CAPPluginCall,
                               _ work: @escaping (IhomyHealthSync, String) async throws -> [String: Any]) {
        let owner = call.getString("ownerId") ?? ""
        Task {
            do {
                call.resolve(try await work(.shared, owner))
            } catch {
                let code = HealthFailure.classify(error).rawValue
                call.reject(code, code)
            }
        }
    }

    @objc func isAvailable(_ call: CAPPluginCall) {
        guard HKHealthStore.isHealthDataAvailable() else {
            call.resolve(["available": false, "status": "UNSUPPORTED"])
            return
        }
        // 仅检查当前签名能否请求授权，绝不在启动或打开设置时弹授权框。
        let reader = IhomyHealthReader.shared
        reader.store.getRequestStatusForAuthorization(toShare: [], read: reader.readTypes) { _, error in
            if let error {
                let reason = HealthFailure.classify(error)
                call.resolve(["available": false, "status": reason.rawValue])
            } else {
                call.resolve(["available": true, "status": "OK"])
            }
        }
    }

    @objc func setAccount(_ call: CAPPluginCall) {
        performHealth(call) { sync, owner in
            await sync.setAccount(owner)
            if !owner.isEmpty { Task { await sync.refreshIfNeeded() } }
            return [:]
        }
    }

    @objc override func requestPermissions(_ call: CAPPluginCall) {
        performHealth(call) { sync, owner in
            try await sync.request(owner)
            return ["requested": true]
        }
    }

    @objc func lastSync(_ call: CAPPluginCall) {
        performHealth(call) { sync, owner in try await sync.status(owner) }
    }

    @objc func sync(_ call: CAPPluginCall) {
        let token = call.getString("token") ?? ""
        let days = call.getInt("days") ?? 7
        performHealth(call) { sync, owner in try await sync.sync(owner, token: token, days: days) }
    }

    @objc func setAutoSync(_ call: CAPPluginCall) {
        let token = call.getString("token") ?? ""
        let id = call.getString("tokenId") ?? ""
        performHealth(call) { sync, owner in
            try await sync.enable(owner, token: token, id: id)
            IhomyBackground.schedule()
            Task { await sync.refreshIfNeeded() }
            return ["auto": true]
        }
    }

    @objc func clearAutoSync(_ call: CAPPluginCall) {
        performHealth(call) { sync, owner in try await sync.clear(owner) }
    }
}
#endif
