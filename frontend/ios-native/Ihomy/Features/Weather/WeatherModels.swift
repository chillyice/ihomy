import Foundation

// MARK: - 天气数据模型(对应 Web /public/weather/detail + /public/sun-info)

struct WeatherNow: Decodable {
    var city: String?
    var locationId: String?
    var iconCode: String?
    var temp: Int?
    var text: String?
    /// 兼容个别字段为数值或字符串
    var rawTempText: String?

    enum CodingKeys: String, CodingKey { case city, locationId, iconCode, temp, text }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        city = try? c.decodeIfPresent(String.self, forKey: .city)
        locationId = try? c.decodeIfPresent(String.self, forKey: .locationId)
        if let s = try? c.decodeIfPresent(String.self, forKey: .iconCode) {
            iconCode = s
        } else if let i = try? c.decodeIfPresent(Int.self, forKey: .iconCode) {
            iconCode = String(i)
        }
        if let i = try? c.decodeIfPresent(Int.self, forKey: .temp) {
            temp = i
        } else if let d = try? c.decodeIfPresent(Double.self, forKey: .temp) {
            temp = Int(exactly: d.rounded())
        } else if let s = try? c.decodeIfPresent(String.self, forKey: .temp) {
            temp = Double(s).flatMap { Int(exactly: $0.rounded()) }
            rawTempText = s
        }
        text = try? c.decodeIfPresent(String.self, forKey: .text)
    }
}

struct WeatherNowFull: Decodable {
    var feelsLike: Double?
    var humidity: Int?
    var windDir: String?
    var windScale: String?
    var windSpeed: Double?
    var precip: Double?
    var pressure: Double?
    var vis: Double?
    var cloud: Int?
    var dew: Double?
    var uvIndex: String?
}

struct WeatherDaily: Decodable, Identifiable {
    var fxDate: String
    var tempMax: Int?
    var tempMin: Int?
    var textDay: String?
    var iconDay: String?
    var textNight: String?
    var iconNight: String?
    var pop: Int?
    var precip: Double?
    var humidity: Int?
    var windDirDay: String?
    var windScaleDay: String?
    var uvIndex: String?
    var sunrise: String?
    var sunset: String?
    var moonrise: String?
    var moonset: String?
    var moonPhase: String?
    var id: String { fxDate }
}

struct WeatherHour: Decodable, Identifiable {
    var fxTime: String
    var temp: Int?
    var icon: String?
    var text: String?
    var pop: Int?
    var windDir: String?
    var windScale: String?
    var precip: Double?
    var humidity: Int?
    var id: String { fxTime }
}

struct WeatherMinutely: Decodable {
    var summary: String?
}

struct WeatherWarningItem: Decodable, Identifiable {
    var id: String
    var code: String?
    var title: String?
    var senderName: String?
    var typeName: String?
    var level: String?
    var startTime: String?
    var endTime: String?
    var text: String?
    var instruction: String?

    enum CodingKeys: String, CodingKey {
        case id, code, title, senderName, typeName, level, startTime, endTime, text, instruction
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = (try? c.decode(String.self, forKey: .id)) ?? UUID().uuidString
        code = try? c.decodeIfPresent(String.self, forKey: .code)
        title = try? c.decodeIfPresent(String.self, forKey: .title)
        senderName = try? c.decodeIfPresent(String.self, forKey: .senderName)
        typeName = try? c.decodeIfPresent(String.self, forKey: .typeName)
        level = try? c.decodeIfPresent(String.self, forKey: .level)
        startTime = try? c.decodeIfPresent(String.self, forKey: .startTime)
        endTime = try? c.decodeIfPresent(String.self, forKey: .endTime)
        text = try? c.decodeIfPresent(String.self, forKey: .text)
        instruction = try? c.decodeIfPresent(String.self, forKey: .instruction)
    }
}

struct WeatherAir: Decodable {
    var aqi: String?
    var category: String?
    var level: String?
    var primary: String?
    var pm2p5: String?
    var pm10: String?
    var no2: String?
    var so2: String?
    var o3: String?
    var co: String?
    var adviceGeneral: String?
    var adviceSensitive: String?

    enum CodingKeys: String, CodingKey {
        case aqi, category, level, primary
        case pm2p5 = "pm2p5"
        case pm10, no2, so2, o3, co
        case adviceGeneral, adviceSensitive
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        aqi = WeatherDecode.string(c, .aqi)
        category = try? c.decodeIfPresent(String.self, forKey: .category)
        level = WeatherDecode.string(c, .level)
        primary = try? c.decodeIfPresent(String.self, forKey: .primary)
        pm2p5 = WeatherDecode.string(c, .pm2p5)
        pm10 = WeatherDecode.string(c, .pm10)
        no2 = WeatherDecode.string(c, .no2)
        so2 = WeatherDecode.string(c, .so2)
        o3 = WeatherDecode.string(c, .o3)
        co = WeatherDecode.string(c, .co)
        adviceGeneral = try? c.decodeIfPresent(String.self, forKey: .adviceGeneral)
        adviceSensitive = try? c.decodeIfPresent(String.self, forKey: .adviceSensitive)
    }
}

struct WeatherAirPoint: Decodable, Identifiable {
    var fxTime: String?
    var fxDate: String?
    var aqi: String?
    var level: String?
    var category: String?
    var primary: String?

    var id: String { fxTime ?? fxDate ?? UUID().uuidString }
    var aqiValue: Int { Int(Double(aqi ?? "") ?? 0) }
    var levelValue: Int { Int(Double(level ?? "1") ?? 1) }

    enum CodingKeys: String, CodingKey { case fxTime, fxDate, aqi, level, category, primary }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        fxTime = try? c.decodeIfPresent(String.self, forKey: .fxTime)
        fxDate = try? c.decodeIfPresent(String.self, forKey: .fxDate)
        aqi = WeatherDecode.string(c, .aqi)
        level = WeatherDecode.string(c, .level)
        category = try? c.decodeIfPresent(String.self, forKey: .category)
        primary = try? c.decodeIfPresent(String.self, forKey: .primary)
    }
}

struct WeatherIndex: Decodable, Identifiable {
    var name: String?
    var category: String?
    var text: String?
    var id: String { (name ?? "") + "|" + (category ?? "") + "|" + (text ?? "") }
}

struct WeatherDetail: Decodable {
    var city: String?
    var locationId: String?
    var now: WeatherNow?
    var nowFull: WeatherNowFull?
    var daily: [WeatherDaily]?
    var hourly: [WeatherHour]?
    var hourly72: [WeatherHour]?
    var minutely: WeatherMinutely?
    var warning: [WeatherWarningItem]?
    var air: WeatherAir?
    var airHourly: [WeatherAirPoint]?
    var airDaily: [WeatherAirPoint]?
    var indices: [WeatherIndex]?
}

private enum WeatherDecode {
    static func string<K: CodingKey>(_ c: KeyedDecodingContainer<K>, _ key: K) -> String? {
        if let s = try? c.decodeIfPresent(String.self, forKey: key) { return s }
        if let i = try? c.decodeIfPresent(Int.self, forKey: key) { return String(i) }
        if let d = try? c.decodeIfPresent(Double.self, forKey: key) { return String(d) }
        return nil
    }
}

// MARK: - 日月与晨昏(sun-info)

struct WeatherSubsolar: Decodable {
    var lat: Double
    var lng: Double
}

struct WeatherSolarSlot: Decodable {
    var time: String?
    var altitude: Double?
    var azimuth: Double?
    var epochMillis: Double?
}

struct WeatherMoonDay: Decodable, Identifiable {
    var fxDate: String?
    var moonPhase: Double?
    var moonPhaseCode: String?
    var moonIllumination: Int?
    var moonAge: Double?
    var id: String { fxDate ?? moonPhaseCode ?? UUID().uuidString }
}

struct WeatherSolarEvent: Decodable {
    let key: String
    let time: String
    let epochMillis: Double
}

struct WeatherSunInfo: Decodable {
    var twilightEvents: [WeatherSolarEvent]?
    var date: String?
    var timezone: String?
    var city: String?
    var lat: Double?
    var lng: Double?
    var generatedAt: String?
    var subsolar: WeatherSubsolar?
    var current: WeatherSolarSlot?
    var nextMidnight: WeatherSolarSlot?
    var sunrise: String?
    var sunset: String?
    var solarNoon: String?
    var solarMidnight: String?
    var civilDawn: String?
    var civilDusk: String?
    var nauticalDawn: String?
    var nauticalDusk: String?
    var astronomicalDawn: String?
    var astronomicalDusk: String?
    var moonrise: String?
    var moonset: String?
    var moonTransit: String?
    var moonUnderfoot: String?
    var moonPhase: Double?
    var moonPhaseCode: String?
    var moonIllumination: Int?
    var moonAge: Double?
    var moonDays: [WeatherMoonDay]?
    var timeline: [WeatherSolarSlot]?
    var slots: [WeatherSolarSlot]?

    var allSlots: [WeatherSolarSlot] { (timeline?.isEmpty == false ? timeline : slots) ?? [] }
    var markerLat: Double? { lat }
    var markerLng: Double? { lng }
}

// MARK: - 位置搜索

struct WeatherLocationItem: Decodable, Identifiable {
    var id: String
    var name: String?
    var adm1: String?
    var adm2: String?
    var lat: Double?
    var lng: Double?

    enum CodingKeys: String, CodingKey { case id, name, adm1, adm2, lat, lng }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        if let s = try? c.decode(String.self, forKey: .id) {
            id = s
        } else if let i = try? c.decode(Int.self, forKey: .id) {
            id = String(i)
        } else {
            id = UUID().uuidString
        }
        name = try? c.decodeIfPresent(String.self, forKey: .name)
        adm1 = try? c.decodeIfPresent(String.self, forKey: .adm1)
        adm2 = try? c.decodeIfPresent(String.self, forKey: .adm2)
        if let d = try? c.decodeIfPresent(Double.self, forKey: .lat) {
            lat = d
        } else if let s = try? c.decodeIfPresent(String.self, forKey: .lat) {
            lat = Double(s)
        }
        if let d = try? c.decodeIfPresent(Double.self, forKey: .lng) {
            lng = d
        } else if let s = try? c.decodeIfPresent(String.self, forKey: .lng) {
            lng = Double(s)
        }
    }

    var displayName: String {
        [adm1, adm2, name].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · ")
    }
}

// MARK: - AI 生图背景

struct WeatherAiStatus: Decodable {
    struct Feature: Decodable {
        var available: Bool?
    }
    var weatherImage: Feature?
}

struct WeatherAiImageRequest: Encodable {
    var prompt: String
    var size: String
    var watermark: Bool
}

struct WeatherAiImageItem: Decodable {
    var url: String?
    var b64Json: String?
    var cached: Bool?

    enum CodingKeys: String, CodingKey {
        case url, cached
        case b64Json = "b64_json"
    }
}

struct WeatherAlbumItem: Decodable, Identifiable {
    var id: Int64
    var name: String?
    var cover: String?

    enum CodingKeys: String, CodingKey { case id, name, cover }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = (try? c.decode(Int64.self, forKey: .id)) ?? ((try? c.decode(Int.self, forKey: .id)).map(Int64.init) ?? 0)
        name = try? c.decodeIfPresent(String.self, forKey: .name)
        cover = try? c.decodeIfPresent(String.self, forKey: .cover)
    }
}

struct WeatherAlbumCreateRequest: Encodable {
    var name: String
    var type: String
}

struct WeatherAlbumCreated: Decodable {
    var id: Int64
}

struct WeatherSavePhotoRequest: Encodable {
    var url: String
    var name: String
    var description: String
}

struct WeatherSavedPhoto: Decodable {
    var url: String?
}

struct WeatherBgConfig: Codable, Equatable {
    var enabled: Bool = true
    var style: String = "photo"
    var size: String = "2048x2048"
    var refreshDays: Int = 7
    var sceneTheme: String = "auto"
    var scene: String = ""
    var watermark: Bool = false
}

struct WeatherBgCacheEntry: Codable {
    var url: String
    var ts: Double
}
