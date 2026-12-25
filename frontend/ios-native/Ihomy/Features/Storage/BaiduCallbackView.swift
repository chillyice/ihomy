import SwiftUI

// MARK: - 百度网盘 OAuth 回调页(/storage/baidu/callback)

/// 百度授权后重定向回本站 `?code=&state=`(或用户拒绝时带 `error/error_description`),
/// 本页换取 token 后回到存储设置。对齐 Web `views/storage/BaiduCallback.vue`。
struct BaiduCallbackView: View {
    @Environment(AppEnvironment.self) private var env

    private let code: String?
    private let stateParam: String?
    private let errorParam: String?
    private let errorDescription: String?

    @State private var phase: Phase = .loading
    @State private var didStart = false

    private enum Phase: Equatable {
        case loading
        case ok
        case failed(String)
    }

    /// 无参入口(兼容路由目的地表 `BaiduCallbackView()`):
    /// 路由当前未透传查询参数,因此无参入口会进入参数缺失失败态,不会伪造成功。
    init() {
        self.code = nil
        self.stateParam = nil
        self.errorParam = nil
        self.errorDescription = nil
    }

    init(code: String?, state: String?, error: String? = nil, errorDescription: String? = nil) {
        self.code = code
        self.stateParam = state
        self.errorParam = error
        self.errorDescription = errorDescription
    }

    /// 直接从回调 URL(Universal Link / 自定义 Scheme)读取查询参数。
    init(url: URL?) {
        let items = url.flatMap { URLComponents(url: $0, resolvingAgainstBaseURL: false)?.queryItems } ?? []
        func value(_ name: String) -> String? {
            let raw = items.first(where: { $0.name == name })?.value
            guard let raw, !raw.isEmpty else { return nil }
            return raw
        }
        self.code = value("code")
        self.stateParam = value("state")
        self.errorParam = value("error")
        self.errorDescription = value("error_description")
    }

    var body: some View {
        let palette = env.theme.palette
        ScrollView {
            VStack(spacing: 0) {
                CardBox(padding: 40) {
                    VStack(spacing: 20) {
                        switch phase {
                        case .loading:
                            ProgressView()
                                .tint(palette.brand)
                            Text("正在完成百度网盘授权…")
                                .font(.system(size: 15))
                                .foregroundStyle(palette.text)
                                .multilineTextAlignment(.center)
                        case .ok:
                            Text("百度网盘授权成功！")
                                .font(.system(size: 15, weight: .medium))
                                .foregroundStyle(palette.green)
                                .multilineTextAlignment(.center)
                            Button("返回存储设置") { goBack() }
                                .buttonStyle(WarmPrimaryButtonStyle(palette: palette, compact: true))
                        case .failed(let message):
                            Text(message)
                                .font(.system(size: 15))
                                .foregroundStyle(palette.danger)
                                .multilineTextAlignment(.center)
                                .fixedSize(horizontal: false, vertical: true)
                                .textSelection(.enabled)
                            Button("返回存储设置") { goBack() }
                                .buttonStyle(WarmGhostButtonStyle(palette: palette, compact: true))
                        }
                    }
                    .frame(maxWidth: .infinity)
                }
                .frame(maxWidth: 480)
                .padding(.top, 80)
            }
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 16)
            .padding(.bottom, 32)
        }
        .ihomyPageBackground(palette)
        .navigationTitle("百度网盘授权")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            guard !didStart else { return }
            didStart = true
            await completeAuthorization()
        }
    }

    // MARK: - OAuth 换取 token

    @MainActor
    private func completeAuthorization() async {
        // 百度侧失败(用户拒绝等)会带 error / error_description 回跳
        if let errorParam, !errorParam.isEmpty {
            phase = .failed("授权失败: \(errorDescription ?? errorParam)")
            return
        }
        guard env.session.isLoggedIn else {
            phase = .failed("登录已过期，请重新登录后再发起授权")
            return
        }
        let trimmedCode = (code ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedState = (stateParam ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedCode.isEmpty, !trimmedState.isEmpty else {
            phase = .failed("授权参数缺失，请返回存储设置重新发起授权")
            return
        }
        phase = .loading
        do {
            let _: EmptyData = try await env.api.post(
                "/storage/baidu/auth/callback",
                body: StorageBaiduCallbackRequest(
                    code: trimmedCode,
                    state: trimmedState,
                    redirectUri: StorageURLs.baiduCallbackURLString
                )
            )
            phase = .ok
        } catch {
            let message = apiMessage(error).trimmingCharacters(in: .whitespacesAndNewlines)
            phase = .failed(message.isEmpty ? "授权失败" : message)
        }
    }

    // MARK: - 返回存储设置

    private func goBack() {
        if env.router.mobilePath.count > 1 {
            env.router.popMobile()
            return
        }
        if env.router.desktopPath.count > 1 {
            env.router.desktopPath.removeLast()
            return
        }
        env.router.open(.storageFiles)
    }
}
