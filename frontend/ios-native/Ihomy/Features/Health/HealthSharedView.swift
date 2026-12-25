import SwiftUI

// MARK: - 健康报表公开分享页(/health/shared/:token,免登录只读冻结快照)

struct HealthSharedView: View {
    @Environment(AppEnvironment.self) private var env
    let token: String

    @State private var data: HealthSharedResponse?
    @State private var loading = true
    @State private var failed = false
    @State private var errorText: String?

    init(token: String) {
        self.token = token
    }

    private var encodedToken: String {
        token.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? token
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                if loading {
                    CardBox(padding: 20) {
                        VStack(spacing: 10) {
                            ProgressView().tint(palette.brand)
                            Text("正在打开…")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 24)
                    }
                } else if failed || data?.report == nil {
                    CardBox(padding: 20) {
                        VStack(spacing: 10) {
                            Text("这份报告已过期或已被删除")
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundStyle(palette.text)
                            Text("健康报表分享链接只在生成后 7 天内有效，需要的话请让分享人重新分享一次。")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                                .multilineTextAlignment(.center)
                                .fixedSize(horizontal: false, vertical: true)
                            if let errorText {
                                Text(errorText)
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.danger)
                                    .multilineTextAlignment(.center)
                            }
                            Button("回到首页") {
                                env.router.openMobile(nil)
                            }
                            .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 24)
                    }
                } else if let data, let report = data.report {
                    let ownerName = data.share?.ownerName ?? "—"
                    let expireText = HealthCatalog.isoText(data.share?.expireAt)
                    CardBox(padding: 16) {
                        VStack(alignment: .leading, spacing: 6) {
                            Text("\(ownerName) 分享的健康报表")
                                .font(.system(size: 17, weight: .semibold))
                                .foregroundStyle(palette.text)
                            Text("由 \(ownerName) 分享 · 有效期至 \(expireText)")
                                .font(.system(size: 13))
                                .foregroundStyle(palette.textSecondary)
                            Text("这是一份只读快照，不含实时数据")
                                .font(.system(size: 12))
                                .foregroundStyle(palette.textSecondary)
                        }
                    }
                    HealthReportView(report: report, readOnly: true)
                }
            }
            .ihomyCardList()
        }
        .ihomyPageBackground(palette)
        .navigationTitle("健康报表")
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .refreshable { await load() }
    }

    private func load() async {
        loading = true
        failed = false
        errorText = nil
        defer { loading = false }
        do {
            let response: HealthSharedResponse = try await env.http.get("/public/health/share/\(encodedToken)")
            data = response
            if response.report == nil { failed = true }
        } catch {
            failed = true
            errorText = apiMessage(error)
        }
    }
}
