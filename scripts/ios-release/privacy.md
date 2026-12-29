# 公共合规中心与 App Store 隐私核对

## 发布次序

1. 三端原有注册、重新确认和注销回执继续使用同一份协议。综合版使用 privacy-agreement.json 的 standard，旧独立 Capacitor 实例使用 dedicated。不要把专用实例的正文或历史插件清单作为 Swift 申报依据。不要打开 ihomy.store.enabled。当前没有修改已签署正文。
2. Web 先发布四个匿名地址，实际部署后再将新原生客户端交付给用户。/legal/privacy、/legal/terms 共用 GET /api/public/store/policy 的 agreement，按语言拆分章节。/legal/third-parties 和 /support 是公开说明，接口不可用时仍可阅读。旧 /privacy 深链继续处理登录弹层和设置。查看公开页不会写入同意记录。
3. 后端外挂可选字段 ihomy.store.app-icp、ihomy.store.app-police 对应响应的 appIcp、appPolice。未填或格式不合格不输出。网站号码仅供网站使用。核准后核对实际编号格式，特别是公安编号及查询地址。当前入口为公共页页脚、iOS 和 Android 登录隐私面板。正式上架前还需验收显著展示位置。
4. 实际存储和备份沿用 ihomy.store.region、ihomy.store.backup-days。未确认时保持原配置，不填推测值。修改它们或正文将改变 PrivacyAgreement 的同意摘要，需先验证三端老版本、切家、WS、文件和后台刷新再安排发布。备案展示信息不参与摘要。
5. 用未登录浏览器直达、刷新各页，核对中英文、受限账号、细字体和大字体、断网重试、深浅色、邮件链接、移动端浏览器返回。核对正式域名、外部访问、缓存和 TLS 后再回填 filing.json。不要将本机地址填入商店。

## 家庭 AI 数据授权

查看[逐用途授权与撤回](ai-consent.md)。客户端从“账号与家庭安全”管理家庭自配模型的个人决定。问答与敏感上下文分别处理。健康摘要、账本、照片、录音、历史记录、备用模型与自动任务都要按实际上线配置核对。不得根据模型协议名填写第三方主体，也不能将新接口的本地测试当作用户已授权的证据。

## 隐私标签工作表

下表是核对起点。按最终发行包中能到达的原生业务、扩展和网页确认是否离开设备、是否持久保存、是否与账号关联和具体用途。仅设备本地处理不自动计入收集。未经核实不可填“未收集数据”，也不据此认定存在广告追踪。

| Apple 类别候选 | 数据和核查入口 | 用途及关联判断 |
|---|---|---|
| 联系信息、标识符 | RegisterDTO、AuthService、成员昵称和邮箱 | 注册、找回、家庭身份，关联账号 |
| 用户内容、照片或视频 | 相册、照片备份、相册分享、Share Extension、文件、日记 | 家庭存储与协作，上传后关联账号，区分本机分享收件和真正上传 |
| 电子邮件或短信类消息、音频 | ChatStore、ChatComposerView 网页通话、厨房语音和 BaiduAsrClient | 通信、语音操作，分别核对消息、录音、通话元数据和瞬时处理 |
| 健康与健身 | AppleHealthSyncCard、IhomyHealthReader、HealthPrivacyService | 本人同步与主动分享，核实单独同意、撤回、快照和删除 |
| 其他财务信息 | Book、Loan、家庭账本 | 手工记录与计算，按实际上传及账号绑定核对 |
| 粗略及精确位置 | IP 推断、天气坐标、图片元数据 | 核查精度、留存、关联和对外发送。未调用定位权限不能排除位置数据 |
| 敏感信息、其他用户内容 | 家庭树、监护、保险箱、网盘、AI 输入附件 | 分别确认实际字段、加密边界、服务商与删除方式，不将系统认证结果当作面部模板 |
| 搜索、使用数据、诊断、设备 ID | 搜索、阅读进度、统计、访问日志、推送 | 对照服务端实际留存和用途。仅保存在本机的推送标识不等于已上传 |

## 三目标静态核查

- 主应用 UserDefaults 用于本机设置和 App Group 快照，CA92.1 与 1C8F.1。KitchenRecipeSpeech 使用 systemUptime 度量指令间隔，35F9.1。FileToolView 对用户选取文件读取大小，3B52.1。
- Widget 通过 IhomyPrefs 访问共享偏好，1C8F.1。保留现有本机默认域回退说明。
- ShareViewController 将内容复制到共享收件目录后读取文件大小，C617.1。第三批起通过 App Group 偏好核对收件家庭与账号，1C8F.1。未登录收件仅可由首次登录认领，已绑定的收件不得跨家庭继承。
- 以上只覆盖已定位的访问理由。现有清单中的收集类型数组和追踪声明仍需按最终服务核对。用 Xcode 对归档生成隐私报告，核对三个目标的权限、嵌入依赖、SDK 签名、真实出站和服务商名单。确认第三方实际主体、政策网址、接收字段、地区和留存期后再发布。动态配置模型及网盘不能只看客户端依赖。
- 参考 [Apple API 理由](https://developer.apple.com/documentation/bundleresources/app-privacy-configuration/nsprivacyaccessedapitypes/nsprivacyaccessedapitypereasons) 和 [App 隐私标签](https://developer.apple.com/app-store/app-privacy-details/)。
