import Foundation

/// Only a single canonical HTTPS reference is accepted. A tag cannot pass an arbitrary URL to the router.
enum TouchLink {
    static func validCode(_ code: String) -> Bool {
        code.utf8.count == 22 && code.utf8.allSatisfy {
            (65...90).contains($0) || (97...122).contains($0) || (48...57).contains($0) || $0 == 45 || $0 == 95
        }
    }

    static func url(_ code: String, origin: String) -> URL? {
        guard validCode(code), let site = URLComponents(string: origin),
              site.scheme == "https", site.host != nil, site.user == nil, site.password == nil,
              site.query == nil, site.fragment == nil, site.path == "" || site.path == "/" else { return nil }
        return URL(string: (site.path == "/" ? String(origin.dropLast()) : origin) + "/n/" + code)
    }

    static func code(_ raw: String, origin: String) -> String? {
        let value = String(raw.suffix(22))
        return url(value, origin: origin)?.absoluteString == raw ? value : nil
    }

    static func writeBlock(writable: Bool, capacity: Int, bytes: Int, occupied: Bool, overwrite: Bool) -> String? {
        if !writable { return "readOnly" }
        if bytes > capacity { return "small" }
        if occupied && !overwrite { return "occupied" }
        return nil
    }
}
