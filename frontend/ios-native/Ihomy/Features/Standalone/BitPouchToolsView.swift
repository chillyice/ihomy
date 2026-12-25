import SwiftUI

/// bit_pouch 在线工具目录(对应 Web `views/bitpouch/BitPouchTools.vue`)。
/// 独立产品页面壳:编号清单 + 关键词筛选;具体工具界面沿用 Web 工作台入口。
struct BitPouchToolsView: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.dismiss) private var dismiss

    @State private var keyword = ""
    @State private var showLanding = false

    private let tools: [ToolsBpTool] = [
        ToolsBpTool(id: "format", no: "01", title: "格式化", desc: "格式化、压缩、校验 JSON / XML / HTML / SVG；JSON 可按键名排序", keywords: ["json", "xml", "html", "svg", "format", "minify", "sort", "格式化", "压缩", "校验"]),
        ToolsBpTool(id: "codec", no: "02", title: "字符编码转换", desc: "Unicode / ASCII 码位 / HTML 实体 / URL / Base64 互转", keywords: ["codec", "unicode", "base64", "url", "html", "编码", "转义"]),
        ToolsBpTool(id: "base", no: "03", title: "进制转换", desc: "2–36 进制互转，大整数精确计算", keywords: ["base", "radix", "binary", "hex", "进制", "二进制", "十六进制"]),
        ToolsBpTool(id: "packet", no: "04", title: "网络报文解析", desc: "自动识别以太网 / IP / TCP / UDP 等协议，逐字段解释报文含义", keywords: ["packet", "hex", "ethernet", "ipv4", "ipv6", "tcp", "udp", "dns", "checksum", "报文", "抓包", "协议", "校验"]),
        ToolsBpTool(id: "subnet", no: "05", title: "子网掩码计算", desc: "IPv4 网络地址 / 广播地址 / 可用主机范围与掩码换算", keywords: ["subnet", "cidr", "netmask", "ip", "子网", "掩码", "网段"]),
        ToolsBpTool(id: "hash", no: "06", title: "哈希与校验", desc: "MD5 / SHA / CRC32 / HMAC，文本与文件摘要，全程本地", keywords: ["hash", "md5", "sha", "crc32", "hmac", "摘要", "校验"]),
        ToolsBpTool(id: "generator", no: "07", title: "随机生成器", desc: "密码 / UUID / ULID / 随机字节 / 抽签分组，本地生成", keywords: ["password", "random", "uuid", "ulid", "nanoid", "密码", "随机"]),
        ToolsBpTool(id: "timestamp", no: "08", title: "时间工具箱", desc: "时间戳 / 时区 / 日期差 / Cron，本地换算", keywords: ["timestamp", "timezone", "date", "时间戳", "时区", "日期差"]),
        ToolsBpTool(id: "regex", no: "09", title: "正则测试", desc: "实时匹配 / 捕获组 / 替换预览，病态表达式自动超时中断", keywords: ["regex", "regexp", "match", "replace", "正则", "匹配", "替换"]),
        ToolsBpTool(id: "text", no: "10", title: "文本清洗与对比", desc: "清洗 / 命名转换 / Markdown 表格 / 文本 diff", keywords: ["text", "clean", "case", "diff", "文本", "清洗", "对比"]),
        ToolsBpTool(id: "ops", no: "11", title: "运维命令速查", desc: "常用命令与参考表，一键复制", keywords: ["ops", "shell", "nginx", "docker", "systemd", "ssh", "运维", "命令"]),
        ToolsBpTool(id: "jwt", no: "12", title: "JWT 与密钥", desc: "解码 / 验签 / 密钥对 / AES 加解密", keywords: ["jwt", "token", "hmac", "rsa", "jws", "令牌", "验签"]),
        ToolsBpTool(id: "color", no: "13", title: "颜色转换", desc: "HEX / RGB / HSL / LAB 互转，WCAG 对比度与配色", keywords: ["color", "hex", "rgb", "hsl", "lab", "contrast", "wcag", "gradient", "颜色", "对比度", "配色"]),
        ToolsBpTool(id: "unit", no: "14", title: "单位换算", desc: "长度、重量、温度、面积、体积、速度与数据单位互转", keywords: ["unit", "length", "weight", "temperature", "convert", "单位", "换算", "长度", "重量", "温度"]),
        ToolsBpTool(id: "image", no: "15", title: "图片处理", desc: "压缩、缩放、ICO 与 EXIF 查看，图片只在本机处理", keywords: ["image", "compress", "resize", "favicon", "ico", "exif", "图片", "压缩", "图标"]),
        ToolsBpTool(id: "file", no: "16", title: "文件工具", desc: "文件类型识别、MIME 查询、ZIP 打包与解压", keywords: ["file", "magic", "mime", "zip", "unzip", "archive", "文件", "类型", "压缩包"]),
        ToolsBpTool(id: "pdf", no: "17", title: "PDF 转换", desc: "PDF 转图片 / 图片合成 PDF / 提取文字", keywords: ["pdf", "image", "text", "convert", "转换", "提取文字"]),
        ToolsBpTool(id: "url", no: "18", title: "URL 解析", desc: "拆解 URL 的协议、主机、路径、片段与查询参数", keywords: ["url", "uri", "query", "params", "search", "链接", "参数", "解析"]),
        ToolsBpTool(id: "uuid", no: "19", title: "UUID 生成", desc: "批量生成 UUID v4，或解析现有 UUID 的版本与变体", keywords: ["uuid", "guid", "v4", "random", "id", "标识", "唯一", "生成"]),
        ToolsBpTool(id: "data-format", no: "20", title: "数据格式转换", desc: "YAML / TOML / INI / .env / Properties 与 JSON 互转，自动识别并提示风险", keywords: ["yaml", "toml", "ini", "env", "properties", "json", "convert", "配置", "转换"]),
        ToolsBpTool(id: "http-message", no: "21", title: "HTTP 报文", desc: "解析或生成原始 HTTP/1.x 请求与响应，展开头、Cookie、查询与正文", keywords: ["http", "request", "response", "header", "cookie", "chunked", "报文", "请求", "响应"]),
        ToolsBpTool(id: "curl-convert", no: "22", title: "cURL 转换", desc: "把 cURL 命令转换为 fetch / axios / Python / Go / PowerShell 代码", keywords: ["curl", "fetch", "axios", "python", "go", "powershell", "http", "请求", "转换"]),
        ToolsBpTool(id: "ip-range", no: "23", title: "IP 段计算", desc: "CIDR 合并、范围互转、包含判断与排除，支持 IPv4 / IPv6", keywords: ["ip", "cidr", "subnet", "range", "ipv4", "ipv6", "网段", "合并", "排除"]),
        ToolsBpTool(id: "mqtt-topic", no: "24", title: "MQTT 主题", desc: "解析主题层级、共享订阅与通配符，并判断过滤器是否匹配", keywords: ["mqtt", "topic", "filter", "wildcard", "share", "主题", "通配", "订阅"])
    ]

    private var compact: Bool { env.layout.isMobileLayout }

    private var visible: [ToolsBpTool] {
        let needle = keyword.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !needle.isEmpty else { return tools }
        return tools.filter { tool in
            ([tool.title, tool.desc] + tool.keywords).contains { $0.lowercased().contains(needle) }
        }
    }

    private var gridColumns: [GridItem] {
        let count: Int
        if compact {
            count = 1
        } else {
            let width = UIScreen.main.bounds.width
            count = width >= 1080 ? 3 : 2
        }
        return Array(repeating: GridItem(.flexible(), spacing: 0, alignment: .topLeading), count: count)
    }

    var body: some View {
        let p = StandaloneBpPalette.make(colorScheme)
        ZStack {
            StandaloneBpBackground(palette: p)
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    StandaloneBpTop(
                        palette: p,
                        compact: compact,
                        onBack: { dismiss() },
                        onOnline: nil,
                        onDownload: { showLanding = true },
                        onFeatures: { showLanding = true },
                        onNotes: { showLanding = true }
                    )
                    VStack(alignment: .leading, spacing: 26) {
                        header(p: p)
                        searchRow(p: p)
                        if visible.isEmpty {
                            Text("没有匹配的工具")
                                .font(.system(size: 11.5))
                                .foregroundStyle(p.dim)
                                .padding(.vertical, 6)
                        } else {
                            toolIndex(p: p)
                        }
                        desktopHint(p: p)
                    }
                    .padding(.top, compact ? 20 : 30)
                    .padding(.bottom, compact ? 36 : 56)
                    .padding(.horizontal, compact ? 18 : 28)
                    footer(p: p)
                }
                .frame(maxWidth: 1140, alignment: .leading)
                .frame(maxWidth: .infinity)
            }
            .scrollIndicators(.hidden)
        }
        .background(p.bg.ignoresSafeArea())
        .navigationBarBackButtonHidden(true)
        .toolbar(.hidden, for: .navigationBar)
        .navigationDestination(isPresented: $showLanding) {
            BitPouchView()
        }
    }

    private func header(p: StandaloneBpPalette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("在线工具")
                .font(.system(size: compact ? 19 : 22, weight: .semibold, design: .monospaced))
                .foregroundStyle(p.text)
            Text("直接在页面里使用。输入与结果都留在本机，不上传服务器。")
                .font(.system(size: 13))
                .lineSpacing(6)
                .foregroundStyle(p.muted)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.top, 7)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.bottom, 16)
        .overlay(alignment: .bottom) {
            Rectangle().fill(p.line).frame(height: 1)
        }
    }

    private func searchRow(p: StandaloneBpPalette) -> some View {
        HStack(alignment: .center, spacing: 10) {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 13))
                    .foregroundStyle(p.dim)
                TextField(
                    "",
                    text: $keyword,
                    prompt: Text("搜索工具名称或关键词").foregroundStyle(p.dim)
                )
                .font(.system(size: 13, design: .monospaced))
                .foregroundStyle(p.text)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .accessibilityLabel("筛选")
            }
            .padding(.horizontal, 11)
            .frame(height: 40)
            .frame(maxWidth: .infinity)
            .background(p.bg)
            .overlay(
                RoundedRectangle(cornerRadius: 2, style: .continuous)
                    .strokeBorder(p.line, lineWidth: 1)
            )
            .clipShape(RoundedRectangle(cornerRadius: 2, style: .continuous))

            Text("\(visible.count) 个工具")
                .font(.system(size: 11.5, design: .monospaced))
                .foregroundStyle(p.dim)
                .fixedSize()
        }
    }

    private func toolIndex(p: StandaloneBpPalette) -> some View {
        LazyVGrid(columns: gridColumns, alignment: .leading, spacing: 0) {
            ForEach(visible) { tool in
                NavigationLink {
                    WebModuleView(path: "/bit-pouch/tools/\(tool.id)", title: tool.title)
                } label: {
                    VStack(alignment: .leading, spacing: 9) {
                        Text(tool.no)
                            .font(.system(size: 11, weight: .semibold, design: .monospaced))
                            .tracking(1.7)
                            .foregroundStyle(p.accent)
                        Text(tool.title)
                            .font(.system(size: 16, weight: .semibold, design: .monospaced))
                            .foregroundStyle(p.text)
                            .multilineTextAlignment(.leading)
                        Text(tool.desc)
                            .font(.system(size: 12.5))
                            .lineSpacing(6)
                            .foregroundStyle(p.muted)
                            .multilineTextAlignment(.leading)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    .padding(.horizontal, 24)
                    .padding(.top, 22)
                    .padding(.bottom, 24)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                    .background(p.panel)
                    .overlay(alignment: .trailing) {
                        Rectangle().fill(p.line).frame(width: 1)
                    }
                    .overlay(alignment: .bottom) {
                        Rectangle().fill(p.line).frame(height: 1)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .overlay(alignment: .top) {
            Rectangle().fill(p.line).frame(height: 1)
        }
        .overlay(alignment: .leading) {
            Rectangle().fill(p.line).frame(width: 1)
        }
    }

    private func desktopHint(p: StandaloneBpPalette) -> some View {
        HStack(spacing: 6) {
            Text("需要处理大文件或完全离线？")
                .font(.system(size: 11.5))
                .foregroundStyle(p.dim)
            Button {
                showLanding = true
            } label: {
                Text("下载桌面版")
                    .font(.system(size: 12.5))
                    .foregroundStyle(p.accent)
                    .overlay(alignment: .bottom) {
                        Rectangle().fill(p.accent.opacity(0.0)).frame(height: 1)
                    }
            }
            .buttonStyle(.plain)
        }
    }

    private func footer(p: StandaloneBpPalette) -> some View {
        HStack(spacing: 8) {
            Text("bit_pouch v\(StandaloneBpBrand.version)")
                .font(.system(size: 11, design: .monospaced))
                .tracking(0.5)
                .foregroundStyle(p.dim)
            Spacer(minLength: 0)
            Button {
                showLanding = true
            } label: {
                Text("返回 bit_pouch")
                    .font(.system(size: 12.5))
                    .foregroundStyle(p.accent)
            }
            .buttonStyle(.plain)
            Text("·")
                .font(.system(size: 11, design: .monospaced))
                .foregroundStyle(p.dim)
            Text("由 ihomy 托管")
                .font(.system(size: 11, design: .monospaced))
                .foregroundStyle(p.dim)
        }
        .padding(.horizontal, compact ? 18 : 28)
        .padding(.top, 16)
        .padding(.bottom, 28)
        .overlay(alignment: .top) {
            Rectangle().fill(p.line).frame(height: 1).padding(.horizontal, compact ? 18 : 28)
        }
    }
}

private struct ToolsBpTool: Identifiable {
    let id: String
    let no: String
    let title: String
    let desc: String
    let keywords: [String]
}
