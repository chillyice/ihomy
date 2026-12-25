import Foundation

/// 后端统一响应包:成功码为 0,失败时 code 非 0、message 为可展示文案。
struct APIEnvelope<T: Decodable>: Decodable {
    let code: Int
    let message: String?
    let data: T?
}

/// 无 data 的接口占位类型(对应后端 Result<Void>)。
struct EmptyData: Decodable {}
