import SwiftUI

// MARK: - 天气视觉字典(对应 Web utils/dict.js、Weather.vue 常量)

enum WeatherColors {
    /// 温度 → 颜色(7 段渐变,-20° 冷蓝 → 42° 暖红)
    static let tempStops: [(Double, Double, Double, Double)] = [
        (-20, 74, 111, 212),
        (-5, 95, 159, 224),
        (5, 98, 184, 201),
        (15, 143, 201, 143),
        (22, 224, 201, 95),
        (28, 224, 155, 95),
        (34, 224, 120, 69),
        (42, 216, 74, 58),
    ]

    static func tempColor(_ t: Double) -> Color {
        let s = tempStops
        if t <= s[0].0 { return rgb(s[0].1, s[0].2, s[0].3) }
        for i in 0..<(s.count - 1) {
            if t <= s[i + 1].0 {
                let f = (t - s[i].0) / (s[i + 1].0 - s[i].0)
                return rgb(
                    s[i].1 + (s[i + 1].1 - s[i].1) * f,
                    s[i].2 + (s[i + 1].2 - s[i].2) * f,
                    s[i].3 + (s[i + 1].3 - s[i].3) * f
                )
            }
        }
        let l = s[s.count - 1]
        return rgb(l.1, l.2, l.3)
    }

    private static func rgb(_ r: Double, _ g: Double, _ b: Double) -> Color {
        Color(.sRGB, red: r / 255, green: g / 255, blue: b / 255, opacity: 1)
    }

    static let hiColor = Color(hex: 0xC07A4A)
    static let loColor = Color(hex: 0x6A8AB0)
    static let warnLevelOrder = ["白色", "蓝色", "黄色", "橙色", "红色"]

    static func warnLevelColor(_ level: String?) -> Color {
        switch level ?? "" {
        case "白色": return Color(hex: 0x9A9A9A)
        case "蓝色": return Color(hex: 0x4A90D9)
        case "黄色": return Color(hex: 0xD4A13F)
        case "红色": return Color(hex: 0xD94A3F)
        default: return Color(hex: 0xE0862F)
        }
    }

    static func aqiColor(_ level: Int) -> Color {
        switch level {
        case 1: return Color(hex: 0x6B9B6B)
        case 2: return Color(hex: 0xC9A227)
        case 3: return Color(hex: 0xE0862F)
        case 4: return Color(hex: 0xD94A3F)
        case 5: return Color(hex: 0x8E5A9E)
        case 6: return Color(hex: 0x7A4A38)
        default: return Color(hex: 0xC9A227)
        }
    }

    /// 生活指数类别 → good / fair / poor / bad(与 Web INDEX_CAT_TONE 精确匹配一致)
    static func indexCatTone(_ category: String?) -> String {
        let c = (category ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if c.isEmpty { return "" }
        let good = ["适宜", "较适宜", "舒适", "较舒适", "不易发", "少发", "最弱", "弱", "优", "良", "良好"]
        let fair = ["一般", "中等", "中", "较冷", "较热"]
        let poor = ["较不宜", "不宜", "较不舒适", "不舒适", "较易发", "易发", "较强", "强", "差"]
        let bad = ["很不舒适", "极不舒适", "极易发", "极强", "很差"]
        if good.contains(c) { return "good" }
        if fair.contains(c) { return "fair" }
        if poor.contains(c) { return "poor" }
        if bad.contains(c) { return "bad" }
        return ""
    }

    static let moonCodes = [
        "new-moon", "waxing-crescent", "first-quarter", "waxing-gibbous",
        "full-moon", "waning-gibbous", "last-quarter", "waning-crescent",
    ]

    static func moonName(_ code: String?) -> String {
        switch code ?? "" {
        case "new-moon": return "新月"
        case "waxing-crescent": return "蛾眉月"
        case "first-quarter": return "上弦月"
        case "waxing-gibbous": return "盈凸月"
        case "full-moon": return "满月"
        case "waning-gibbous": return "亏凸月"
        case "last-quarter": return "下弦月"
        case "waning-crescent": return "残月"
        default: return ""
        }
    }
}

enum WeatherFormat {
    private static let weekdays = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"]

    static func hour(_ raw: String?) -> String {
        guard let raw, raw.count >= 16 else { return "" }
        let start = raw.index(raw.startIndex, offsetBy: 11)
        let end = raw.index(raw.startIndex, offsetBy: 16)
        return String(raw[start..<end])
    }

    static func hm(_ raw: String?) -> String {
        guard let raw else { return "" }
        let parts = raw.split(separator: ":")
        guard parts.count >= 2 else { return raw }
        return String(format: "%02d:%02d", Int(parts[0]) ?? 0, Int(parts[1]) ?? 0)
    }

    static func md(_ raw: String?) -> String {
        guard let raw, raw.count >= 10 else { return "" }
        let s = Array(raw)
        let month = Int(String(s[5...6])) ?? 0
        let day = Int(String(s[8...9])) ?? 0
        return "\(month)/\(day)"
    }

    static func weekday(_ raw: String?) -> String {
        guard let raw, raw.count >= 10 else { return "" }
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        guard let date = f.date(from: String(raw.prefix(10))) else { return "" }
        let idx = Calendar.current.component(.weekday, from: date) - 1
        return weekdays.indices.contains(idx) ? weekdays[idx] : ""
    }

    static func dateTime(_ raw: String?) -> String {
        guard let raw, !raw.isEmpty else { return "" }
        let flat = raw.replacingOccurrences(of: "T", with: " ")
        let s = Array(flat)
        guard s.count >= 16 else { return flat }
        return String(s[5..<16])
    }

    static func todayISO() -> String { IhomyDate.string(Date()) }

    static func number(_ value: Double?) -> String {
        guard let value, value.isFinite else { return "—" }
        if value == value.rounded() { return String(format: "%.0f", value) }
        return String(format: "%.1f", value)
    }
}

enum WeatherIcon {
    /// 和风天气图标代码 → SF Symbol(原生没有 qi 字体,用系统天气符号做语义映射)
    static func symbol(_ code: String?) -> String {
        guard let raw = code, let n = Int(raw) else { return "cloud.sun.fill" }
        if (150...153).contains(n) { return n == 150 ? "moon.stars.fill" : "cloud.moon.fill" }
        switch n {
        case 100: return "sun.max.fill"
        case 101, 102, 103: return "cloud.sun.fill"
        case 104: return "smoke.fill"
        case 200...213: return "wind"
        case 300...304: return "cloud.drizzle.fill"
        case 305...312: return "cloud.rain.fill"
        case 313...318: return "cloud.heavyrain.fill"
        case 350...351: return "cloud.sleet.fill"
        case 400...404: return "cloud.snow.fill"
        case 405...410: return "cloud.sleet.fill"
        case 456...457: return "cloud.sleet.fill"
        case 499...501: return "cloud.fog.fill"
        case 502...511: return "aqi.medium"
        case 900: return "thermometer.sun.fill"
        case 901: return "thermometer.snowflake"
        default: return "cloud.sun.fill"
        }
    }
}

// MARK: - AI 背景配置文案与风格(对应 utils/weatherBackground.js)

enum WeatherAiStyles {
    static let styleIds = ["photo", "film", "watercolor", "oil", "illustration", "minimal"]
    static let styleTitles: [String: String] = [
        "photo": "写实摄影", "film": "复古胶片", "watercolor": "透明水彩",
        "oil": "写生油画", "illustration": "柔和手绘", "minimal": "极简插画",
    ]
    static let stylePrompts: [String: String] = [
        "photo": "写实风景摄影。保留取景位置应有的透视和尺度；让画面中不同材质各有可信的纹理和反光。色彩接近现场，亮部有层次，暗部保留细节，避免过度锐化和夸张 HDR。",
        "film": "彩色胶片摄影。高光柔和过渡，阴影带少量细颗粒，以克制的暖冷对照表现空气和距离，底片边缘裁出画面。",
        "watercolor": "透明水彩写生。远景用湿画法晕开，近景以干笔收住边缘，用纸白保留高光；让颜料的沉淀和水痕自然可见。",
        "oil": "写生油画。用冷暖色块组织光影，近景用短而有方向的厚笔触，远景薄涂，让空气感拉开距离。",
        "illustration": "柔和的手绘插画。铅笔轮廓轻重有别，哑光色块叠出体积，保留纸张肌理，让环境光统一整幅画。",
        "minimal": "极简平面插画。以少量轮廓概括近、中、远景，用三到五种协调的颜色区分空间，形状边缘干净，保留大片安静色面。",
    ]
    static let sceneThemeIds = ["auto", "city", "coast", "park", "plaza", "cyber", "countryside", "mountain", "custom"]
    static let sceneThemeTitles: [String: String] = [
        "auto": "自动轮换取景",
        "city": "城市街区",
        "coast": "海边与港湾",
        "park": "公园绿地",
        "plaza": "公共广场",
        "cyber": "赛博机械",
        "countryside": "田野村落",
        "mountain": "山地峡谷",
        "custom": "自定义取景",
    ]
    static let sizes = ["1024x1024", "1536x1024", "2048x2048"]
    static let albumName = "AI 生图"
    static let featureCode = "WEATHER_IMAGE"
}

/// 单次生图的提示词与缓存键(对应 Web weatherArtwork)
struct WeatherArtwork {
    var prompt: String
    var key: String
    var autoTheme: String?
    var framing: [String: String]?
}

enum WeatherArtworkBuilder {
    private static let defaultsKey = "ihomy:weather-bg-config:v1"

    private static let scenePlaces: [String: [String]] = [
        "city": ["城市轻轨站外", "老城骑楼街", "临江商务区", "山城住宅区", "城市旧厂区", "城市高架桥下"],
        "coast": ["潮间带礁盘", "渔港防波堤", "海边沙丘", "海蚀崖岸", "海滨浴场", "海岛渡口"],
        "park": ["植物园温室外", "湖滨公园", "街心公园", "森林公园", "公园大草坡", "园林水榭外"],
        "plaza": ["剧院广场", "滨水广场", "市政广场", "车站前广场", "老城小广场", "美术馆广场"],
        "cyber": ["机械城维修栈桥", "未来港区", "高架磁轨枢纽", "露天机械船坞", "赛博城区冷却场", "空中货运平台"],
        "countryside": ["山村梯田", "水乡村口", "田野机耕道", "乡间果园", "村边牧场", "农舍院外"],
        "mountain": ["高山湖畔", "峡谷溪床", "山脊步道", "石灰岩峰林", "山间瀑布", "高原砾石坡"],
    ]

    private static let sceneSubjects: [String: [String: [String: String]]] = [
        "city": [
            "城市轻轨站外": ["near": "轨道旁的碎石间钻出野草", "medium": "一列车正滑出弯道", "wide": "高架轨道穿过成片楼群"],
            "老城骑楼街": ["near": "磨圆的石阶旁倚着一辆单车", "medium": "送货三轮车驶过连拱廊", "wide": "几条窄巷汇入宽阔的街口"],
            "临江商务区": ["near": "石栏的缺口露出江面", "medium": "渡轮经过玻璃幕墙的倒影", "wide": "跨江大桥把两岸天际线连在一起"],
            "山城住宅区": ["near": "陶盆沿楼梯扶手排开", "medium": "缆车掠过层叠的屋顶", "wide": "坡道串起高低错落的街坊"],
            "城市旧厂区": ["near": "砖墙缝里生出攀藤", "medium": "锯齿形厂房旁停着一辆货车", "wide": "旧烟囱与新建的塔楼隔街相望"],
            "城市高架桥下": ["near": "桥墩旁一排单车的车轮彼此交叠", "medium": "公交车绕过粗大的桥墩", "wide": "多层匝道在街区上空分岔"],
        ],
        "coast": [
            "潮间带礁盘": ["near": "潮池里露出一簇藤壶", "medium": "碎浪翻过成排黑色礁石", "wide": "海岬把外海和内湾分开"],
            "渔港防波堤": ["near": "粗麻缆绳盘在系船柱上", "medium": "渔船从堤口驶回港池", "wide": "长堤围出半月形避风港"],
            "海边沙丘": ["near": "沙纹在一丛滨草根部拐弯", "medium": "木栈道翻过起伏的沙脊", "wide": "几道浅色沙洲分隔海湾"],
            "海蚀崖岸": ["near": "海水在岩缝间留下细碎泡沫", "medium": "浪头穿过天然石拱", "wide": "数座孤立的海蚀柱排入外海"],
            "海滨浴场": ["near": "退浪绕过一枚贝壳", "medium": "空旷沙滩上立着木质瞭望台", "wide": "长长的浪线沿着海滩弯向岬角"],
            "海岛渡口": ["near": "旧轮胎护舷贴着斑驳的木桩", "medium": "小渡船靠近浮桥", "wide": "岛屿之间拖出一道渡船尾迹"],
        ],
        "park": [
            "植物园温室外": ["near": "叶片贴着弧形玻璃", "medium": "小径绕过成片花圃", "wide": "几座玻璃穹顶从林间升起"],
            "湖滨公园": ["near": "芦苇之间露出水鸟的倒影", "medium": "一对水鸟游过拱桥", "wide": "环湖步道绕过湖心岛"],
            "街心公园": ["near": "木椅边落着几粒树籽", "medium": "长椅旁停着一辆童车", "wide": "树冠间散落着几块小草坪"],
            "森林公园": ["near": "盘曲树根越过一块青石", "medium": "木桥跨过林间溪流", "wide": "林中空地被不同高度的树冠围住"],
            "公园大草坡": ["near": "草叶间藏着一只松果", "medium": "慢跑者经过坡顶的孤树", "wide": "跑道环绕起伏的开阔草坪"],
            "园林水榭外": ["near": "檐瓦末端探出几枝细叶", "medium": "曲廊在假山旁转折", "wide": "亭台和白墙把池岸分成几进庭院"],
        ],
        "plaza": [
            "剧院广场": ["near": "石阶边缘嵌着窄铜条", "medium": "几位行人经过拱形门廊", "wide": "扇形台阶铺向弧形剧院"],
            "滨水广场": ["near": "花岗岩台阶没入水面", "medium": "孩子追着鸽群跑过亲水平台", "wide": "阶梯状平台沿河岸逐级展开"],
            "市政广场": ["near": "彩石拼花在铺地间转折", "medium": "弧形石雕旁有几位路人", "wide": "几座公共建筑围合出椭圆形广场"],
            "车站前广场": ["near": "旅行箱的小轮滚过地砖缝", "medium": "旅客穿过挑高雨棚", "wide": "宽阔的人行轴线通向车站穹顶"],
            "老城小广场": ["near": "石砌水池边沿长出苔藓", "medium": "石泉旁聚着一群鸽子", "wide": "塔楼和红瓦房围着一片石板地"],
            "美术馆广场": ["near": "金属雕塑表面映出变形的铺地", "medium": "镂空雕塑框住经过的人影", "wide": "几何体建筑分列下沉广场两侧"],
        ],
        "cyber": [
            "机械城维修栈桥": ["near": "机械臂的夹爪扣住合金接头", "medium": "检修机械臂悬停在涡轮旁", "wide": "栈桥网连接数座动力塔"],
            "未来港区": ["near": "无人吊机的吊钩绷紧钢缆", "medium": "无人吊机正移送货舱", "wide": "成排装卸塔沿着人工港湾延伸"],
            "高架磁轨枢纽": ["near": "磁轨护板的缝隙透出微光", "medium": "悬浮车厢刚刚离站", "wide": "数条磁轨在空中交错换层"],
            "露天机械船坞": ["near": "液压杆顶开一片磨损的舱甲", "medium": "维修机器人攀上船体", "wide": "巨型舰体躺在阶梯状干船坞中"],
            "赛博城区冷却场": ["near": "管线接头露出细密的散热片", "medium": "扇叶在防护网后缓慢转动", "wide": "成束的冷却管跨过工业城区"],
            "空中货运平台": ["near": "停机坪上的金属卡榫刚刚松开", "medium": "无人货艇垂直离开泊位", "wide": "多层起降平台环绕中枢塔"],
        ],
        "countryside": [
            "山村梯田": ["near": "田埂上的草根抓住碎土", "medium": "农人挑着竹筐走过田埂", "wide": "层层田面顺着等高线绕过山坳"],
            "水乡村口": ["near": "小船的木桨搁在石阶边", "medium": "一艘小船钻过村口石桥", "wide": "沿河的瓦屋在支流交汇处分开"],
            "田野机耕道": ["near": "车辙里散落几截秸秆", "medium": "拖拉机正拐入田间", "wide": "不同深浅的田块拼成大片网格"],
            "乡间果园": ["near": "粗糙枝杈上系着细麻绳", "medium": "木梯斜靠在一棵果树旁", "wide": "成行果树从缓坡延伸到村边"],
            "村边牧场": ["near": "木栅栏的结疤旁绕着草茎", "medium": "几头牛缓缓走过饮水槽", "wide": "牧草地被矮石墙分成几片"],
            "农舍院外": ["near": "竹筛搭在石磨边沿", "medium": "几只鸡在柴垛边觅食", "wide": "散落的院落之间穿插着农田"],
        ],
        "mountain": [
            "高山湖畔": ["near": "水纹在浅滩的卵石上晃动", "medium": "一片碎石滩探入湖面", "wide": "群峰环抱狭长的湖盆"],
            "峡谷溪床": ["near": "急流从两块砾石之间挤过", "medium": "溪水绕过巨石跌落成潭", "wide": "河道在两壁间连续转弯"],
            "山脊步道": ["near": "碎石间露出层叠岩片", "medium": "步道绕过突出的岩角", "wide": "数道山梁在垭口交汇"],
            "石灰岩峰林": ["near": "石缝中扎着一株矮松", "medium": "孤峰脚下露出天然岩洞", "wide": "锥形山峰从谷底拔起"],
            "山间瀑布": ["near": "水珠从青苔边缘弹起", "medium": "水流沿岩台分成几股", "wide": "一道白瀑悬在陡峭山壁间"],
            "高原砾石坡": ["near": "片岩上生着斑驳的地衣", "medium": "一小群岩羊横穿石坡", "wide": "裸露的岩层在山腰起伏成带"],
        ],
    ]

    private static let viewpoints: [String: [String]] = [
        "near": ["近景，贴近主体平视，保留周围环境", "近景，从上方斜俯看细节", "近景，用广角突出近大远小的透视", "近景，透过前景的缝隙看过去"],
        "medium": ["中景，以人眼高度平视", "中景，降低机位微微仰视", "中景，从稍高处斜向下看", "中景，隔着一段距离用长焦拉近"],
        "wide": ["全景，从高空斜向下俯瞰", "全景，在开阔处平视远方", "全景，用广角把近处地形和天际一同收入画面", "全景，从远处用长焦压缩空间层次"],
    ]

    private static let compositions = [
        "从左向右斜看，线条从左下方伸向右侧纵深",
        "从右向左斜看，线条从右下方伸向左侧纵深",
        "正对主体，沿中轴向深处展开，两侧景物相互呼应",
        "侧看主体，让视线从左侧三分处移向右边的开阔空间",
        "侧看主体，让视线从右侧三分处移向左边的开阔空间",
        "横向取景，让景物沿水平方向铺开，形成疏密相间的节奏",
    ]

    private static func atmosphere(_ condition: String) -> String {
        switch condition {
        case "clear": return "空气通透，远处轮廓清晰，受光面与背光面分明。"
        case "cloud": return "层次不同的云团之间透出天空，地面明暗随云隙变化。"
        case "overcast": return "连绵云层遮住天空，漫射光包裹景物，地面几乎没有硬阴影。"
        case "rain": return "连续的云层遮住日轮，湿润表面映出柔和天光。用落在水面的涟漪或沿物体边缘滴落的雨珠表现正在下雨。"
        case "thunder": return "积雨云压低天际，阵风将雨幕吹斜，远处的轮廓时隐时现，保留云底的明暗层次。"
        case "snow": return "少量近处雪花清晰可辨，远处融入空气；积雪沿着朝上的表面堆叠，背风处略厚。"
        case "fog": return "空气中的雾逐层吞没景物，近处仍有清晰纹理，远处轮廓与天空融为一体。"
        case "dust": return "悬浮尘粒使远景发灰、反差减弱，天际线隐约透出，近处轮廓仍然可辨。"
        case "wind": return "用现场能被风带动的细节表现一致的风向，区分迎风处与遮蔽处。"
        case "sleet": return "湿雪与雨滴一同落下，近处的表面留下薄薄的融雪，边缘化作水珠。"
        default: return "空气通透，远处轮廓清晰，受光面与背光面分明。"
        }
    }

    static func condition(of detail: WeatherDetail?) -> String {
        let text = detail?.now?.text ?? ""
        let code = Int(detail?.now?.iconCode ?? "") ?? 100
        if text.contains("雨夹雪") || text.contains("雨雪") { return "sleet" }
        if text.contains("雷") { return "thunder" }
        if text.contains("雪") { return "snow" }
        if text.contains("雨") { return "rain" }
        if text.contains("雾") || text.contains("霾") { return "fog" }
        if text.contains("沙") || text.contains("尘") { return "dust" }
        if text.contains("阴") { return "overcast" }
        if text.contains("云") { return "cloud" }
        if (200..<300).contains(code) || text.contains("风") { return "wind" }
        return "clear"
    }

    static func makeArtwork(detail: WeatherDetail, config: WeatherBgConfig, now: Date = Date()) -> WeatherArtwork {
        let weatherText = detail.now?.text ?? ""
        let iconCode = detail.now?.iconCode ?? ""
        let city = detail.now?.city ?? "未知城市"
        var condition = condition(of: detail)
        if weatherText.contains("雨夹雪") || weatherText.contains("雨雪") { condition = "sleet" }
        else if weatherText.contains("霾") || weatherText.contains("尘") || weatherText.contains("沙") { condition = "dust" }
        else if let code = Int(iconCode), (200..<300).contains(code) { condition = "wind" }

        let hour = Calendar.current.component(.hour, from: now)
        let month = Calendar.current.component(.month, from: now) - 1
        let night = hour < 6 || hour >= 19
        let latPart = detail.locationId?.split(separator: ",").last.flatMap { Double($0) }
        let southern = (latPart ?? 30) < 0
        let seasons = ["冬", "春", "夏", "秋"]
        let season = seasons[((month + (southern ? 7 : 1)) % 12) / 3]

        let light: String
        if hour < 6 || hour >= 19 { light = "夜间，保留夜色和局部微光" }
        else if hour < 9 { light = "清晨，光线从较低处入景" }
        else if hour >= 16 { light = "傍晚，环境光逐渐转弱" }
        else { light = "白天，按云量控制光照强弱" }

        let fixedTheme = scenePlaces[config.sceneTheme] != nil ? config.sceneTheme : nil
        let trimmedScene = config.scene.trimmingCharacters(in: .whitespacesAndNewlines)
        let customScene = (config.sceneTheme == "custom") ? trimmedScene : ""
        var autoTheme: String? = nil
        var framing: [String: String]? = nil
        var setting = customScene

        if setting.isEmpty {
            let ids = ["city", "coast", "park", "plaza", "cyber", "countryside", "mountain"]
            var theme = fixedTheme ?? ids[Int.random(in: 0..<ids.count)]
            if fixedTheme == nil {
                if let last = UserDefaults.standard.string(forKey: "ihomy:weather-bg:last-auto-scene"),
                   let idx = ids.firstIndex(of: last) {
                    theme = ids[(idx + 1) % ids.count]
                }
                autoTheme = theme
            }
            let places = scenePlaces[theme] ?? []
            let place = places.randomElement() ?? "城市街区"
            let distances = ["near", "medium", "wide"]
            let distance = distances.randomElement() ?? "medium"
            let subject = sceneSubjects[theme]?[place]?[distance] ?? ""
            let angle = (viewpoints[distance] ?? []).randomElement() ?? ""
            let composition = compositions.randomElement() ?? ""
            setting = "\(place)，\(subject)。\(angle)。\(composition)"
            framing = ["visited-\(theme)": place, "distance": distance, "composition": composition]
        }

        let stylePrompt = WeatherAiPrompts.style(config.style)
        let prompt = [
            "生成一幅铺满画面的户外环境景象，像在现场亲眼看见的一个瞬间。",
            stylePrompt,
            "取景意向：\(setting)。主要景物避开上下边缘，裁成宽幅后仍能看清，画面两侧明暗过渡柔和。",
            "\(season)季的\(light)。\(atmosphere(condition))画面中可见的景物遵循一致的光照和能见度。",
            "整幅画只呈现景物。避开招牌、广告牌和带字物品。画面任何位置都不要出现文字、字母、数字、城市名、天气名称、温度、日期、题款、签名、标志或天气图标；不要制作海报、预报卡片、边框或界面叠层。",
        ].joined(separator: "\n")

        var settings: [String] = [condition, config.style, customScene, config.size, config.watermark ? "true" : "false"]
        if let fixedTheme { settings.append(fixedTheme) }
        let key = [city, weatherText, iconCode, night ? "night" : "day", season, settings.joined(separator: "|")].joined(separator: "|")
        return WeatherArtwork(prompt: prompt, key: key, autoTheme: autoTheme, framing: framing)
    }

    static func loadConfig() -> WeatherBgConfig {
        guard let data = UserDefaults.standard.data(forKey: defaultsKey),
              let cfg = try? JSONDecoder().decode(WeatherBgConfig.self, from: data) else {
            return WeatherBgConfig()
        }
        return normalize(cfg)
    }

    static func saveConfig(_ config: WeatherBgConfig) {
        if let data = try? JSONEncoder().encode(normalize(config)) {
            UserDefaults.standard.set(data, forKey: defaultsKey)
        }
    }

    static func normalize(_ config: WeatherBgConfig) -> WeatherBgConfig {
        var next = config
        if !WeatherAiStyles.styleIds.contains(next.style) { next.style = "photo" }
        if !WeatherAiStyles.sceneThemeIds.contains(next.sceneTheme) { next.sceneTheme = "auto" }
        next.scene = String(next.scene.trimmingCharacters(in: .whitespacesAndNewlines).prefix(200))
        next.refreshDays = min(90, max(1, next.refreshDays))
        return next
    }
}

private enum WeatherAiPrompts {
    static func style(_ id: String) -> String {
        WeatherAiStyles.stylePrompts[id] ?? WeatherAiStyles.stylePrompts["photo"] ?? ""
    }
}
