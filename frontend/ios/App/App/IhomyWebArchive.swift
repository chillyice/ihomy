import Foundation
import Compression

/// 仅处理发布脚本生成的单卷 ZIP。先验证整个文件的签名与散列，再向全新的私有目录写入普通文件。
enum IhomyWebArchive {
    private static let maximum = 256 * 1024 * 1024

    static func extract(_ zip: Data, into root: URL) throws {
        let invalid = WebUpdateError.archive
        let end = zip.count - 22
        guard end > 0 else { throw invalid }
        // 所有偏移和长度来自 16/32 位无符号字段，在 64 位平台上先验证范围再取子区间。
        func u16(_ i: Int) -> Int { Int(zip[i]) | (Int(zip[i + 1]) << 8) }
        func u32(_ i: Int) -> Int { u16(i) | (u16(i + 2) << 16) }
        guard u32(end) == 0x06054b50, u32(end + 4) == 0, u16(end + 20) == 0,
              (1...10000).contains(u16(end + 10)), u16(end + 8) == u16(end + 10) else { throw invalid }
        let directory = u32(end + 16)
        guard directory + u32(end + 12) == end else { throw invalid }

        let fm = FileManager.default
        try fm.createDirectory(at: root, withIntermediateDirectories: false)
        var seen = Set<String>()
        var total = 0
        var position = directory
        for _ in 0..<u16(end + 10) {
            guard position + 46 <= end, u32(position) == 0x02014b50 else { throw invalid }
            let flags = u16(position + 8), method = u16(position + 10)
            let packed = u32(position + 20), size = u32(position + 24)
            let nameLength = u16(position + 28), nameStart = position + 46
            let local = u32(position + 42), kind = u16(position + 40) & 0xf000
            let next = nameStart + nameLength + u16(position + 30) + u16(position + 32)
            guard next <= end, nameLength > 0, flags & ~0x080e == 0, method == 0 || method == 8,
                  kind == 0 || kind == 0x8000 || kind == 0x4000, total + size <= maximum,
                  local + 30 <= directory, u32(local) == 0x04034b50, u16(local + 6) == flags,
                  u16(local + 8) == method, u16(local + 26) == nameLength else { throw invalid }
            let name = zip[nameStart..<(nameStart + nameLength)]
            let start = local + 30 + nameLength + u16(local + 28)
            guard start + packed <= directory, name == zip[(local + 30)..<(local + 30 + nameLength)],
                  let raw = String(data: name, encoding: .utf8) else { throw invalid }
            position = next
            total += size
            let folder = raw.hasSuffix("/")
            let path = folder ? String(raw.dropLast()) : raw
            guard !path.isEmpty, !path.contains("\\"), !path.contains(":"),
                  path.rangeOfCharacter(from: .controlCharacters) == nil,
                  path.split(separator: "/", omittingEmptySubsequences: false)
                    .allSatisfy({ !$0.isEmpty && $0 != "." && $0 != ".." }),
                  seen.insert(path.precomposedStringWithCanonicalMapping.lowercased()).inserted else { throw invalid }
            let dest = root.appendingPathComponent(path, isDirectory: folder)
            guard dest.standardizedFileURL.path.hasPrefix(root.standardizedFileURL.path + "/") else { throw invalid }
            if folder {
                guard size == 0 else { throw invalid }
                try fm.createDirectory(at: dest, withIntermediateDirectories: true)
                continue
            }
            guard kind != 0x4000 else { throw invalid }
            try fm.createDirectory(at: dest.deletingLastPathComponent(), withIntermediateDirectories: true)
            if method == 0 {
                guard size == packed else { throw invalid }
                try zip[start..<(start + size)].write(to: dest, options: .withoutOverwriting)
            } else {
                guard packed > 0 else { throw invalid }
                // ZIP 的方法 8 与 Apple Compression 的 ZLIB 都接受原始 DEFLATE 流。
                var output = Data(count: size + 1)
                let decoded = output.withUnsafeMutableBytes { (out: UnsafeMutableRawBufferPointer) in
                    zip.withUnsafeBytes { (input: UnsafeRawBufferPointer) in
                        compression_decode_buffer(out.bindMemory(to: UInt8.self).baseAddress!, size + 1,
                            input.bindMemory(to: UInt8.self).baseAddress!.advanced(by: start),
                            packed, nil, COMPRESSION_ZLIB)
                    }
                }
                guard decoded == size else { throw invalid }
                try output.prefix(size).write(to: dest, options: .withoutOverwriting)
            }
        }
        let index = root.appendingPathComponent("index.html")
        guard position == end, let values = try? index.resourceValues(forKeys: [.fileSizeKey, .isRegularFileKey]),
              values.isRegularFile == true, (values.fileSize ?? 0) > 0 else { throw invalid }
    }
}
