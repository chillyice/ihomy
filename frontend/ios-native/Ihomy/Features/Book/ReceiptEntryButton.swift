import SwiftUI

struct ReceiptEntryButton: View {
    let apply: (String) -> Void
    @State private var suggestion: String?
    @State private var failed = false

    var body: some View {
        DisclosureGroup("识别收据") {
            VStack(alignment: .leading, spacing: 8) {
                FamilyImageReader(receipt: true) { result in
                    suggestion = ReceiptAmount.suggest(result.labels)
                    failed = suggestion == nil
                }
                if let suggestion {
                    Button("填入金额 ¥\(suggestion)") {
                        apply(suggestion)
                        self.suggestion = nil
                    }.buttonStyle(.bordered)
                }
                Text(failed ? "未找到明确的合计金额，请手动填写。" : "仅在本机识别，填入后请核对再保存。")
                    .font(.footnote)
            }.padding(.top, 8)
        }
    }
}
