import Foundation

/// 后端统一响应包:成功码为 0,失败时 code 非 0、message 为可展示文案。
struct APIEnvelope<T: Decodable>: Decodable {
    let code: Int
    let message: String?
    let data: T?
}

/// 无 data(或返回实体但调用方不关心)的接口占位类型,容忍任意 JSON 数据。
struct EmptyData: Decodable {
    init() {}
    init(from decoder: Decoder) throws {}
}

/// 空请求体(POST /claim 这类无 body 的接口)。
struct EmptyBody: Encodable {}
