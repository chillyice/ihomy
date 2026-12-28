# 第八批 · 审核实例与账号生命周期

本地代码和演练，尚未部署。实际域名、云资源、Apple 审核账号、在线入口均未确认。继续使用 [第七批工作单](submission.md) 的验收矩阵。本批不改变家庭成员功能，不运行旧版 ihomy.store.enabled，不创建登录后门或按审核员隐藏功能。

## 选择与边界

- 使用独立运行实例，授权、功能和协议代码与正式版一致。审核身份不应存在于家庭生产库。仅换家庭 ID、清缓存或改 API 地址均不够。禁止复制生产数据、正式备份、自动化实例或游客家庭作为审核环境。
- test/automation/instance.py 管理开发自动化实例。第七批 rehearse.py 只创建临时 MySQL，is_fake 用户不能登录。二者都不承担正式审核，也不复用其中的身份。
- 普通实例继续签发不带审核批次的会话。审核实例对 ACCESS、REFRESH、WIDGET、WALLPAPER 和强制改密会话附加 reviewCycle，JwtUtils.parse 校验当前批次。相同数字账号、家庭号不能使会话跨实例生效。必须另配完全独立的签名材料和缓存，不能把批次号当密钥。
- 入口层必须先划分信任域，禁止重试或错误页代理至另一实例。HTTP、WS、文件、匿名页、前端静态资源、邮件和后台作业共享同一边界。任何放行仅代表可进入既有身份及业务授权检查。
- 审核批次控制整个隔离实例。名册用于核对初始三名成员，不是运行时用户白名单。新注册、邀请及其他授权仍按既有功能工作，必须只落在隔离资源。账号停用、注销仍使用原流程，不直接改用户表。

## 后端接入契约

下列名称是本批代码约定的容器内别名，不表示已购买或部署。独立网络内只解析到测试资源。确认部署架构后再配置，禁止将这些值写入生产基线。

| 项目 | 要求 |
| --- | --- |
| 启动 | 服务管理器强制唯一活动 profile 为 apple-review，ihomy.review.plan 为绝对路径，文件名 review.plan。挂载只读目录以支持原子替换。先核对启动参数和加载结果，切勿在缺失参数时启动普通实例 |
| MySQL | spring.datasource.url 精确为 jdbc:mysql://mysql-review:3306/ihomy_review。单独实例、业务账号及授权，sys_parameter 的 review.cycle 值与名册一致。不可直接导入带建库、授权及切库的生产初始化脚本 |
| Redis | spring.data.redis.host 为 redis-review，端口 6379。独立进程与权限，ihomy:review:cycle 为同一批次。不得复用生产 Redis 的其他逻辑库 |
| 文件 | file.upload-dir 为 /srv/ihomy-review/uploads。将其父目录作为独立卷，旁边 review.volume 文本只含批次 UUID。不可挂载正式 NAS、共享缓存或生产备份。上传目录不经 Nginx 静态直出 |
| 网关 | 独立 HTTPS，主机格式 review.<独立域名> 或 review-<短名>.<独立域名>。精确校验 SNI、Host，移除外部转发头并覆盖 X-Ihomy-Instance 为 apple-review，回源 Host 为小写审核主机，不附端口。仅网关可访问后端。普通实例网关拒绝审核域名和审核标签，不能误接再改写成普通请求 |
| 其他 | 隔离 DNS、出站策略、缓存、队列、游戏库、搜索、日志、监控、推送、邮件、对象存储、备份、定时任务、第三方 AI、健康及虚拟设备。只用获准的测试资源。拒绝访问正式网段、正式域名、生产凭证和不明确的重定向 |

ReviewPlan.Bootstrap 在 Bean 初始化前检查配置组合和名册。生产环境无对应配置时不读取名册。ReviewBoundary 过滤请求，错误入口返回 421，审核配置或资源核对失败返回 503 或启动失败。名册、数据库、Redis、文件标记任一不一致后当前进程关闭准入，不因依赖恢复自行放行。定时检查每次完成后等待 3 秒再检查，并尝试关闭登记中的聊天连接。依赖超时和在途请求可能延迟生效。紧急停用必须由网关断流、关闭长连接并停止后台任务和实例，不依赖定时器。没有外部隔离时，标记校验不能阻止其他组件在启动阶段访问错误资源。

## 生命周期

仅在仓库外新目录练习，下面主机名与编号全部虚构。工具无网络功能，不管理密码，不会创建或删除远程账号。每次只执行对应阶段的一条命令。

```powershell
$round = Join-Path $env:TEMP ("ihomy-review-" + [guid]::NewGuid().ToString())
python -B scripts/ios-release/review_cycle.py $round prepare --host review.example.invalid --family 71 --owner 711 --peer 712 --disposable 713
python -B scripts/ios-release/review_cycle.py $round activate
python -B scripts/ios-release/review_cycle.py $round pause
python -B scripts/ios-release/review_cycle.py $round resume --disposable 714
python -B scripts/ios-release/review_cycle.py $round retire
```

1. **PREPARED**。独立受控网络中先经正常用户初始化、邀请及协议确认准备 A 家长、B 成员和 D 注销专用成员。单一家庭、非假用户、无 OPS、无强制改密，邮箱和账号不得属于真实家庭。审核工单另用独立人员。目录仅授权管理者写入。记录仅含主机、批次与编号，绝不提交仓库。
2. **ACTIVE**。人工核对三处批次标记，使用已验证的回源配置，在网关关闭时启动服务。确认 A/B/D 能走正常登录和图形验证码，不依赖个人手机。不强制审核期间切换批次。验证双向隔离和断网恢复后才允许外部访问。
3. **PAUSED**。网关先断流，更新实际挂载目录中的名册，停止工作进程。仅在 Windows 改离线副本对服务器没有作用。服务异常后按暂停流程排障，禁止重启旧批次冒充恢复。
4. **恢复**。resume 产生新 UUID。D 完成注销时通过正规流程补建新成员，指定替换编号，保留 A/B。更新三处标记，清理审核实例旧设备绑定和缓存，重新启动并核对旧会话失效。D 已删除且未补建时，启动检查会拒绝旧名册。
5. **RETIRED**。原名册不能再次激活。按获准流程停用专用身份、撤销会话、清理授权及演示数据，按明确的保留规则处理日志和备份。后续批次另建目录。离线文件不是防回滚存储，禁止复用旧副本或旧快照。清单不替代服务端注销、备份清理及审计。

## Swift 与正式审核入口

主程序、Widget 和 Share 共用 IhomyEndpoint。缺失或错误配置不会选择正式域名。审核联调预留 top.ihomy.review 及子目标和 group.top.ihomy.review，仅为测试命名契约，未登记 Apple 标识，也未变更正式签名配置。请求重定向、聊天、网页跳转和文件解析增加审核域名检查。实际 Web 子资源、后台照片上传、缓存与系统扩展仍须隔离网络和真机验收。

**不可把独立测试包当作 Apple 送审包**。现有 top.ihomy.app 仍使用正式地址。必须另行确认同一正式构建如何让用户明确进入独立工作区。建议在输入账号前提供公开可见、可退出的工作区选择，限定经批准的环境，完整切分钥匙串、Cookie、WebKit、App Group、后台任务和消息订阅。不能根据审核 IP、秘密口令或账号偷偷切换，不能先将审核凭证发给生产再转发。确认前不新增此交互，不把本轮联调配置带入正式构建。Web 和 Android 同样必须先绑定目标实例，禁止异常重试到默认生产地址。

## 本地验证和上线前否决条件

- Python 运行 test_review_cycle.py 和 rehearse.py。真实临时表核对角色、OPS、批次切换和失效，不使用现有业务库。
- Java 运行 ReviewBoundaryTest、ReviewSessionTest 及登录、隐私、组件、WS 回归。模拟存储和 HTTP 过滤器不能代替实际网络验收。
- Xcode 执行 ReviewEndpointTests。对三目标安装、冷启动、跨域重定向、分享收件、组件缓存、退出再登录、后台上传、断线重连执行真机验收。
- 双向验收只用两套合成实例，复用相同数字 ID，检查错误入口、错误会话、文件直链、公开页、互发消息、禁用、注销、回执、快照恢复和任一依赖失效。用受控网络记录确认没有请求抵达另一实例。禁止用真实家庭试探。
- 任何未验证项保持 [evidence.json](evidence.json) 未确认。不得仅凭本地测试勾选 isolatedRouting、reviewAccounts、crossHouseholdTests 或 deviceWalkthrough。
