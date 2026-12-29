# ihomy 测试资产目录

> 本目录聚合 ihomy 项目**全部测试相关资产**:测试用例、接口自动化脚本、UI 自动化脚本与截图证据、测试报告、测试结果/执行记录。分类清晰、按域归档,是测试、验收、回归的单一入口。
>
> 由原分散位置迁入:全站用例原在 `docs/功能测试用例.md`,脑图 GUI 截图原在 `test/gui-test-screenshots/`(迁移见根目录 `docs/变更归档.md` 与本文档「维护规矩」)。

## 目录结构

```
test/
├── README.md                # 本文件:测试资产总览、导航、约定
├── cases/                   # ① 测试用例(唯一权威版)
│   └── 功能测试用例.md       #   全站功能用例（含 §23 厨房语音跟做，数量见附录 A）+ 执行记录 + 风险清单 + 附录统计
├── automation/              # ② 接口自动化脚本(API)
│   ├── README.md            #   运行方式、依赖、约定
│   └── smoke_login.py       #   登录冒烟脚本(标准库,可本地/CI 重复执行)
├── ui-automation/           # ③ UI 自动化(黑盒 GUI + 截图证据)
│   ├── README.md            #   GUI 自动化方法、截图证据规范
│   └── gui-test-screenshots/ #  脑图 GUI 自验证截图证据(23 张,MM-101~133)
├── reports/                 # ④ 测试报告(归档)
│   ├── README.md            #   报告模板 + 归档命名规范
│   └── 2026-10-05_V10.18_回归_测试报告.md   #   首份归档报告(见 §9.2 D 测试证据条)
└── results/                 # ⑤ 测试结果 / 执行记录 / 缺陷跟踪
    ├── README.md            #   结果归档规范 + 缺陷跟踪约定
    └── 2026-10-05_V10.18_自动化执行结果.md  #   首份逐条执行明细
```

## 各分类说明

| 分类 | 内容 | 面向 |
|------|------|------|
| `cases/` | 全站功能测试用例(唯一权威版,含执行记录与风险清单) | 测试、验收、回归 |
| `automation/` | 可重复执行的接口自动化脚本(登录冒烟等,标准库无第三方依赖) | 本地自测、CI、回归 |
| `ui-automation/` | UI 黑盒自验证脚本/方法说明 + 截图证据 | 脑图等前端交互验收 |
| `reports/` | 每次测试活动的**报告**归档(结论 + 缺陷 + 修复) | 发布前验收、复盘 |
| `results/` | 每次测试活动的**结果/执行记录**归档(用例逐条结果、缺陷清单) | 回归追踪、审计 |

## 快速导航

- **日常调试**在仓库根执行。存在其他任务的改动时显式传入本次文件，路径从仓库根开始。下列最后一条只列出计划，加 `--run` 才执行。

  ```bash
  node scripts/related-tests.mjs                # 读 git 改动,列出将要执行的命令
  node scripts/related-tests.mjs --run          # 列出并执行
  node scripts/related-tests.mjs frontend/src/utils/date.js backend/src/main/java/com/ihomy/common/AnniversaryDate.java
  ```

  前端按静态 import 查找 spec（页面和组件查直接引用，utils 和 composables 查两跳），按改动内容补选 i18n、样式、HTML 注入等守门测试。后端选择同名 `XxxTest` 及引用该类名的测试。文档、图片和部分配置通常不产生用例。删除、重命名、动态加载和未跟踪目录可能漏选，须补查调用方或按用例号验证。零匹配只表示没有选中测试。
- **日常调试(手工挑)**:每改完一个功能点,运行下表中覆盖该行为的用例。跨前后端的改动分别选取两端用例。下一处改动重新选取,避免把工作区其他人的改动也算进来。

| 改动范围 | 执行方式 |
|---|---|
| 前端单一功能 | 在 `frontend` 运行 `npm test -- src/utils/scheduleType.spec.js`。同一功能涉及多个 spec 时,把所需路径列在同一条命令中。 |
| 前端共享逻辑 | 在 `frontend` 运行 `npx vitest related --run src/utils/scheduleType.js`，由静态导入关系选取测试。涉及 Vue 模板、动态加载或扫描文件的守门检查时，按改动显式指定对应 spec。 |
| 后端 | 在 `backend` 运行 `.\mvnw.cmd -B "-Dtest=RepeatScheduleTest" test`。逗号分隔多个相关类，`类名#方法名` 可限定单个方法。 |
| 接口或页面交互 | 从 `automation/README.md` 选对应的接口脚本，或在 [功能测试用例](cases/功能测试用例.md) 中选对应场景编号。 |

零匹配时，按被改函数或行为查找调用方测试。仍无自动化覆盖就执行对应手工场景，记录实际执行的用例和结果。**全量回归只在 CI、发布前或用户明确要求时跑**;平时不要 `npm test` / `-B test` 一把梭。

- **要跑全站用例**:看 `cases/功能测试用例.md`——§0.1 测试环境与账号矩阵 → §1~33 各域用例 → §34 风险点与易漏点 → 附录 A 统计。
- **要跑登录冒烟**:`automation/smoke_login.py`(用法见 `automation/README.md`)。
- 户型编辑与寻物回归从 [§24](cases/功能测试用例.md#24-物品定位与户型图item) 的 ITEM-001 至 ITEM-010、ITEM-D01 至 ITEM-D13、ITEM-S01 至 ITEM-S13 开始。用 `python test/automation/floor_plan_ui.py` 验证浏览器交互。原生用例见 Android 的 `FloorPlanViewportTest`、`ItemPlanContractTest` 和 iOS 的 `ItemFloorPlanTests`、`ItemPlanContractTests`、`ItemMapTests`。故障注入、迁移与恢复仅可在隔离空库演练。
- 立体户型、寻物与设备联动按 [53 项专项验收](cases/户型图与家庭设备专项验收.md) 执行。浏览器回归用 `item_scene_ui.py`，二维与三维性能分别用 `item_perf.py`、`item_scene_perf.py`。逐项记录真机、模拟器与隔离服务的实际覆盖。
- **要执行脑图 GUI 回归**:对照 `cases/功能测试用例.md` §32 的 MM-101~133,证据截图规范见 `ui-automation/README.md`。
- **要写测试报告/结果**:模板见 `reports/README.md`、`results/README.md`。

## 与 CI / 构建验证的关系

- **CI**(`.github/workflows/ci.yml`):每次 push/PR 自动做「前后端构建 + compose 起库导 schema + 后端启动 + captcha/login 冒烟」——这是仓库自给自足的最低门禁。`automation/smoke_login.py` 即从 CI 冒烟逻辑提取的**可本地重复执行版**,两者断言等价。
- **构建验证**按 `AGENTS.md` 的验证基线执行。后端在 `backend` 运行 `.\mvnw.cmd -B clean compile -DskipTests`，前端在 `frontend` 串行运行 `npm run build`，记录实际字节数。接口测试见 [自动化指南](automation/README.md)，使用外部工程前核实路径、依赖和测试目标。分别报告已执行、未覆盖及跳过项。

## 维护规矩

1. **用例唯一权威版在 `cases/功能测试用例.md`**:新增/修改用例直接改该文件,不要另起用例文件;新域用例接续既有「§N 模块」章节,并在「附录 A 用例统计」同步数字。
2. **报告与结果分离归档**:一次测试活动 = 一份报告(`reports/`)+ 一份结果(`results/`),按日期命名(模板见各分类 README)。用例级执行记录也可直接回填到 `cases/功能测试用例.md` 对应模块的「执行记录」小节(沿用 §32.1 先例)。
3. **截图证据归 `ui-automation/gui-test-screenshots/`**:命名沿用既有 `MM-XXX_描述.png` 风格(模块-用例号-要点)。
4. **历史归档不回溯改写**:`docs/变更归档.md`/`docs/归档索引.md` 中指向 `docs/功能测试用例.md` 与 `scripts/test_mm_api.py` 的**历史记录保持原样**(是当时的真实路径,属归档事实);当前文档(`docs/需求设计说明书.md`/`AGENTS.md`/`docs/README.md`)一律用迁移后的最新路径。
5. **敏感数据不入库**:测试账号密码、生产凭证一律不写进本目录文件;开发环境固定验证码 `qwer`、dev 账号见本地《新人上手指南》(不入 git)。
