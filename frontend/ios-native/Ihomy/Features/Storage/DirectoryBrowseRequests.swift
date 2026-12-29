import Foundation

/// 同步向导每次选择设备时重建。即使返回同一设备的同一路径，旧请求也不能结束新请求。
struct DirectoryBrowseRequests {
    struct Request: Equatable {
        let deviceId: Int64
        let path: String
        private let id = UUID()

        var query: [URLQueryItem] {
            [URLQueryItem(name: "deviceId", value: String(deviceId)), URLQueryItem(name: "path", value: path)]
        }
    }

    private enum State {
        case loading(Request)
        case loaded
        case failed(String)
    }
    private var paths: [String: State] = [:]

    func isLoading(_ path: String) -> Bool {
        if case .loading = paths[path] { return true }
        return false
    }

    func error(_ path: String) -> String? {
        if case .failed(let message) = paths[path] { return message }
        return nil
    }

    mutating func begin(deviceId: Int64, path: String) -> Request? {
        switch paths[path] {
        case .loading, .loaded: return nil
        case .failed, nil:
            let request = Request(deviceId: deviceId, path: path)
            paths[path] = .loading(request)
            return request
        }
    }

    /// 成功的空目录可以缓存。失败时保留重试入口，不写入空目录。
    mutating func finish(_ request: Request, error: String? = nil) -> Bool {
        guard case .loading(let current) = paths[request.path], current == request else { return false }
        if let error {
            paths[request.path] = .failed(error.isEmpty ? "读取目录失败" : error)
        } else {
            paths[request.path] = .loaded
        }
        return true
    }
}
