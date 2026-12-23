# AGENTS.md — ihomy 项目规则

本文件随会话加载，只保留开发约束、危险操作和查找入口。目标 ≤30 KB，CI 硬上限 45,000 字节。Codex 默认累计读取 32 KiB，新增分层指令时也要留出空间。ihomy 是家庭内容共享平台，前端 Vue 3 / Vite / Element Plus / PWA，后端 Spring Boot 4 / MyBatis-Plus / MySQL 8 / Redis。

## 任务 → 先读哪几个文件

| 任务 | 先查哪里，再改哪里 |
|---|---|
| 定位功能、了解现状 | 在 [代码地图](docs/代码地图.md) 搜模块名、路由、表或 Controller。用户能做什么查 [需求设计说明书](docs/需求设计说明书.md) §4，准入查 §2.2，规划查 §9。 |
| 增改接口 | 需求 §7 → Controller → Service → Mapper XML → `api/index.js`。请求模型与约束查 [接口明细](docs/接口明细.md)。 |
| 增改表 | 需求 §6 → `schema.sql` 与 `migrations.sql` → 实体 / Mapper XML → 备份模块。列、主键和索引查 [表结构明细](docs/表结构明细.md)。 |
| 页面、首页模块、工具 | `router/index.js` → `views/` → `utils/navModules.js` → i18n。首页模块还需登记 `sys_home_module`，工具登记 `tools/registry.js`、实现放 `utils/tools/`，再跑 `npm run tools:export`。 |
| UI 与排障 | 通用样式及各页面细则查 [UI 设计提示词](docs/UI设计提示词.md)，已知机制、排障与缓存失效矩阵查 [踩坑速查](docs/踩坑速查.md)。线上日志按 traceId 查 `GET /api/ops/logs/trace?tid=`。 |
| 查历史 | 近期看 `docs/daily/`，此前从 [归档索引](docs/归档索引.md) 按版本或文件查 [变更归档](docs/变更归档.md)。架构、部署和专题文档见 [文档导航](docs/README.md)。 |

先按模块名、路由、表名、类名或章节号定位相关小节，跨模块改动再扩展范围。下文的“需求”“UI”“踩坑”分别指上表中的三份文档。跨项目经验库 `../经验库/README.md` 仅作只读参考。

## Git、工作树与敏感数据

- 主工作目录 `C:\Users\chill\OneDrive\WorkStation\Projects\ihomy`。读写前核对路径并运行 `git status`。其他会话有未提交修改时，只编辑自己负责的段落；禁用 `git stash`，他人的 stash 只用 `git show` 读取。禁止并行跑 `npm run build` 争用模拟器资源与 dist。
- `git add` 逐文件指定，禁止 `git add .` 和 `git add -A`。仅人工指令或下文已授权的归档收尾允许本地 commit。提交前核对暂存差异，共享文件仅暂存本任务的改动块，不能隔离时保留现场。push（含 tag）须有用户指示。
- 生产密码、密钥、令牌只存服务器外挂配置，模板是 `backend/src/main/resources/external.yml.template`。本地凭证台账 `Linux部署指导.md`、开发账号指南 `docs/新人上手指南.md` 均由维护者本地保管。前端演示凭证只用 `frontend/.env.development.local`，禁用会进入生产包的 `.env.local`。
- 中文源码、SQL、配置和文档用能指定编码并保留行尾的工具处理。保留原编码、BOM 状态和换行格式（含 CRLF），修改后检查实际字节和差异范围。禁用 PowerShell 的 `Get-Content`、`Set-Content`、`WriteAllText` 处理中文文件，PowerShell 用于构建与 HTTP 冒烟。Git Bash 调 Windows 原生命令传 `MSYS_NO_PATHCONV=1`。写 MySQL 中文时用 UTF-8 无 BOM 的 SQL 文件，`docker cp` 后用 mysql 的 `--default-character-set=utf8mb4` 和 `source` 执行。工具链细节见踩坑 §1。

## 命名与配置

- Java 包 `com.ihomy`，主类 `IhomyApplication`，artifact/jar 名 `ihomy-backend`。npm 包名 `ihomy-frontend`，站点/PWA、数据库和业务账号名均为 `ihomy`。保留 `Family`、`family_id`、家庭角色等业务命名。
- 容器名 `ihomy-{mysql,redis,backend,nginx}`，Windows 服务 `IhomyBackend`、`IhomyNginx`，JWT 密钥前缀 `ihomy-secret-key...`。
- `application.yml` 是生产基线，`ExternalConfigLoader` 启动早期按 `IHOMY_CONFIG_PATH` 加载覆盖。改配置前先核对实际路径。DB/Redis 密码由外挂注入，需在业务库保存的凭证经 `AesUtil` 加密。

## 版本号规则

根目录 `VERSION` 是唯一来源，前端用 `__APP_VERSION__`，后端用 `common/AppVersion`。可交付迭代次位 +1，`V<主>.<次>` 次位不补零，`.99` 后主位 +1、次位归零；允许结构性里程碑提前进位。`V1.0–V9.110` 冻结。收尾提交打同名 annotated tag（日期加一句摘要），随发布推送。纯文档维护不升版；npm/Maven 的包版本独立。

## 数据库与后端

- 本库 **136 张表**，`sys_` 36、`report_` 5、`family_` 52、`content_` 22、`game_` 21。独立 `games` 库不计入。新游戏表按 `game_<code>_<module>_<entity>` 命名。
- 全量初始化使用 root，运行时用只有 DML 权限的业务账号（`localhost` 与 `%`）。生产必须替换开发密码，改密顺序见踩坑 §2.7。结构变更同时更新全量 `schema.sql` 与**幂等**的 `migrations.sql`，并在空临时库实测全量导入。**优先用独立 MySQL 实例。复用同实例时，从导入副本剥离建库、选库、建账号与授权段，检查剩余 SQL 的目标库后再导入。**见踩坑 §7.4。
- 状态/类型用大写英文枚举，字典 `sys_dict_item`、后端 `DictConst`、前端 `utils/dict.js` 同步。新增依赖登记 `sys_oss_component`；升级须 latest 严格高于 current，忽略预发布，Maven 读 repo1 元数据，MySQL 服务与 Connector/J 跟 8.4 LTS（需求 §4.6.10）。
- 列表 `WHERE + ORDER BY` 对应同一复合索引，等值在前，范围/排序在后，软删条件入索引，混向按需 `DESC`。新增表/查询先 `EXPLAIN`。`ORDER BY RAND()` 限 ≤1000 行并加 `ponytail:` 注释。见踩坑 §8。
- Controller 负责参数校验与 `Result`，表单约束对应列宽并用 `@Valid`；Service 单实现；Mapper 继承 `BaseMapper` 或声明自定义方法，SQL 放 XML，参数显式 `@Param`。异常经 `BizException` / `GlobalExceptionHandler`，响应 `{code,message,data}`，成功码为 0。
- 写操作加 `@OperationLog`（高频端点例外）。模块大写，描述用用户语言。HTTP、WS、异步日志贯穿 traceId；第三方调用经 `ThirdPartyHttp`，异常带堆栈，新敏感字段加入 `AccessLogFilter.SENSITIVE_JSON`。禁 `System.out.println` / `printStackTrace`。详见 `docs/设计想法/日志/`。
- 软删用 `@TableLogic`，物理删、查已删、恢复走 XML。避免列表逐条查询，批量取数后 Map 回填。计数原子增量，置空显式 `.set(col, null)`。家庭数据按归属隔离，跨家庭越权编辑/删除返回 NOT_FOUND。
- 缓存键 `ihomy:{domain}:{id}`，写入时按踩坑 §9 失效。稳定配置可用内存缓存（预热、双检、按家庭分桶），不引 Caffeine；直接改 DB 后需 evict 或重启。上传用 `MultipartFile.transferTo` 流式落盘，禁 `file.getBytes()` 全量入堆。

## 认证、可见性与文件

- 家庭角色 OWNER/MEMBER/CHILD/GUEST 按家庭绑定；OPS 只认 `family_id IS NULL` 的系统角色。前端用 `isOps` / `isPureOps` 判断运维身份，禁止用 `hasPerm('ops:view')` 替代。进入运维页的前端守卫允许 OWNER 或 OPS，API 仍受 `OpsAccessFilter` 及各方法权限约束。
- `@RequirePermission` 只写在方法上，同时登记 `sys_auth` 和相应 `sys_role_auth` 种子。OWNER 的权限码豁免不替代服务层的归属校验。账本档位、健康本人独占等专门判据见需求 §2.2。
- access 2h、refresh 7d，普通 refresh 使用即轮换拉黑，60s 宽限返回同一份；`WALLPAPER` 独立且不轮换。请求前用 `jwt.isTokenExpired` 预检，有效 refresh 先续期，`/auth/*` 跳过防递归。鉴权入口返回真实 HTTP 401，前端统一 `redirectToLogin()`。登录/注册/验证码限流，强制改密令牌只放行改密与登出，CORS 用白名单。
- 四档顺序 `PUBLIC → CIRCLE → FAMILY → PRIVATE`，保险箱与智能家居只有 PRIVATE/FAMILY。内容准入走 `ContentAccessService`；圈分享在写入时展开到 `content_audience`，按来源圈收回。接收方只读；保险箱、账本、PRIVATE 不进圈。相册按相册可见性判断。游客首页取公开演示家庭；纪念日写入要失效首页缓存。
- 文件根 `file.upload-dir`，DB 存 `/files/…`。Nginx 必须反代受保护的文件路径，按 `SecurityConfig` 和 `FileAccessService` 放行。公开安装包目录为 `kada`、`bit_pouch`、`app`；其余游客按 URL 反查，新文件字段同步 `FileAccessMapper.xml`，保险箱不放行。保留 nosniff / CSP。
- 照片、相册、视频、图书删除先进回收站；恢复、彻底删除与七天清理见需求 §4.18。保持 `FileService` 存储方式，接 NAS 优先 NFS 挂载。新增表必须登记 `BackupModule`。备份包放 uploads 的同级目录，家庭包保留原始 ID，按项目操作规则只恢复到全新空实例。步骤见 [数据备份与迁移](docs/数据备份与迁移.md)。

## 前端规范

- API 按模块由 `api/index.js` 导出，共用 `api/request.js`，拦截器已解包。独立请求用 `Promise.all`。路由懒加载；独立产品页用 `meta.standalone`，离开回到站内须补 `appStore.init()`。
- 可见文本走 `$t`，中英对齐，en 经 `ensureLocale` 懒加载，转义 vue-i18n 特殊字符。可点击非按钮用 `v-a11y-click`，图片有 alt。富文本必须经 `utils/markdown.js` 的 `renderMarkdown()` 消毒后才进 `v-html`，`marked` 只许由该模块导入。
- 页面根 `.page` 不覆写宽度/边距，页内标题用 `.section-label`，工具栏用 `page-toolbar card`，单槽操作包 `.tb-right`。多选用 `.pick-badge`。表格操作列用图标按钮，行底色必须实色；横向滚动条不占布局，参照 `horizontalWheel.js`。
- EP 和全局样式集中 `styles/main.css`，浅深色分别校验；主题外壳专属规则必须限定宿主（如 `html.theme-warm :where(.gc-main) .page`），不增优先级；手机端 `.page` 留白与分页/工具栏换行见 UI §52；不声明 serif。只用 `--z-*` 层级、统一遮罩变量，新弹窗声明宽度或 `dialog-sm/md/lg/xl`。光影在弹窗之上。按钮见 UI §18a，表格见 UI §18e，层级见 UI §29。
- 入场用 GSAP，持续动画优先 CSS，以 transform 为主；长开页避开毛玻璃，禁 rAF 每帧写 ref。computed 保持纯函数，不读随机数/当前时间。复用 `utils/` 与 composables，拖拽用 `useDragResize`，真拖动才捕获指针；横滑避开输入、弹窗和横滚区。
- 位图装饰放 `src/assets/` 并 ESM 导入，宽度通常 ≤渲染 2 倍。public 子目录不得与路由同名，不得重复托管 npm 已打包的资源。Rolldown 的 `includeDependenciesRecursively:false` 配合 `strictExecutionOrder:true`，首屏外的重型库、样式或字体延迟加载。

## 按功能查实现边界

| 改动领域 | 必须复用的入口与边界 | 细节 |
|---|---|---|
| 首页、导航、开关 | `sys_home_module` 管组内排序，移动入口统一 `navModules.js`。布局按账号同步，游客仅本机；`featureGates.js` 只管该设备的显示与路由，设置与运维不可关。 | 需求 §4.6.3、§4.6.14、§4.7.7 |
| 日程 | 前端 `scheduleType.classify` 决定五类，周期统一 `RepeatSchedule.dueToday`，纪念日用 `AnniversaryDate`。计划提醒时间只存 `family_reminder`，由 `FamilyPlanService` 事务维护。聚合加 `ScheduleSourceProvider`，农历取 `/public/calendar`；分享提醒只读且不进原生闹钟。 | 需求 §4.5.1–§4.5.3，踩坑 §3.39–§3.45 |
| 记账、贷款 | 账本用 `BookPermissionService`（无行 WRITE，OWNER 恒 MANAGE）。余额读取时算，账户 chip 仅筛选本月明细。周期推算 `BookRecurringSchedule`，生成按条件抢占；月供用 `utils/loan.js`，换还款账户用 ACCOUNT_CHANGE，期中调息按天分段。 | 需求 §4.5.5、§4.12.4，踩坑 §8.5–§8.10 |
| 健康与家庭协作 | 健康数据只读本人，分享由本人生成 7 天冻结快照，敏感项须本次同意。物品房屋的跨家庭协作按显式授权，区别于普通只读内容分享。 | 需求 §4.20、§4.8 |
| 光影、天气、早安、屏保 | 天文由 `SolarUtil` 计算，位置用 `Ips.realIp` / `IpGeoService`，禁止另接 ip-api。页面与光影测试共用日表及时隙；手机光影限 DEV/test/staging。新桌沿物件按规范登记。早安用 `morning.js`；屏保共用本机偏好。 | 需求 §4.7、§4.11.6，[桌沿物件接入规范](docs/桌沿物件接入规范.md)，UI §38、§40、§44–45 |
| 聊天、游戏房间 | WS 由 `stores/chat.js` 单持有；同家庭或同圈可私聊。房主裁判，访客退出走 leave、房主走 end；房间局不领单机奖励。四种牌局用 `useCardRoomPlay.js`，手牌点对点发本人，公开状态只含张数与出牌区。 | 需求 §4.4.4、§4.13.2，踩坑 §11、§13 |
| 模拟器、小游戏、成就 | 新机种同步 `GameSystem`、`emulatorSystems.js`、`copy-emulatorjs.mjs`。存档按成员隔离，载入 ROM 前预置，退出先暂停并停止主循环再拆 DOM。舞台布局用 `GameShell.vue` / `useGameView.js`。成就用 `AchievementCatalog`，只落已解锁，成就分只换等级。 | 需求 §4.13.2、§4.5.11，踩坑 §3.48、§3.52、§14，UI §43 |
| 瓦舍炊烟（小院慢生活） | `/games/homestead` 的存档、离线结算、掉落和战斗均由服务端裁决。客户端只插值展示并定时对账，数值以 `resources/content/homestead/` 和后端引擎为准。设计与内容事实源在同级独立仓 `homestead`（与 `home_garden_moments` 平级）；内容只改独立仓后 独立仓 `homestead` 的 `sync-content.mjs` 并 `--check`，区域采集由 production-v2 接管（`zones.processing` 有意为空）。 | 需求 §4.13.2，踩坑 §15–16，UI §49、§52 |
| 家圃时光 | 后端 `com.ihomy.garden`，Mapper 显式写 `games.garden_*`，DDL 在独立仓 `home_garden_moments`。入口在自家首页，须为 DEV 或非原生回环地址；`gardenPreview=1` 仅替代其中的登录条件。 | 需求 §4.21，踩坑 §16.6，UI §50 |
| 独立产品、工具、运维 | `/kada`、`/bit-pouch`、`/wallpaper` 自管外壳；工具元数据取注册表。产品下载经 `/public/product/download` 计数再跳转。运维分页明细复用 `OpsService` 目录。 | 需求 §4.6.4、§4.12、§4.14–§4.15 |

## 验证基线与部署

- 日常在仓库根执行 `node scripts/related-tests.mjs --run`。工作区有其他任务时，显式传入本次改动的仓库相对路径。零匹配、删除或重命名时补查调用方或按用例号验证，记录实际范围。全量回归限 CI、发布前或明确要求。前端改动文件须经 Prettier 并过检查。命令和用例入口在 [测试指南](test/README.md)。
- 参考基线按原测量版本使用：V19.0 前端 Vitest 全量 2776 例全过；V14.64 前端 Vitest 1726 例 / 162 文件，lint 零警告；V14.4 首屏初始 JS 静态 import 闭包 43 chunk / 1481.00 KiB。字节体积用文件大小，测试结论以本次运行输出为准。
- 本机 JDK 21，Node 24 LTS（最低 22.12）。`mvnw.cmd` 必须在 backend 目录运行。OneDrive 的 target 被锁先用 `scripts/clean-build-target.ps1`，按 PID 处理目标 Java 进程，禁止 `taskkill /IM java.exe`。后端单实例，日常前端用 `npm run dev`。健康检查 `/api/public/health`，运维细节 `/api/ops/health`。
- Linux 2 GB 的生产部署用 `scripts/deploy.ps1` 上传本机构建的 jar/dist。服务端仅留产物、外挂配置、uploads、备份、日志、VERSION 与运维脚本。后端用独立 ihomy 用户和小堆，MySQL 本机，Redis 容器仅绑回环、强密码、镜像固定 tag；改密见踩坑 §7.7，版本见 §7.17。
- SSH 端口 19068（`ssh -p`、`scp -P`），证书用 acme.sh。重装核对 nginx 的 mjs、gzip、缓存排除 API/文件与媒体 HTTPS。网页更新后冒烟清 SW 和缓存；APK 需单独经 `scripts/release-app.ps1` 构建，`app:sync` 后重新构建 web dist；iOS 走 App Store。发布、备份、恢复细则见 [Linux 部署指导](docs/部署指导-Linux.md)。

## 归档收尾

每个开发任务完成并验证后，按维护者本机 `.agents/skills/archive/SKILL.md` 轻量收尾。追加当日 `docs/daily/`、更新代码地图并按既有授权自动提交本任务改动到本地。只读审查、方案讨论、未完成工作不触发收尾。用户要求暂不提交时不提交。

明确要求全量归档时，按功能就地更新需求 §4/§6/§7/§9，决策及实际执行的 SQL 进变更归档（敏感值脱敏），机制进踩坑，视觉规则进 UI；核完的每日材料移到 `docs/daily/archived/`。进行中的工作留在各自会话。

代码地图用 `bash scripts/gen-code-map.sh`，归档索引用 `bash scripts/doc-index.sh`，字段和接口明细用 `scripts/docs-gen/build_markdown_detail.py` 生成。接口变更须传入同一版本后端导出的 `--apidocs <JSON文件>`。不要手改生成物。收尾运行 `bash scripts/doc-drift-check.sh`，已包含地图和索引校验。排查失败项或改动生成器时再单独运行对应的 `--check`。
