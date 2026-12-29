import Foundation

/// 只建议带合计标识或币种的金额，不能拿票号、条码或日期直接当金额。
enum ReceiptAmount {
    static func suggest(_ lines: [String]) -> String? {
        let pattern = #"(?<![0-9.,:/\-])([0-9]{1,3}(?:,[0-9]{3})+|[0-9]{1,8})(?:\.[0-9]{1,2})?(?![0-9.,:/\-])"#
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return nil }
        var ranked: [Int: Set<String>] = [:]
        for raw in lines.prefix(120) {
            guard raw.utf16.count < 150 else { continue }
            let folded = raw.folding(options: [.widthInsensitive, .caseInsensitive], locale: Locale(identifier: "zh_CN"))
            // 不把 OCR 输出的两组数字合成一个数。仅去掉金额标签后的冒号，保留时间分隔符。
            guard folded.range(of: #"[0-9]\s+[0-9]"#, options: .regularExpression) == nil else { continue }
            let text = folded.replacingOccurrences(of: #"\s+"#, with: "", options: .regularExpression)
                .replacingOccurrences(of: "(实付|实收|支付金额|付款金额|已付|paid|总计|总额|合计|应付|应收|total):",
                                      with: "$1", options: .regularExpression)
            guard !text.isEmpty,
                  text.range(of: "找零|优惠|积分|退款|小计|折扣|卡号|单号|流水|余额|时间|税额|日期|节省|subtotal|change",
                             options: .regularExpression) == nil else { continue }
            let paid = text.range(of: "实付|实收|支付金额|付款金额|已付|paid", options: .regularExpression) != nil
            let sum = text.range(of: "总计|总额|合计|应付|应收|total", options: .regularExpression) != nil
            guard paid || sum || text.contains("¥") || text.hasSuffix("元") else { continue }
            let amounts = regex.matches(in: text, range: NSRange(text.startIndex..., in: text))
            guard amounts.count == 1, let match = amounts.first, let range = Range(match.range, in: text) else { continue }
            let value = String(text[range]).replacingOccurrences(of: ",", with: "")
            guard let number = Double(value), number > 0, number < 100_000_000 else { continue }
            ranked[paid ? 3 : sum ? 2 : 1, default: []].insert(value)
        }
        guard let rank = ranked.keys.max(), let values = ranked[rank], values.count == 1 else { return nil }
        return values.first
    }
}
