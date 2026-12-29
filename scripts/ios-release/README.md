# ihomy Swift 正式发行准备（第一批）

[Apple 后台操作清单](apple-setup.md)按目标列出精确标识、容器、证书及构建前核对步骤。

[全功能测试与 Apple Watch](full-test.md) 汇总 P1–P8、W0–W4 验收步骤、独立签名准备与隔离检查。

第十批[原生演示](workspaces.md#native)已接入独立内存会话，尚待部署及设备验证。

第九批的[公开工作区与本机隔离](workspaces.md)说明演示入口、部署条件和双向验收。

第八批的[审核环境与账号生命周期](isolation.md)给出独立实例约束、名册操作、测试与送审前置条件。

第七批的[审核演练与提审材料](submission.md)包含临时隔离数据演练、商店文案、审核步骤、截图和未确认事项。演练单独创建并关闭临时 MySQL，不连接业务实例。

第四批的[首发范围、官方依据、证据检查和待决策项](review.md)仅用于提审准备，不改变客户端或服务端权限。

第二批的页面、配置、三目标隐私清单与商店申报工作表见[隐私与公共合规中心](privacy.md)。下文“拟建”描述第一批设计时的状态。

从仓库根执行。除上述独立演练外，工具只读默认源码，不访问网络、Apple、阿里云或生产库。配置文件仅供发行核对，不被 App 或服务器读取。没有批准、关闭或隐藏任何功能。

```powershell
python -B scripts/ios-release/check.py
python -B scripts/ios-release/test_check.py
python -B scripts/ios-release/check.py --require-fields
```

普通模式核对根版本、主包、扩展 ID、三目标共享组与隐私清单可解析性、默认 API、Android 默认包名、协议联系人和路由清单。严格模式在资料缺项时返回 2，格式或源码不一致返回非零。字段齐备也不能证明资料有效。只核对约定格式的 Swift 声明和调用点，不解析 Swift 语义、远端网页内容、运行时权限、构建覆盖值或最终签名。工具页面、动态链接和消息卡片仍需人工走查。

## 发行范围与服务端设计

[scope.json](scope.json) 每条 NativeRoute 只能归入一个组。新增入口先复核实际用途，再更新清单。分组用于审查，不能直接转换为路由黑名单。

| 组 | 建议保留的体验 | 需核实的边界与验收 |
|---|---|---|
| daily、account | 日程、任务、纪念日、购物、物品、厨房、天气、个人设置 | 区分本人和共享日程。拒绝系统权限仍能手工操作。始终允许查看协议、处理账号和退出 |
| family、photos | 家庭管理、家庭树、私人和家庭相册 | 未成年人监护、非注册人员信息、原图位置、分享撤回、回收站及切家后组件清理 |
| publishing、messages | 私人日记、邀请协作和家庭消息 | 分开评估公开发布、跨圈、即时通信、通话。核验身份要求、举报、屏蔽和消息投递。通话仍由 ChatComposerView 打开 /chat |
| finance、sensitive | 手工记账、计算、本人文件及授权设备 | 账本档位、保险箱验证、网盘授权和局域网访问分开检查。禁止把金融服务等同于收支记录 |
| health | 本人查看、按需导入 | 独立检查读取、上传、后台、快照和撤回。SettingsHealthPanel 仍嵌入导入页。确认主体和数据生命周期 |
| media | 自有文件阅读播放 | 公共书库、影视及音乐分发另核内容授权和许可，检查外部链接和演示资源 |
| tools、web | 日常本地工具 | V19.40 需查 ai-playground 网页回退，当前在途版本另有 AiWorkspaceView 原生入口，模型调用均需独立核查。检查通用 web、工具回退、BitPouchToolsView 的最终地址及重定向 |
| games | 保留已有实现和家庭使用 | /games、/games/homestead、garden、邀请、深链、ROM、联机和奖励逐项核实资质与版权 |
| distribution、operations | 保留帮助和合法管理操作 | 检查产品跳转及安装包分发，运维仍执行服务端角色与方法权限 |

### 兼容约束

1. 保持现有综合实例配置。StoreBoundary.java:28、42–82 的专用实例只允许有限请求，StoreAccountService.java:66–79 还校验独立库。不能为 Swift 完整版全局开启旧开关。
2. 若确需差异化发行，由服务端按可信的服务实例或已授权账号范围确定可用业务，叠加现有角色、家庭、资源归属、协议、监护与可见性。无法可靠区分时先解决服务边界。客户端平台字符串、本机偏好和审核身份不作为授权依据。
3. 后续按具体操作区分私人读取、家庭分享、公开发布、第三方传输和资源分发。共用策略同时覆盖 HTTP、文件、WS、分享、后台任务和扩展。能力摘要只指导 UI，写入与读取时仍重新授权。旧版响应兼容，切家、撤权和退出清理缓存。
4. 双家庭验收用虚构的 A、B 家庭及跨家成员。逐项验证首页、搜索、历史、聊天卡片、外链、WebView、Widget、系统分享和直接调用。撤权后不得返回原内容。用相同规则验收正式用户与审核账号。回归现有 Web、Android、TestFlight 使用路径。

## 备案与公开资料

[filing.json](filing.json) 仅登记可公开或可入库的运营信息。null 表示未核实。appIcp 使用 App 编号，appPolice 单列，不能沿用 SiteFooter.vue 的网站编号。region 与 backupDays 填实际存储地域、已验证的滚动保留天数。有不同备份策略时先分项补充，不得拿单一周期覆盖全部副本。禁止写入证件、账号凭据或证书文件。

建议申报底稿（提交前按最终开放功能补全）：

> ihomy 是供本人和受邀家庭成员使用的免费生活管理与协作应用，提供日程提醒、家庭任务、相册、生活记录、物品管理和菜谱等服务。

如实际提供聊天、公开内容、健康同步、图书影音、AI 或游戏，逐项如实补充服务内容并确认个人主体适用性。官网、App 和公安编号分别核对。

| 拟建公开入口（未上线） | 正文与验收要求 |
|---|---|
| /legal/privacy | 复用 privacy-agreement.json 的实际部署版本及 PrivacyAgreement.document()，显示主办者、联系方式、地域、留存、儿童规则、敏感处理和撤回办法。禁用占位文案 |
| /legal/terms | 对应同版用户协议章节，说明家庭授权、成员退出、共同资产、内容授权、举报与申诉 |
| /legal/third-parties | 按服务列出接收方、数据、目的、触发条件、地域、退出与政策链接，区分系统本地能力、SDK 和服务端转发 |
| /support | 联系邮箱、登录帮助、家庭切换、授权管理、举报和注销路径，注明不要发送密码、验证码或私人照片 |

以上应支持匿名直达、刷新、中英文及手机阅读。现有 /privacy 按身份跳转，保留兼容。后续可在公开配置中区分网站与 App 编号，登录页底部及关于页显著展示 App 编号并链接 [工信部](https://beian.miit.gov.cn/)。不要把资料模板直接发布。更新协议正文或地域、备份周期前，先回归老客户端重新同意流程。

## 维护者后台操作

**阿里云**

- 查询现有订单、主体、域名和接入资源。办理中先核对退回或待验证事项，已通过则核对编号与证书，不重复提交。
- 确认个人主体服务范围、实际存储地域、数据库与文件备份周期、异地副本及日志保留。按 [个人 App 指南](https://help.aliyun.com/zh/icp-filing/basic-icp-service/getting-started/quick-sta-rt-for-icp-filing-for-personal-app) 完成身份、短信及材料核验。
- 按 [特征信息指南](https://help.aliyun.com/zh/icp-filing/basic-icp-service/user-guide/fill-in-app-feature-information) 分平台核对。Android 另取正式 APK 签名资料。取得 App 编号后回填并跟进 App 公安联网备案。

**Apple Developer / App Store Connect**

- 核对三个标识符、共享组、主应用 HealthKit 和实际签名团队。下载当前发行使用的 Apple Distribution **公开 DER .cer** 到仓库外，无需新建或撤销证书。
- Windows 本机执行下方命令，核对主体、有效期、公钥和 SHA-1。仅作格式核对，不验证信任链或证明已用于发行。
- 查看 TestFlight 版本、构建号、是否仅限内部测试。核对简体中文名称与备案资料。待备案完成后填写大陆供应资料，公开页面上线后再填写网址。此阶段不提交审核。

```powershell
& ./scripts/ios-release/public-cert.ps1 -Certificate "$HOME/Downloads/distribution.cer"
```

**下一次有授权的 macOS 发行验收**

在原 verify-distribution.py 四个参数（导出目录、团队、版本、构建号）后追加第五个参数，即备案公开证书 SHA-1。程序核对三个目标的实际叶证书、描述文件证书集合和备案指纹，要求统一签名。省略第五参数保留旧行为。未修改自动上传流程，当前 upload=true 不会自动执行这项检查。正式上传前应先导出、检查，再上传同一产物。
