import Foundation

/// 已发送字节不是完成回执。即使上传到 100%，也必须等服务端确认创建或去重。
struct PhotoTransferProgress: Equatable, Sendable {
    let sent: Int64
    let total: Int64
    var percent: Int? {
        guard total > 0 else { return nil }
        return min(100, Int(100 * min(Double(sent) / Double(total), 1)))
    }

    init(sent: Int64, total: Int64) {
        self.sent = max(0, sent)
        self.total = total
    }

    func shouldPublish(after previous: Self?) -> Bool {
        guard let previous else { return true }
        return percent != previous.percent || total != previous.total ||
            sent < previous.sent || (total <= 0 && sent - previous.sent >= 256 * 1024)
    }
}
