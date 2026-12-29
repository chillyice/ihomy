# ihomy · Apple 后台操作清单

适用于已能安装 TestFlight 的个人开发者和配对式 Apple Watch。核对日期为 2026 年 12 月 29 日。主应用沿用 `top.ihomy.app`。以下标识来自工程，尚未在你的 Apple 账户中核实。

**本轮在后台做完第 1–5 步即可停下。** 通常只需新增两个精确 App ID 和一个手表 App Group。现有标识先搜索，找到后检查配置。不要删除旧标识、移除旧分组、撤销证书或替换现有密钥。手机及手表使用同一个 App Store Connect 应用记录。

## 1. 核对账号、团队和现有标识

1. 用原先成功上传 TestFlight 的 Apple 账户登录 [Apple Developer](https://developer.apple.com/account/)。使用账户持有人身份，确认右上角选中原来的个人开发团队。核对会员资格和页面上有无待处理的协议。需要签署的条款由你本人审阅。
2. 打开 [Certificates, Identifiers & Profiles → Identifiers](https://developer.apple.com/account/resources/identifiers/list)。右上角筛选 **App IDs**，搜 `top.ihomy.app`。按完整字符串核对，不能把名称相似的旧工程、通配符条目或别的团队作为当前目标。
3. 点主应用，记下页面中的 **App ID Prefix**，另在账户会员资料核对 **Team ID**。两者各有用途，网站关联文件按主应用实际前缀生成。不要根据证书名称猜前缀。[Apple 前缀说明](https://developer.apple.com/library/archive/qa/qa1879/_index.html)
4. 先看表里前三项。如果原有项找不到，先检查团队、筛选条件和旧的 TestFlight 应用记录。已确认属于本工程而确实缺少的扩展，按第 3 步创建。若提示标识不可用，停在该项并记录提示，不要随意改后缀。

| 目标 | 精确 Bundle ID | 应分配的 App Group | 本轮检查 |
| --- | --- | --- | --- |
| iPhone / iPad 主应用 | `top.ihomy.app` | `group.top.ihomy.app` | App Groups、HealthKit、NFC Tag Reading |
| 手机组件与实时活动 | `top.ihomy.app.widgets` | `group.top.ihomy.app` | App Groups |
| 手机分享扩展 | `top.ihomy.app.share` | `group.top.ihomy.app` | App Groups |
| 手表伴侣 App | `top.ihomy.app.watchkitapp` | `group.top.ihomy.app.watch` | App Groups |
| 手表表盘扩展 | `top.ihomy.app.watchkitapp.glance` | `group.top.ihomy.app.watch` | App Groups |

测试目标 `.tests`、`.directorytests` 无须作为发行包注册。桌面小组件、锁屏、灵动岛和系统控制共用手机的 Widgets 扩展。手表不另建登录、推送或健康目标。

## 2. 创建手表共享组

1. 仍在 **Identifiers**，把列表筛选从 **App IDs** 换到 **App Groups**。核对原组 `group.top.ihomy.app`，保留其现有绑定。
2. 搜索 `group.top.ihomy.app.watch`。若已存在，跳到第 3 步。若不存在，点左上角 **＋ → App Groups → Continue**。
3. **Description** 可填 `ihomy Watch Shared`。**Identifier** 填 `group.top.ihomy.app.watch`。若页面预置了 `group.`，只填后面的 `top.ihomy.app.watch`，预览要与完整值完全一致。
4. 点 **Continue → Register**，回列表再次搜索。此时只完成了建组，第 3 步仍须把两个手表目标逐一加入组。

[注册 App 小组](https://developer.apple.com/cn/help/account/identifiers/register-an-app-group/) · [watchOS 支持的功能](https://developer.apple.com/help/account/reference/supported-capabilities-watchos)

## 3. 注册两个手表标识并分配共享组

按下表逐个操作。**Description** 是后台便于识别的名称，可调整。**Bundle ID** 必须与工程逐字符一致。

| 顺序 | 建议 Description | Bundle ID |
| --- | --- | --- |
| 先建伴侣 App | `ihomy Watch` | `top.ihomy.app.watchkitapp` |
| 再建表盘扩展 | `ihomy Watch Glance` | `top.ihomy.app.watchkitapp.glance` |

1. 切回 **App IDs**，逐个搜索上表值。未找到时点 **＋ → App IDs → Continue → App → Continue**。若界面自动选择 App，直接继续。两次都用 App ID，表盘也按 App ID 注册。
2. 填 **Description**，选择 **Explicit**，填写 **Bundle ID**。不含团队编号、App ID 前缀或 `group.`。
3. 在 **Capabilities** 勾选 **App Groups**，点 **Continue** 核对后 **Register**。若注册页不能分组，先注册再编辑。
4. 重新打开该 App ID，进入 **Edit → App Groups → Configure**，有的页面显示 **Edit**。只选择 `group.top.ihomy.app.watch`，点 **Continue → Save**，出现确认框时核对后点 **Confirm**。
5. 回到列表再打开一次，确认组已保存。对第二个 App ID 重复上述步骤。若发现错误的既有绑定，先保留现场核对归属。

手表和表盘通过手表本地容器共享可选的待办数量、下一项时间及有效期。手机和手表之间走 WatchConnectivity。项目没有要求两个设备共用同一个 App Group。

[注册精确 App ID](https://developer.apple.com/cn/help/account/identifiers/register-an-app-id/) · [启用功能及分配 App Groups](https://developer.apple.com/cn/help/account/identifiers/enable-app-capabilities/)

## 4. 核对手机能力、证书与签名

**只保存确实需要的改动。** Apple 指出修改 App ID 功能会使关联的预置描述文件失效。先完成必要的修改，再由自动签名更新或按下文手动重新生成。[Apple 功能变更说明](https://developer.apple.com/cn/help/account/identifiers/enable-app-capabilities/)

- 主应用 `top.ihomy.app` 进入 **Edit**，核对 **App Groups → Configure** 已选 `group.top.ihomy.app`。核对 **HealthKit** 和 **NFC Tag Reading**，后者可能显示为 **Near Field Communication Tag Reading**。已启用就保持原样，缺少时勾选并 **Save → Confirm**。
- 当前健康功能只读本人授权的数据。此次不额外申请临床健康记录或 HealthKit 后台交付。NFC 使用 `TAG`，系统标签扫描和网页链接唤起分开验收。[HealthKit 配置](https://developer.apple.com/documentation/xcode/configuring-healthkit-access) · [NFC 读标签](https://developer.apple.com/documentation/corenfc/building-an-nfc-tag-reader-app)
- 依次打开 `top.ihomy.app.widgets`、`top.ihomy.app.share`，核对 **App Groups** 已选 `group.top.ihomy.app`，不要给这两个目标增加手表组。主包、扩展和手表没有本次新增的 iCloud、Apple 登录、SiriKit 或独立推送需求。Apple 默认已勾选的功能不在本轮清理。
- 在 [Certificates](https://developer.apple.com/account/resources/certificates/list) 核对原 **Apple Distribution** 证书的状态、到期日及归属。需要本机直装时再核对 **Apple Development**。现有分发证书可用时继续使用，增加手表目标不要求为每个目标新建一张证书。
- **使用当前自动签名** 时，先不手建五份描述文件。以后在 Mac 或获准的分发流程中由 Xcode 为相应目标处理。自动管理的描述文件可能不会列在开发者网站上。[自动签名与描述文件](https://developer.apple.com/cn/help/account/provisioning-profiles/edit-download-or-delete-profiles/)
- **仅手动签名或自动签名明确失败时**，到 [Profiles](https://developer.apple.com/account/resources/profiles/list) 查具体失败的 App ID。可更新的旧文件点 **Edit → Generate**。需要新建时点 **＋ → Distribution → App Store Connect**，选对应精确 App ID、同一张已确认的分发证书，命名后 **Generate → Download**。对需要手签的每个目标分别办理，五个目标不能共用一份描述文件。[分发描述文件](https://developer.apple.com/cn/help/account/provisioning-profiles/create-an-app-store-provisioning-profile/)
- **仅开发直装** 时，在 Mac 上连接 iPhone 并配对手表，优先使用 Xcode 自动管理。若手动办理，按需要在 **Devices** 登记测试设备，创建 Development 描述文件并选对应设备。通过 TestFlight 安装无需按此方式收集 UDID。[注册设备](https://developer.apple.com/cn/help/account/devices/register-a-single-device/) · [开发描述文件](https://developer.apple.com/cn/help/account/provisioning-profiles/create-a-development-provisioning-profile/)

## 5. 核对 App Store Connect 并停在上传之前

1. 登录 [App Store Connect → App](https://appstoreconnect.apple.com/apps)，打开之前成功测试的 **ihomy**，在 **App 信息** 核对主 Bundle ID 为 `top.ihomy.app`。不要再点“新建 App”，手表伴侣和表盘都随主包上传。[Apple Watch 与现有 iOS 应用记录](https://developer.apple.com/cn/help/app-store-connect/create-an-app-record/add-platforms/)
2. 进入 **TestFlight → iOS → 构建版本**，查看上传记录，展开版本核对 **Version** 和 **Build**。记下最新已用组合以及 `19.54` 是否已有构建，包含正在处理的记录。下一次选未使用的更高正整数，五包用同一构建号。不要把本地占位值 `1` 当成已确认可用的编号。[查看构建版本及元数据](https://developer.apple.com/cn/help/app-store-connect/manage-builds/view-builds-and-metadata/)
3. 打开 **内部测试** 的现有群组，查看哪些群组会自动分发新构建。为避免家庭成员提前收到测试版，先确认只有计划中的自测人员会收到。现有群组若已开启自动分发，在确定处理方式前不要上传。无需修改旧测试者或让旧构建过期。
4. 先自行测试。将来如有家庭成员没有 App Store Connect 访问权限，使用外部测试并预留 Beta 审核。若以后要外测，不选择 **TestFlight Internal Only**。[内部测试](https://developer.apple.com/cn/help/app-store-connect/test-a-beta-version/add-internal-testers/) · [外部测试](https://developer.apple.com/cn/help/app-store-connect/test-a-beta-version/invite-external-testers/)
5. 本轮到此停止，不录入真实家庭账号，不上传、不邀请、不提审。正式发布时再到对应 iOS 版本的 **预览和截屏 → Apple Watch** 补充手表截屏，在应用描述里说明支持的功能。[watchOS 上架资料](https://developer.apple.com/cn/help/app-store-connect/create-an-app-record/add-watchos-app-information)

## 6. 需要测试远程通知和通用链接时再办理

**本地提醒、手表连接和腕上实时活动不依赖本项目的远程推送服务。** 默认 Release 没有启用 APNs 和关联域。需要测试通知送达或网页链接接管时，先确认日常测试服务、域名与审核隔离。Apple 后台勾选一项不会自动修改客户端签名、服务器配置或网站文件。

### 日常家庭远程推送

1. 在 **Identifiers → App IDs → top.ihomy.app → Edit** 核对 **Push Notifications**。决定启用后再勾选、保存，更新相应描述文件。无需给手表或三个扩展逐个开推送。
2. 先看 [Keys](https://developer.apple.com/account/resources/authkeys/list) 是否已有可用、已安全保管且范围适合的 **APNs** 服务密钥。不要把 App Store Connect API 的上传密钥用于发推送。现有后端走 APNs 令牌方式，无须另办客户端 TLS 推送证书。
3. 确需新建时点 **＋**，名称可用 `ihomy Daily Push`。勾 **Apple Push Notifications service (APNs)**，进入 **Configure**。TestFlight 对应 **Production**，若可选则优先选 **Topic Specific**，只授权 `top.ihomy.app`。开发直装通常走 Sandbox，不能用其结果代替 TestFlight。按页面完成保存、继续、核对和注册。[APNs 服务密钥](https://developer.apple.com/cn/help/account/keys/create-a-private-key) · [环境与主题范围](https://developer.apple.com/documentation/usernotifications/establishing-a-token-based-connection-to-apns) · [推送环境](https://developer.apple.com/documentation/bundleresources/entitlements/aps-environment)
4. 只有安全保管路径已准备好才点 **Download**，专用密钥只能下载一次。不要发送 `.p8`、`.p12`、私钥、密码、验证码或后台截图中的敏感内容。密钥只供获准的日常后端使用，不能加入客户端或审核环境。
5. 客户端还需选用包含 `aps-environment=production` 的 Release 权限文件，并为主目标设置 `IHOMY_PUSH_FLAG=IHOMY_DAILY_PUSH`。实际服务器配置、设备登记、投递与撤回验证按[推送隔离清单](push-links.md)单独办理。

### Universal Links 与 NFC 链接

1. 若需从网站唤起应用，在主 App ID 打开 **Associated Domains** 并更新描述文件。`applinks:ihomy.top` 在主应用权限中设置。这里不需要创建用于 Apple 登录的 Services ID。
2. 使用第 1 步核实的 **主 App ID Prefix** 生成 AASA。只认 `<实际前缀>.top.ihomy.app`。现有脚本接管 `/album`、`/chat`、`/kitchen`、`/notification`，以及 `/n/` 后接 22 位的标签路径。需要保留同域已配置的其他关联记录。
3. 网站须在 `https://ihomy.top/.well-known/apple-app-site-association` 直接返回有效 JSON，HTTPS、200、无登录、无重定向。审核域名、找回密码、邀请链接不在本轮扩大范围内。将来获准部署后用真机验证。[关联域文件要求](https://developer.apple.com/documentation/xcode/supporting-associated-domains)

## 7. 本地准备与后续验证

- 当前 Swift 主工程使用 iOS 17 及以上，配对手表为 watchOS 10 及以上。上传的 SDK 基线为 Xcode 26 及对应的 iOS、watchOS 26 或更高 SDK。[Apple SDK 要求](https://developer.apple.com/cn/support/upcoming-requirements/requirement-20260428a/)
- [手机工程](../../frontend/ios-native/project.yml) 与[含手表工程](../../frontend/ios-native/project-watch.yml)保留同一主应用。Mac 上从仓库根执行 `bash frontend/ios-native/verify.sh --with-watch` 先跑无签名检查。仅验手机时不带参数。登录与服务联调前必须确认使用隔离测试服务。
- 两条原生手动工作流提供 `with_watch`，默认关闭。开启后选用配对工程。未来要测试设备 Release 编译，在 **iOS Native compile check** 选 `with_watch=true`、`macOnly=false`、`hosted=false`。以后经批准用 **iOS Native TestFlight** 导出时同样选 `with_watch=true` 并确认 `build_number`。`upload=false` 仍会消耗 macOS 额度、使用签名、生成 IPA 并保存到 GitHub 构件，当前不要启动。
- 导出和上传前先验归档目录下的三包或五包结构、版本、隐私清单及可执行文件。只有 `upload=false` 的导出路径会对最终 IPA 再运行签名校验。`upload=true` 通过 Xcode 直接上传，不能把前面的结构检查当作最终签名证据。先在同一提交取得可导出的结果，未确认前不走上传。
- `with_watch` 只决定目标组合。APNs 和关联域需要单独配置，现有工作流不自动注入。经确认后可在仓库外新目录使用 `prepare_links.py` 按需生成输入。主应用 Release 用 `IHOMY_RELEASE_ENTITLEMENTS` 指向该文件。核验已获准导出的包时，`verify-distribution.py` 的 `--with-watch`、`--apns`、`--app-prefix` 分别检查五个包、生产推送和主应用的关联域及其前缀。实际证书比对使用另行传入的公开证书 SHA-1。以上开关不会部署站点或发送推送。
- 首次配对验收按[13 项测试单](full-test.md)执行。开发签名、TestFlight、App Store 审核和中国大陆供应各自留证。`ITSAppUsesNonExemptEncryption` 的配置不能代替出口合规判断。ICP备案、隐私和支持网址等未确认信息继续留空。

## 8. 只需回报这些非敏感结果

- 三个原手机目标与原组是否正确，HealthKit 和 NFC 是否已启用。
- 两个手表目标是否分别关联 `group.top.ihomy.app.watch`。如失败，记录哪一项和脱敏错误文案。
- 原分发证书是否仍有效。App ID Prefix 与 Team ID 是否一致。要生成真实 AASA 时才需要公开的主应用前缀。
- 最新版本和 Build、`19.54` 已用 Build，以及旧群组是否开启自动分发。
- 是否将远程推送和 Universal Links 纳入下一次测试。无需提供任何签名材料、密钥文件或测试账号。
