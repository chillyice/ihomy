import Foundation
import CryptoKit

@main
struct WebUpdateTests {
    static func main() throws {
        let root = URL(fileURLWithPath: CommandLine.arguments[1], isDirectory: true)
        let bytes = try Data(contentsOf: root.appendingPathComponent("valid.zip"))
        let privateKey = P256.Signing.PrivateKey()
        let key = privateKey.publicKey.x963Representation.base64EncodedString()
        let hash = SHA256.hash(data: bytes).map { String(format: "%02x", $0) }.joined()
        let message = "ihomy-web-v1\nV18.10\n\(hash)\n\(bytes.count)\nV18.9\nV18.2"
        let signature = try privateKey.signature(for: Data(message.utf8)).derRepresentation.base64EncodedString()
        func manifest(_ version: String) throws -> IhomyWebRelease {
            let json: [String: Any] = ["version": version, "minShell": "V18.9", "minIOS": "V18.2",
                "size": bytes.count, "sha256": hash, "signature": signature]
            return try JSONDecoder().decode(IhomyWebRelease.self, from: JSONSerialization.data(withJSONObject: json))
        }
        let release = try manifest("V18.10")
        precondition(release.payload == Data(message.utf8))
        try release.verify(shell: "V18.2", publicKey: key)
        try release.verify(bytes: bytes)
        func rejected(_ test: () throws -> Void) {
            do { try test(); fatalError("Expected rejection") } catch { }
        }
        rejected { try release.verify(shell: "V18.2") }
        rejected { try release.verify(shell: "V18.1", publicKey: key) }
        rejected { try manifest("V18.11").verify(shell: "V18.2", publicKey: key) }
        rejected { try manifest("../V18.10").verify(shell: "V18.2", publicKey: key) }
        var modified = bytes
        modified[0] ^= 1
        rejected { try release.verify(bytes: modified) }

        let target = root.appendingPathComponent("result")
        try IhomyWebArchive.extract(bytes, into: target)
        let content = try String(contentsOf: target.appendingPathComponent("assets/网页.txt"), encoding: .utf8)
        precondition(content == String(repeating: "测试", count: 2000))
        for name in ["paths", "link", "duplicate", "missing"] {
            let invalid = try Data(contentsOf: root.appendingPathComponent(name + ".zip"))
            rejected { try IhomyWebArchive.extract(invalid, into: root.appendingPathComponent(name)) }
        }
        rejected { try IhomyWebArchive.extract(Data(bytes.prefix(80)), into: root.appendingPathComponent("short")) }

        var state = IhomyWebState(shell: "V18.2")
        rejected { try state.stage("V18.2") }
        try state.stage("V18.9")
        precondition(state.current == "V18.2")
        state.boot { _ in true }
        precondition(!state.ready("V18.2") && state.ready("V18.9"))
        try state.stage("V18.10")
        state.boot { _ in true }
        precondition(state.current == "V18.10")
        // 模拟新版没有上屏便退出。重新启动不能再选择同一坏包。
        state = try JSONDecoder().decode(IhomyWebState.self, from: JSONEncoder().encode(state))
        state.boot { _ in true }
        precondition(state.current == "V18.9" && state.failed == "V18.10")
        rejected { try state.stage("V18.10") }
        try state.stage("V18.11")
        state.boot { _ in true }
        state.rollback { _ in false }
        precondition(state.current == "V18.2")
        print("Signed manifest, archive, cold start and rollback tests passed")
    }
}
