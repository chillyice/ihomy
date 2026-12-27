import SwiftUI

// MARK: - 健康报表公开分享页(/health/shared/:token,免登录只读冻结快照)

extension HealthSharedResponse {
    static func fetch(token: String, http: HTTPClient) async throws -> HealthSharedResponse {
        // HTTPClient 已按路径组件编码，不能把 "_" 或 "-" 再预编码成 "%25..."。
        guard WebRouteResolver.validShareToken(token) else { throw APIError.invalidURL }
        return try await http.get("/public/health/share/\(token)")
    }
}

struct HealthSharedView: View {
    @Environment(AppEnvironment.self) private var env
    let token: String

    @State private var data: HealthSharedResponse?
    @State private var loading = true
    @State private var unavailable = false
    @State private var requestID = 0
    @State private var errorText: String?

    init(token: String) {
        self.token = token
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
                } else if data?.report == nil {
                    CardBox(padding: 20) {
                        VStack(spacing: 10) {
                            Text(unavailable ? "这份报告已过期或已被删除" : "暂时无法打开健康报表")
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundStyle(palette.text)
                            if unavailable {
                                Text("健康报表分享链接只在生成后 7 天内有效，需要的话请让分享人重新分享一次。")
                                    .font(.system(size: 13))
                                    .foregroundStyle(palette.textSecondary)
                                    .multilineTextAlignment(.center)
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                            if let errorText {
                                Text(errorText)
                                    .font(.system(size: 12))
                                    .foregroundStyle(palette.danger)
                                    .multilineTextAlignment(.center)
                            }
                            if !unavailable {
                                Button("重试") { Task { await load() } }
                                    .buttonStyle(WarmPrimaryButtonStyle(palette: palette))
                            }
                            Button("回到首页") {
                                if env.layout.isMobileLayout { env.router.openMobile(nil) }
                                else { env.router.desktopPath = [] }
                            }
                            .buttonStyle(WarmGhostButtonStyle(palette: palette))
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
        .task(id: token) { await load() }
        .refreshable { await load() }
    }

    @MainActor private func load() async {
        requestID += 1
        let request = requestID
        loading = true
        data = nil
        unavailable = false
        errorText = nil
        defer { if request == requestID { loading = false } }
        do {
            let response = try await HealthSharedResponse.fetch(token: token, http: env.http)
            guard !Task.isCancelled, request == requestID else { return }
            if response.report != nil { data = response }
            else { errorText = APIError.emptyData.localizedDescription }
        } catch {
            guard !Task.isCancelled, request == requestID else { return }
            switch error {
            case APIError.business(code: 404, message: _), APIError.http(status: 404, message: _), APIError.invalidURL:
                unavailable = true
            default: errorText = apiMessage(error)
            }
        }
    }

}
