import Foundation
import Network

/// Daily-only GET operations. The caller owns authorization and scope, never retry mutations.
@MainActor
enum DailyReadRecovery {
    static func canRetry(_ error: Error) -> Bool {
        let transient = [408, 502, 503, 504]
        if let shared = error as? IhomyAPIError {
            return shared.isHTTP && transient.contains(shared.code)
        }
        if let api = error as? APIError {
            switch api {
            case .transport: return true
            case .http(let code, _): return transient.contains(code)
            default: return false
            }
        }
        guard let url = error as? URLError else { return false }
        switch url.code {
        case .timedOut, .networkConnectionLost, .notConnectedToInternet,
             .cannotFindHost, .cannotConnectToHost, .dnsLookupFailed: return true
        default: return false
        }
    }

    static func read<Value>(current: () -> Bool,
                            pause: () async throws -> Void = { try await Task.sleep(for: .milliseconds(650)) },
                            get: () async throws -> Value) async throws -> Value {
        for attempt in 0...1 {
            guard !Task.isCancelled, current() else { throw CancellationError() }
            do {
                let value = try await get()
                guard !Task.isCancelled, current() else { throw CancellationError() }
                return value
            } catch {
                guard !Task.isCancelled, current() else { throw CancellationError() }
                guard attempt == 0, canRetry(error) else { throw error }
                try await pause()
            }
        }
        throw CancellationError()
    }
}

/// A brief foreground recovery window after a failed calendar read, not a polling loop.
@MainActor
final class ScheduleReconnect {
    private var monitor: NWPathMonitor?
    private var timeout: Task<Void, Never>?
    private var generation = 0
    private var disconnected = false

    func cancel() {
        generation += 1
        monitor?.cancel()
        monitor = nil
        timeout?.cancel()
        timeout = nil
        disconnected = false
    }

    func wait(resume: @escaping @MainActor () async -> Void) {
        cancel()
        let run = generation
        let watcher = NWPathMonitor()
        monitor = watcher
        watcher.pathUpdateHandler = { [weak self] path in
            let connected = path.status == .satisfied
            Task { @MainActor [weak self] in
                guard let self, self.generation == run else { return }
                if !connected { self.disconnected = true; return }
                guard self.disconnected else { return }
                self.cancel()
                await resume()
            }
        }
        watcher.start(queue: .main)
        timeout = Task { [weak self] in
            do { try await Task.sleep(for: .seconds(120)) } catch { return }
            if self?.generation == run { self?.cancel() }
        }
    }
}
