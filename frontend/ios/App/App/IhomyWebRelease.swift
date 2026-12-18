import Foundation
import CryptoKit

enum WebUpdateError: String, Error {
    case metadata = "invalid-manifest"
    case signature = "invalid-signature"
    case version = "bad-version"
    case incompatible = "incompatible-shell"
    case busy = "busy"
    case download = "download-failed"
    case checksum = "checksum-mismatch"
    case archive = "extract-failed"
}

/// 在原生层重新核验版本门槛和签名。地址由版本推导，页面不能指定下载源。
struct IhomyWebRelease: Decodable {
    static let publicKey = "BAY3si6BEAHL1gWslKNNyqDBL6QBq/jNIlFPfYPkqSixsHHoVaZsCEJZAs8BYuFPQRYH9ik5q75lgASzQ6SD7b4="
    let version: String
    let minShell: String
    let minIOS: String
    let size: Int
    let sha256: String
    let signature: String

    static func rank(_ version: String) -> Int {
        guard version.range(of: #"\AV(0|[1-9][0-9]{0,3})\.(0|[1-9][0-9]{0,3})\z"#,
                            options: .regularExpression) != nil else { return -1 }
        let parts = version.dropFirst().split(separator: ".")
        guard let major = Int(parts[0]), let minor = Int(parts[1]) else { return -1 }
        return major * 10000 + minor
    }

    var payload: Data {
        Data(["ihomy-web-v1", version, sha256, String(size), minShell, minIOS].joined(separator: "\n").utf8)
    }

    func verify(shell: String, publicKey: String = Self.publicKey) throws {
        guard [version, minShell, minIOS, shell].allSatisfy({ Self.rank($0) >= 0 }),
              (1...104857600).contains(size), sha256.range(of: #"\A[0-9a-f]{64}\z"#, options: .regularExpression) != nil
        else { throw WebUpdateError.metadata }
        guard let bytes = Data(base64Encoded: publicKey),
              let key = try? P256.Signing.PublicKey(x963Representation: bytes),
              let der = Data(base64Encoded: signature),
              let sig = try? P256.Signing.ECDSASignature(derRepresentation: der),
              key.isValidSignature(sig, for: payload) else { throw WebUpdateError.signature }
        guard Self.rank(shell) >= Self.rank(minIOS) else { throw WebUpdateError.incompatible }
    }

    func verify(bytes: Data) throws {
        guard bytes.count == size,
              SHA256.hash(data: bytes).map({ String(format: "%02x", $0) }).joined() == sha256
        else { throw WebUpdateError.checksum }
    }
}

/// 仅记录版本号。每次启动从应用沙盒根目录重新拼路径，兼容覆盖安装后的容器迁移。
struct IhomyWebState: Codable {
    let shell: String
    private(set) var active = ""
    private(set) var previous = ""
    private(set) var pending = ""
    private(set) var trial = ""
    private(set) var failed = ""

    var current: String { active.isEmpty ? shell : active }

    mutating func stage(_ version: String) throws {
        let rank = IhomyWebRelease.rank(version)
        guard rank > IhomyWebRelease.rank(current), rank > IhomyWebRelease.rank(pending),
              rank > IhomyWebRelease.rank(failed) else { throw WebUpdateError.version }
        pending = version
    }

    mutating func boot(valid: (String) -> Bool) {
        // 上次未确认即退出。撤回试用版本，不再反复加载。
        if !trial.isEmpty { rollback(valid: valid) }
        if !active.isEmpty && !valid(active) { rollback(valid: valid) }
        guard !pending.isEmpty else { return }
        let next = pending
        pending = ""
        guard IhomyWebRelease.rank(next) > IhomyWebRelease.rank(current),
              IhomyWebRelease.rank(next) > IhomyWebRelease.rank(failed), valid(next) else { return }
        previous = active
        active = next
        trial = next
    }

    mutating func ready(_ version: String) -> Bool {
        guard version == current else { return false }
        trial = ""
        return true
    }

    mutating func rollback(valid: (String) -> Bool) {
        if IhomyWebRelease.rank(active) > IhomyWebRelease.rank(failed) { failed = active }
        active = !previous.isEmpty && valid(previous) ? previous : ""
        previous = ""
        trial = ""
    }
}
