import Foundation
import LocalAuthentication
import SwiftUI

// MARK: - 保险箱数据模型(对应 Web views/vault/Vault.vue 与后端 VaultController / VaultService)

/// 列表条目:服务端只返回固定掩码,明文仅由 /vault/{id}/password 或 /vault/{id}/secret 二次校验后返回。
struct VaultItem: Decodable, Identifiable, Equatable {
    let id: Int64
    let kind: String?
    let name: String?
    let category: String?
    let username: String?
    let passwordMasked: String?
    let secretMasked: String?
    let url: String?
    let tags: String?
    let note: String?
    let ownerId: Int64?
    let ownerName: String?
    let visibility: String?
    let createdAt: String?
    let updatedAt: String?

    /// 兼容旧数据缺省 kind(后端 DictConst.vaultKind 默认 CREDENTIAL)。
    var normalizedKind: String {
        if let kind, !kind.isEmpty { return kind }
        return "CREDENTIAL"
    }

    var displayName: String { name ?? "" }
    var isSecret: Bool { normalizedKind == "SECRET" }
    var kindLabel: String { VaultDict.kind(normalizedKind) }
    var categoryLabel: String { VaultDict.category(category) }
    var ownerDisplayName: String {
        if let ownerName, !ownerName.isEmpty { return ownerName }
        return "未知成员"
    }

    /// Web: item.updatedAt.slice(0, 10)
    var updatedDateText: String {
        guard let updatedAt, !updatedAt.isEmpty else { return "" }
        return String(updatedAt.prefix(10))
    }

    /// Web: item.tags ? item.tags.split(',').filter(Boolean) : []
    var tagList: [String] {
        guard let tags, !tags.isEmpty else { return [] }
        return tags.split(separator: ",")
            .map { String($0).trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
    }

    var hasPassword: Bool {
        if let passwordMasked, !passwordMasked.isEmpty { return true }
        return false
    }

    var hasSecret: Bool {
        if let secretMasked, !secretMasked.isEmpty { return true }
        return false
    }

    var hasUsername: Bool {
        if let username, !username.isEmpty { return true }
        return false
    }

    var hasUrl: Bool {
        if let url, !url.isEmpty { return true }
        return false
    }

    var hasNote: Bool {
        if let note, !note.isEmpty { return true }
        return false
    }
}

/// 新增/编辑共用表单体(对应 VaultItemDTO;password/secret 留空表示不改密文)。
struct VaultItemRequest: Encodable {
    let kind: String
    let name: String
    let category: String
    let username: String
    let password: String
    let secret: String
    let url: String
    let tags: String
    let note: String
    let visibility: String
}

struct VaultRevealRequest: Encodable {
    let password: String
}

struct VaultRevealResponse: Decodable {
    let password: String?
    let secret: String?
}

// MARK: - 文案与字典(与 Web i18n vault / vault_category / vault_kind 对齐)

enum VaultDict {
    static let categories = ["SITE", "APP", "BANK", "SOCIAL", "DEVICE", "WIFI", "OTHER"]
    static let tagSuggestions = ["家庭共用", "常用", "重要", "会员", "工作"]
    /// Web STRENGTH_COLORS: 0 最弱 → 4 很强。
    static let strengthHex: [UInt32] = [0xC0453C, 0xD9772F, 0xC9A227, 0x6B9B6B, 0x4A7F5F]

    static func category(_ value: String?) -> String {
        switch value ?? "" {
        case "SITE": return "网站"
        case "APP": return "应用"
        case "BANK": return "银行卡"
        case "SOCIAL": return "社交"
        case "DEVICE": return "设备"
        case "WIFI": return "无线网络"
        case "OTHER": return "其他"
        default: return value ?? ""
        }
    }

    static func kind(_ value: String?) -> String {
        switch value ?? "CREDENTIAL" {
        case "SECRET": return "保密文本"
        case "CREDENTIAL": return "账号密码"
        default: return value ?? ""
        }
    }
}

/// 密码二次校验通过后的动作:reveal 显示在卡片上 / copy 直接复制。
enum VaultRevealAction {
    case reveal
    case copy
}

// MARK: - 密码生成与强度评估(逐行对应 Web utils/password.js)

struct VaultPasswordOptions: Equatable {
    var length: Int = 16
    var upper: Bool = true
    var lower: Bool = true
    var digit: Bool = true
    var symbol: Bool = true
    var noAmbiguous: Bool = false
}

enum VaultPasswordGenerator {
    private static let lowerPool = "abcdefghijklmnopqrstuvwxyz"
    private static let upperPool = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private static let digitPool = "0123456789"
    private static let symbolPool = "!@#$%^&*()-_=+[]{};:,.?/"
    private static let ambiguousChars: Set<Character> = Set("0O1lI")

    /// 生成随机密码:先保证勾选的字符集各出现一次,再补齐长度并做 Fisher-Yates 洗牌。
    /// 随机数用 SystemRandomNumberGenerator + 拒绝采样,对齐 Web crypto.getRandomValues 的无模偏策略。
    static func generate(_ options: VaultPasswordOptions) -> String {
        let strip: (String) -> String = { pool in
            guard options.noAmbiguous else { return pool }
            return String(pool.filter { !ambiguousChars.contains($0) })
        }
        var pools: [String] = []
        if options.lower {
            let pool = strip(lowerPool)
            if !pool.isEmpty { pools.append(pool) }
        }
        if options.upper {
            let pool = strip(upperPool)
            if !pool.isEmpty { pools.append(pool) }
        }
        if options.digit {
            let pool = strip(digitPool)
            if !pool.isEmpty { pools.append(pool) }
        }
        if options.symbol {
            let pool = strip(symbolPool)
            if !pool.isEmpty { pools.append(pool) }
        }
        guard !pools.isEmpty else { return "" }

        let all = Array(pools.joined())
        let requested = options.length > 0 ? options.length : 16
        let size = max(4, min(64, requested))
        var rng = SystemRandomNumberGenerator()
        var chars: [Character] = []
        for pool in pools {
            let charsInPool = Array(pool)
            chars.append(charsInPool[randomInt(charsInPool.count, using: &rng)])
        }
        while chars.count < size {
            chars.append(all[randomInt(all.count, using: &rng)])
        }
        if chars.count > 1 {
            for index in stride(from: chars.count - 1, through: 1, by: -1) {
                let target = randomInt(index + 1, using: &rng)
                chars.swapAt(index, target)
            }
        }
        return String(chars)
    }

    private static func randomInt(_ max: Int, using rng: inout SystemRandomNumberGenerator) -> Int {
        guard max > 0 else { return 0 }
        let bound = UInt64(UInt32.max)
        let limit = (bound / UInt64(max)) * UInt64(max)
        while true {
            let value = UInt64(UInt32.random(in: 0...UInt32.max, using: &rng))
            if value < limit { return Int(value % UInt64(max)) }
        }
    }
}

struct VaultStrength: Equatable {
    let score: Int
    let labelKey: String
    let hints: [String]

    var label: String { VaultPasswordStrength.label(labelKey) }
    var hintText: String {
        hints.map { VaultPasswordStrength.hint($0) }.joined(separator: "；")
    }
}

enum VaultPasswordStrength {
    private static let commonPasswords = [
        "password", "123456", "qwerty", "abc123", "admin", "iloveyou", "888888", "111111"
    ]
    private static let labelKeys = ["veryWeak", "weak", "fair", "good", "strong"]

    /// Web passwordStrength:得分 0~4,常见弱密码或长度 < 6 直接 0;
    /// 单一字符重复与连续序列(不少于 6 位)降一档;提示 longer / mix。
    static func evaluate(_ password: String) -> VaultStrength {
        let units = Array(password.utf16)
        if units.isEmpty {
            return VaultStrength(score: 0, labelKey: "empty", hints: [])
        }
        let lower = password.lowercased()
        if units.count < 6 || commonPasswords.contains(where: { lower.contains($0) }) {
            return VaultStrength(score: 0, labelKey: "veryWeak", hints: ["common"])
        }

        var score = 0
        if units.count >= 8 { score += 1 }
        if units.count >= 12 { score += 1 }
        if units.count >= 16 { score += 1 }

        let hasLower = units.contains { $0 >= 97 && $0 <= 122 }
        let hasUpper = units.contains { $0 >= 65 && $0 <= 90 }
        let hasDigit = units.contains { $0 >= 48 && $0 <= 57 }
        let hasOther = units.contains { unit in
            !((unit >= 65 && unit <= 90) || (unit >= 97 && unit <= 122) || (unit >= 48 && unit <= 57))
        }
        var kinds = 0
        if hasLower { kinds += 1 }
        if hasUpper { kinds += 1 }
        if hasDigit { kinds += 1 }
        if hasOther { kinds += 1 }
        if kinds >= 2 { score += 1 }
        if kinds >= 3 { score += 1 }

        let allSame = units.count > 1 && units.allSatisfy { $0 == units[0] }
        if allSame || isSequential(units) { score -= 1 }
        score = max(0, min(4, score))

        var hints: [String] = []
        if units.count < 12 { hints.append("longer") }
        if kinds < 3 { hints.append("mix") }
        return VaultStrength(score: score, labelKey: labelKeys[score], hints: hints)
    }

    private static func isSequential(_ units: [UInt16]) -> Bool {
        guard units.count >= 6 else { return false }
        var up = true
        var down = true
        for index in 1..<units.count {
            let delta = Int(units[index]) - Int(units[index - 1])
            if delta != 1 { up = false }
            if delta != -1 { down = false }
            if !up && !down { return false }
        }
        return up || down
    }

    static func label(_ key: String) -> String {
        switch key {
        case "empty": return "未设置"
        case "veryWeak": return "很弱"
        case "weak": return "偏弱"
        case "fair": return "一般"
        case "good": return "较强"
        case "strong": return "很强"
        default: return ""
        }
    }

    static func hint(_ key: String) -> String {
        switch key {
        case "common": return "这是常见弱密码，请务必更换"
        case "longer": return "长度至少 12 位更稳妥"
        case "mix": return "混合大小写、数字与符号更稳妥"
        default: return ""
        }
    }

    static func colorHex(_ score: Int) -> UInt32 {
        VaultDict.strengthHex[max(0, min(4, score))]
    }
}

// MARK: - 指纹门(对应 Web native/biometric.js;仅本地遮挡,密码明文仍由服务端校验)

enum VaultBiometric {
    /// 与 Web localStorage 同名的开关与免验截止时间戳(毫秒)
    static let enabledKey = "ihomy:vault:bio:on"
    static let untilKey = "ihomy:vault:bio:until"
    private static let scopeKey = "ihomy:vault:bio:scope"
    /// 一次解锁后 5 分钟内不再打扰
    static let graceMillis: Double = 5 * 60 * 1000

    static var isLockEnabled: Bool {
        UserDefaults.standard.string(forKey: enabledKey) == "1"
    }

    static func isFresh(scope: String) -> Bool {
        guard UserDefaults.standard.string(forKey: scopeKey) == scope else { return false }
        let until = UserDefaults.standard.double(forKey: untilKey)
        return until > Date().timeIntervalSince1970 * 1000
    }

    static func markUnlocked(scope: String) {
        let until = Date().timeIntervalSince1970 * 1000 + graceMillis
        UserDefaults.standard.set(scope, forKey: scopeKey)
        UserDefaults.standard.set(until, forKey: untilKey)
    }

    /// 弹系统指纹 / 人脸校验;取消、失败、本机不支持都返回 false。
    static func verify(context: LAContext) async -> Bool {
        var error: NSError?
        guard context.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: &error) else {
            return false
        }
        if context.biometryType == .faceID,
           Bundle.main.object(forInfoDictionaryKey: "NSFaceIDUsageDescription") == nil {
            return false
        }
        do {
            return try await context.evaluatePolicy(
                .deviceOwnerAuthenticationWithBiometrics,
                localizedReason: "确认是你本人在使用这台设备"
            )
        } catch {
            return false
        }
    }

    static func cancel(_ context: LAContext?) {
        context?.invalidate()
    }
}

// MARK: - 自动换行标签流(Vault 卡片 tag 与编辑器标签共用)

/// 对应 Web `.vc-chips` / `.vault-gen-checks`:按可用宽度横向排布、放不下换行。
struct VaultFlowLayout: Layout {
    var spacing: CGFloat = 6

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let maxWidth = proposal.width ?? .infinity
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        var widest: CGFloat = 0
        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > maxWidth {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
            widest = max(widest, x - spacing)
        }
        let width = maxWidth.isFinite ? min(widest, maxWidth) : widest
        return CGSize(width: width, height: y + rowHeight)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let maxWidth = bounds.width
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > maxWidth {
                x = 0
                y += rowHeight + spacing
                rowHeight = 0
            }
            subview.place(
                at: CGPoint(x: bounds.minX + x, y: bounds.minY + y),
                anchor: .topLeading,
                proposal: ProposedViewSize(size)
            )
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
    }
}
