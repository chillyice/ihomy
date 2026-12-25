import SwiftUI
import Observation

/// 应用级依赖容器:HTTP 传输、会话、带鉴权 API 客户端与主题。
@MainActor
@Observable
final class AppEnvironment {
    let http: HTTPClient
    let session: SessionStore
    let api: APIClient
    let theme: ThemeStore

    init(http: HTTPClient = HTTPClient(), storage: SessionStoring = KeychainStore.shared, theme: ThemeStore? = nil) {
        self.http = http
        let session = SessionStore(http: http, storage: storage)
        self.session = session
        self.api = APIClient(http: http, session: session)
        self.theme = theme ?? ThemeStore()
    }
}
