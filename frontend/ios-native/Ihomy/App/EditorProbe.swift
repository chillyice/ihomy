#if DEBUG && targetEnvironment(simulator)
import SwiftUI
import UIKit

/// 仅用于 XCUITest 的独立入口。使用空会话，不恢复钥匙串，不请求站点。
private final class EmptyEditorSession: SessionStoring {
    func read() -> Data? { nil }
    func save(_ data: Data) {}
    func delete() {}
}

struct EditorProbe: View {
    @State private var env = AppEnvironment(
        http: HTTPClient(baseURL: URL(string: "https://editor.invalid/api")!),
        storage: EmptyEditorSession()
    )
    @State private var wish = false
    @State private var book = false
    private let testingColor = ProcessInfo.processInfo.arguments.contains("--color-editor")

    var body: some View {
        GeometryReader { area in
            Group {
                if testingColor {
                    NavigationStack { ColorToolView() }
                } else {
                    VStack(spacing: 28) {
                        Button("购物清单") { wish = true }
                            .accessibilityIdentifier("editor.open.wish")
                        Button("记一笔") { book = true }
                            .accessibilityIdentifier("editor.open.book")
                    }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .onAppear { env.layout.update(size: area.size, idiom: UIDevice.current.userInterfaceIdiom) }
            .sheet(isPresented: $wish) {
                WishEditorView(initialShopping: true, onSaved: {})
            }
            .sheet(isPresented: $book) {
                BookRecordEditorSheet(record: nil, accounts: [], onSaved: {})
            }
        }
        .environment(env)
        .preferredColorScheme(env.theme.preferredColorScheme)
    }
}
#endif
