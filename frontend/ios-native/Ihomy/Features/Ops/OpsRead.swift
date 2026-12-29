import Foundation
import Observation

/// 一个可独立刷新的区域持有一个实例。即使筛选值再次相同，也只提交最后一次读取。
@MainActor
@Observable
final class OpsRead {
    private(set) var loading = false
    @ObservationIgnored private(set) var revision: UInt64 = 0

    func invalidate() {
        revision &+= 1
        loading = false
    }

    @discardableResult
    func run<Value>(
        _ fetch: @MainActor () async throws -> Value,
        apply: @MainActor (Value) -> Void,
        failure: @MainActor (Error) -> Void = { _ in }
    ) async -> Bool {
        guard !Task.isCancelled else { return false }
        revision &+= 1
        let current = revision
        loading = true
        defer { if current == revision { loading = false } }
        do {
            let value = try await fetch()
            guard current == revision, !Task.isCancelled else { return false }
            apply(value)
            return true
        } catch is CancellationError {
            return false
        } catch {
            guard current == revision, !Task.isCancelled else { return false }
            failure(error)
            return false
        }
    }
}
