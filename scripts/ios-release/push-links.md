# 日常家庭远程提醒与关联链接

此为待启用的发行输入。默认签名、Widget、分享扩展和站内通知沿用原配置。先跑 `python -B -m unittest discover -s scripts/ios-release -p test_prepare_links.py`。以 VERSION 为准，变更后重新核对 App.xcconfig、构建证据及截图，不能沿用旧版验收结论。

## 推送隔离

- 日常实例独占 Apple 生产推送。审核实例用 apple-review、独立数据源和 Redis，禁止挂载推送凭证、使用共享推送队列或访问生产推送出口。审核计划检测到启用 APNs、其密钥路径、存储盐或厨房 Web Push 私钥时拒绝启动。审核客户端不注册设备，不提供替代地址。保留独立网页演示。
- 日常用户在权限与设备中按账号与家庭选择群聊及私聊、家庭动态及纪念日，两项默认关闭。开启后默认北京时间 22 点至次日 8 点免打扰。私聊按账号和通信关系检查，家庭事件校验家庭。沿用通信屏蔽。失败、过期和队列拥堵可丢弃，站内记录仍是依据。
- 仅启用的日常实例提供 PUT /notification/device。身份与家庭由登录上下文确定。JSON 包含 installation 和 lease（随机 UUID v4）、revision（本机递增正整数）、token（设备标识十六进制）、chat、family、quiet（布尔）。两类均关闭时 token 传空字符串。返回 Result<Boolean>，旧版本请求不能覆盖新订阅。勿记录请求体或 Apple 设备 URL。设备标识加密存入 Redis，前台重新登记续期，七天未续期过期。隐私政策及商店标签须复核设备标识、目的、接收方、存储和删除周期。
- APNs 仅含通用提示、随机订阅标识和固定模块路径。前台和点击检查当前订阅，冷启动尚未确认时不跳转。退出时立即取消系统注册并尽力解绑，离线、注销竞态或已在途通知无法保证立即消失。iOS 在后台可自行显示通用提示。若要求审核设备零日常横幅，使用从未登录日常账号的专用设备，并验证退出和换号。不要以客户端过滤作为服务端隔离证明。

## Windows 本地乱序演练

在已缓存 `redis:8` 的 Windows Docker Desktop 上，从仓库根执行 `python -B scripts/ios-release/rehearse_push.py`。脚本读取 PushRegistry 中的实际 Lua，使用独立本机容器、禁用网络、仅 Unix 套接字，不拉取镜像、不连接业务 Redis 或 Apple。另跑 `PushRegistryTest` 和 `PushDispatchTest` 核对 Java 键归属、通信偏好及模拟回执。

当新账号的关闭请求先于本次开启请求到达，而设备仍绑定旧账号时，仅保留这次关闭对应的设备、用户、家庭和订阅标识组合摘要及版本，七天过期。不解绑旧账号，不阻止它随后自行解绑。设备端全部关闭后更换订阅标识。真机需验关闭后再开启、旧通知点击、账号切换和未确认订阅四条路径。

## 待人工批准的发布步骤

1. Apple 主 App ID 核对 Push Notifications 与 Associated Domains，按启用范围重新签发描述文件。确认 App ID Prefix，勿直接假定与 Team ID 相同。APNs 密钥仅挂载到日常后端，外部配置 ihomy.apns 下 team-id、key-id、key-file、storage-salt（独立随机至少 32 字节的 Base64）、enabled。仅在验证完成后开启。确认 HTTP/2 出口和独立 Redis，禁止任何审核实例复用。关闭时先停止分发。
2. 在仓库外新目录生成候选文件。按需使用 `python -B scripts/ios-release/prepare_links.py <新目录> --apns --app-prefix <已核对前缀> --android-sha256 <发布证书大写冒号分隔指纹>`，三个选项独立。脚本只做格式检查，不核验归属。Android 使用实际分发签名证书，不能用备案 SHA-1 替代。
3. 核对并合并网站已有声明。仅在 ihomy.top 通过 HTTPS 直接返回 /.well-known/apple-app-site-association 与 /.well-known/assetlinks.json，JSON、200、无登录或重定向，不能返回 SPA。接管 /album、/chat、/kitchen、/notification 精确入口，以及 /n/ 后跟 22 位标签码的入口。Android 主清单另含 /n/ 的 NDEF 与 HTTPS 过滤器，iOS 主应用需开启 NFC Tag Reading 并刷新签名配置。系统可能把带参数的同路径也交给 App，客户端拒绝执行。审核域名、邀请和找回密码不在声明中。
4. 生成 Xcode 工程后仅主应用 Release 使用 IHOMY_RELEASE_ENTITLEMENTS 指向候选文件，启用推送另传 IHOMY_PUSH_FLAG=IHOMY_DAILY_PUSH。不要全局覆盖 CODE_SIGN_ENTITLEMENTS。核验实际归档签名、环境和扩展。Android 候选清单经确认后合入 app/src/release/AndroidManifest.xml，检查最终合并结果。
5. 同一候选包真机验证拒绝授权、本地提醒、两类开关、静音、前后台、冷启动、跨账号与家庭、退出断网、设备标识更新、屏蔽、审核实例断网和双向无投递。验证四条链接、第三方域、审核域、未登录与未安装。记录版本和构建号。禁止使用真实家庭数据测试审核。
