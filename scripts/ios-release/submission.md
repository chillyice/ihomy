# 第七批 · ihomy 中国大陆 App Store 送审工作单

2026-12-28，基线 641287c 及本地 Swift 工作树。商店名拟用 ihomy，首发拟免费，个人开发者。仓库版本由 VERSION 读取，不能代替 App Store Connect 中的版本、构建号或签名证据。此工作单不含可登录身份。当前尚未证明线上隔离，不可直接提交。

## Windows 本地复核

在仓库根执行。只用 Python 标准库，数据演练另需 Windows MySQL 8 的 mysqld 和同目录 mysql。

```powershell
python -B -m unittest discover -s scripts/ios-release -p test_submission.py
python -B scripts/ios-release/rehearse.py
python -B scripts/ios-release/submission.py
python -B scripts/ios-release/submission.py --strict
```

- [listing.json](listing.json) 存放可逐字段复制的简体中文商店文案、英文审核备注草稿及拍摄顺序。备注中方括号是编辑指令，最终替换为经验证的非敏感说明。凭证仅在 Apple 后台填写，绝不回填仓库。文案更新后再跑校验。
- [submission.py](submission.py) 复用第一、四批 check.py 与 review.py。同时校验 Swift 登录、资料、注销、举报与通话入口、设备族及图标文件头。普通模式列待办，文案错误返回 1。严格模式在仍有待办时返回 2。单独运行原脚本查看差异。不得为消除告警放宽原始清单。本次看到在途 KitchenMealsView 的 /kitchen/meal 和 AiWorkspaceView 的 /ai/workspace/threads/，合并前核对入口、授权、数据接收方及审核可达性。
- [evidence.json](evidence.json) 仅作本地复核记录。null 未确认，false 未通过，true 代表人工已核对。版本变更清空所有结论，同版本换构建或服务器配置也须重新核对。版本和构建号、时间、执行人、脱敏截图及结论另存受控台账。工具不验证证明材料真实性。
- [filing.json](filing.json) 保持唯一备案和运营信息核对表。缺项是项目待确认事项，不代表 Apple 对所有 App 均强制要求公安编号等字段。未适用项目应先取得依据再修订检查，不填伪值。

## 演示数据与隔离

[rehearse.py](rehearse.py) 每次新建临时实例，仅随机命名的本机共享内存，无 TCP 或 MySQL X 网络监听。仅从 schema.sql 抽取十张表的建表语句，不执行初始账号或业务种子，不读取现有业务库。复用 StoreCaseMapper.xml 的 members 和 hiddenSenders。插入错误家庭关联验证检查能报错，恢复后核对群聊隐藏和撤销。结束关闭该实例并清理临时目录。虚构账户均禁止登录，照片仅建相册，不生成图片或导入个人文件。该测试只验证数据关系与查询，不能替代登录、API、文件、WebSocket 和真机隔离测试。

| 身份 | 可以做什么 | 必须拒绝 |
| --- | --- | --- |
| A 小禾，晴窗小家 OWNER | 编辑家庭计划、分配任务、查看共享内容 | OPS、另一家庭、他人本人独享数据 |
| B 小满，同家庭 MEMBER | 接任务、发布博客、聊天、测试通信保护 | 管理员权限、未授权的账本、私人资料 |
| C 隔离样本，另一家庭 OWNER | 仅测试人员使用，核查反向隔离 | 访问 A/B 的家庭内容、管理 A/B、接收 A/B 通知 |
| D 注销专用普通成员 | 正式演练时另建，用于申请、撤回、回执和删除 | 作为唯一家长、影响主审核账号继续登录 |
| 独立审核人 | 仅隔离实例后台处理工单，不给 Apple 运维权限 | 兼任工单当事人、获得真实用户数据 |

### 在线演示环境的开通条件

1. 不使用游客家庭或个人家庭。AuthService.java 的 getIsFake 分支拒绝假用户登录。线上通过正常注册、邀请及授权流程创建专用、可持续登录的 A/B/D，独立邮箱，默认家庭唯一。C 仅在隔离测试阶段存在，交付前清理。成员不加入真实亲友圈，不复用真实头像、备份、邀请码或分享链接。A/B 正常通过当前协议和安全守护，不预写同意或伪造年龄。
2. 建议采用同一正式版本、同一套权限和功能的独立数据实例。独立数据库与业务账号、Redis、文件根及对象存储权限、队列、会话签发与验证、备份、搜索、日志、邮件接收端、推送设备、AI 与设备连接。网络和权限双向拒绝访问正式数据。不得复制生产库再脱敏。不得使用真实门锁、家庭 NAS 或真实健康资料。需要外部服务时提供合法可用的测试资源和可复现说明。
3. **待实现并联调**。AppConfig.swift 默认 https://ihomy.top/api，APIClient.usesSiteOrigin 与 ChatStore 的连接判断意味着只改 HTTP 基址不能覆盖 WS。建议保留正式域名，使用可审计的服务端租户路由，根据服务端确认的专用身份将其绑定到隔离实例。覆盖登录前验证码和找回、刷新、切换家庭、登出、WebView、WS、文件、公开分享、后台作业、推送、小组件及分享扩展。不可依赖客户端传入的家庭号、审核 IP 或隐藏开关。路由或依赖不明时拒绝请求，不回退生产。两边保持相同功能，不对审核员隐藏真实入口。未完成前不提供任何现有家庭账号。
4. 在线按演练脚本创建「晴窗小家」，A 创建两天后的「周末公园野餐」，任务「准备野餐垫」交 B。B 发布「薄荷发芽了」并向家庭群发「我来准备野餐垫。」A 建「窗台花园」，B 上传两张自有、无人物、无定位元数据的植物照。另准备有权使用的菜谱、虚构账本及收支。正式审核备注以现场复现为准。主账号不强制改密，审核期间不自动重置、过期或依赖本人转发验证码。
5. 每次提审前在全新设备完整走通。提交期间保持在线，监控可用性，支持联系人能及时响应。未结束前不清理、不轮换。审核及复审结束后按既定数据政策撤销会话、关闭测试连接、清理本次授权的演示数据。后续提审重新验证。

### 隔离验收矩阵

全程只用隔离环境的合成数据，绝不对真实家庭发起试探。

| 测试 | 预期结果 |
| --- | --- |
| A/B 登录、验证码刷新、重新登录、切家庭、邀请 | 只有预期家庭，可做正常协作。跨实例邀请或身份无效 |
| A 与 C 双向查看首页、搜索、推荐、日程、博客、账本、相册和回收站 | 私有与家庭范围无交叉，跨家庭编辑删除被拒，公开页面无真实内容 |
| 分享链接、缩略图、原图、下载、备份、失效链接、网页内跳转 | 各自按权限解析，撤销后不可读，隔离服务断开时不回源正式环境 |
| B 发群聊、私聊、来电，A 举报、拒收、拒接、隐藏再恢复 | 仅本人偏好生效，不自动处罚，历史可恢复。C 无实时消息、未读或推送 |
| D 申请注销、撤回，再由独立人员验证完成路径 | 有回执和明确清理结果，A/B 不被登出。导出包无 C 或其他人私密数据 |
| A 退出后登录 C，重启、断网、锁屏、恢复、后台上传 | 无前一账号的缓存、草稿、附件、分享收件、组件或实时活动残留 |
| 相机、照片、健康、麦克风拒绝及撤回，第三方 AI 提交前取消 | 基础功能可用，未授权时无对应读取和外发。仅使用隔离测试设备 |
| 停止隔离依赖、检查测试网络和出站记录 | 不连接真实家庭存储或通知目标，无生产降级路径 |

任一越界即暂停提审，保留脱敏复现步骤，修复后复测。不得通过隐藏页面或单独放宽审核权限解决。

## App Store Connect 填写顺序

1. **应用信息**。使用既有 top.ihomy.app 记录，中文名称须与获批备案信息一致。候选主分类「生活」，次分类「效率」，按最终主要用途确认。不要为规避游戏或其他许可选类。核对 Apple 个人账户对外显示名称、联系信息、版权归属和年份。免费、中国大陆、手动发布为建议，均未设置。
2. **产品页**。使用 listing.json。名称和副标题各不超过 30 字符，推广文本 170，描述 4000。关键词以英文逗号分隔，UTF-8 合计不超过 100 字节，不再追加。审核备注另限 4000 字节，加入账号信息后后台再次核对。隐私与支持候选为 https://ihomy.top/legal/privacy 和 https://ihomy.top/support 。先在外网无登录验证 HTTPS、正文、联系途径及移动端可读性，再填已核实网址。第三方清单 /legal/third-parties，协议 /legal/terms。
3. **年龄分级**。逐项如实答题。当前含家庭发布内容、聊天和通信，分别评估 UGC 与消息聊天。按能否任意访问外站判断开放网络访问。清点模拟器、游戏题材、竞赛、抽奖、模拟赌博、健康主题、音视频及 AI 输出的真实可访问范围和频度。安全守护不直接等于年龄验证或完整家长控制。无证据不勾儿童类别，不预填具体年龄或假定家庭工具为最低评级。核对系统生成的地区分级。
4. **隐私**。沿用 [privacy.md](privacy.md) 数据类型清单。新增审核工单中的内容编号、原因、双方标识与通信偏好关联账号，按实际留存核对用户内容、标识符、产品交互及 App 功能用途。聊天和照片上传本身仍单独核实。逐一比对 Xcode 隐私报告、后端日志、Web 模块和第三方 SDK。确认实际存储地区、留存、备份清理、关联用户及跟踪判断。提交个人数据给第三方 AI 前说明接收方并取得明确许可。
5. **出口合规**。Resources/Info.plist 当前 ITSAppUsesNonExemptEncryption 为 false。源码有 CryptoKit SHA256 使用，需核查保险箱、网页脚本、内置依赖、网络及最终归档。仅限 Apple 操作系统加密时 Apple 表中无需文档，不能仅凭当前布尔值推定整包结论。按实际问卷决定是否补件和更新声明。
6. **大陆供应**。核对有效 App ICP、主体、名称与 App 信息。游戏、出版、音视频、AI、健康等按 [review.md](review.md) 保留待决策项。免费不代表豁免。个人主体是否适合当前敏感信息服务、内容过滤与及时处理能力、未成年人保护及第三方授权仍需核实。不得把增加举报入口等同于审核通过。
7. **审核信息**。填写可接通的姓名、区号电话、邮箱。勾选需登录，主账号仅写 Sign-In Information。其他所需账号写 Apple 私有 Notes。不得把资料放进截图、公开支持页或源代码。说明真实可用功能、通话网页入口、健康授权、硬件与联网依赖、邀请与删除步骤。需扫码或测试流时附合法测试材料。未落实在线账号前不要提交。因法律或安全义务无法提供账号时，改用内置完整演示模式要先获 Apple 同意。
8. **候选构建**。检查现有 TestFlight 构建是否包含全部改动、可供正式分发、版本匹配且已处理。仅内部测试构建不能替代正式候选。新上传按 Apple 当前要求使用 Xcode 26 或更高与 iOS/iPadOS 26 或更高 SDK。用 .github/workflows/ios-native-testflight.yml 对应的 Swift Release 流程，不使用旧 Capacitor IPA。合并确认后集中做一次候选归档，核验签名、扩展、图标、隐私报告、iPhone/iPad 真机与截图。同一合格构建可在版本页选择，无需仅为送审重编。选择构建、检查加密问题、添加以供审核、复核草稿，再提交审核。批准后按手动发布计划决定上线时间。

## 截图拍摄单

依据 project.yml 的设备族 1,2。建议用同一候选包，iPhone 6.9 英寸竖屏 1320×2868，iPad 13 英寸横屏 2752×2064。每套按 listing.json 顺序拍摄六张，每个尺寸 Apple 允许 1 至 10 张。iPad 原生横屏实际操作，不能放大手机图。使用合成内容，检查状态栏、通知、位置、二维码、设备名、联系人及后台缩略图。第一张展示有计划的日程，第二张展示任务分工，第三张展示已上传的植物照片。后续博客、厨房、账本以实机可用为准。封面、照片及食谱须有权使用，不伪造界面，不使用真实家人资料。

本项目采集约定为 8 位 RGB PNG，无透明通道。放在仓库外受控目录，按 iphone-01.png 至 iphone-06.png、ipad-01.png 至 ipad-06.png 命名。运行 `python -B scripts/ios-release/submission.py --strict --captures "实际截图目录"`。仅检查指定文件的 PNG 头、尺寸和 IHDR 校验值，不校验完整解码、真实性或隐私，人工逐张确认。源码 AppIcon-512@2x.png 已核对为 1024×1024、8 位 RGB。另检查归档内 1024×1024 主图和资产目录，核对实际显示。

## Apple 官方资料

- [审核指南](https://developer.apple.com/app-store/review/guidelines/) 1.2、2.1、2.3、5.1，涵盖审核访问、真实截图、合成资料、用户内容与隐私。
- [应用信息](https://developer.apple.com/help/app-store-connect/reference/app-information/app-information/) · [版本字段和审核登录](https://developer.apple.com/help/app-store-connect/reference/app-information/platform-version-information/) · [截图规格](https://developer.apple.com/help/app-store-connect/reference/app-information/screenshot-specifications/)
- [年龄分级](https://developer.apple.com/help/app-store-connect/reference/app-information/age-ratings-values-and-definitions/) · [隐私标签](https://developer.apple.com/app-store/app-privacy-details/) · [出口加密材料](https://developer.apple.com/help/app-store-connect/reference/app-information/export-compliance-documentation-for-encryption/)
- [大陆合规信息](https://developer.apple.com/help/app-store-connect/reference/app-information/app-and-compliance-information/) · [SDK 要求](https://developer.apple.com/support/upcoming-requirements/requirement-20260428a/) · [选择构建](https://developer.apple.com/help/app-store-connect/manage-builds/choose-a-build-to-submit/) · [提交审核](https://developer.apple.com/help/app-store-connect/manage-submissions-to-app-review/submit-an-app/)
