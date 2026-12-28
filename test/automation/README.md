# 接口自动化脚本(automation)

本目录存放**可重复执行的接口(API)自动化脚本**,用于本地自测、回归与 CI。约定:优先 Python 标准库(零第三方依赖),脚本可独立运行、幂等、尽量自清理测试数据。

## 脚本清单

### 户型图页面回归

在已完成迁移的测试库，用只读连接执行 [位置核对 SQL](../../scripts/item-location-audit.sql)。每个家庭仅输出汇总计数。旧中心点与明确标注的中心点分开核对，双重关联、缺失或跨家庭引用、坐标不完整及未知来源分别统计。各列可能重叠。家具回库和仅文字位置可以是正常数据，图形边界需在“待整理”中复查。脚本不修复数据。

在安装前端依赖、Python Playwright 和 Chromium 后，从仓库根执行 `python test/automation/floor_plan_ui.py`。可附加 `--output <目录>` 保留截图。脚本在临时目录构建物品页并模拟请求，不使用真实账号或数据库。覆盖 320px 英文、375px 深色触屏和 1200px 桌面，检查绘制、补图、重试、调边长、联动撤销、楼层管理和桌面拆分合并。补充检查游客入口零请求、同名登记预览不写入、切换归属家庭后目标重选、近邻标点、连续触摸和复选框状态。真实登录、事务、跨端和性能按[物品用例 §24](../cases/功能测试用例.md#24-物品定位与户型图item)另验。

在同样环境下执行 `python test/automation/item_perf.py --output <结果目录>`，可复测 30 间房、150 件家具和 1,000 个手动点的 20 秒拖动，并采样模拟 100 ms 请求的冷、暖查询各 30 次。使用 `--frontend <另一个工作树的 frontend 路径>` 对照旧版。脚本只在临时目录打包，输出分位数、请求数和界面截图。390 px 档为 Chromium 触摸视口，参考手机仍需在设备上另测。以同机、同依赖、空闲时运行的结果比较。

在装有 Xcode 和 XcodeGen 的 Mac 上执行 `python3 test/automation/item_ios.py`。脚本从 iOS 17 及以上的可用模拟器中分别选择 iPhone 和 iPad，顺序运行 ItemFloorPlanTests、ItemPlanContractTests 和 ItemMapTests，保留各自的日志与 xcresult。也可用 `--phone` 和 `--tablet` 指定 UDID。界面用例使用 Debug 内存户型。S13 还需在测试实例上登录，核对 Web 摆柜、Android 登记、iOS 搜索和改放后的回读。

### 本机专用测试实例

从仓库根执行 `python test/automation/instance.py up`。首次启动使用 Docker Compose、JDK 21、Node 22.12 以上、Python 和 bcrypt。家圃的全量 DDL 默认取同级 `ihomy_games/home_garden_moments/db/schema.sql`，其他位置用 `--garden-schema PATH` 指定。前后端产物保存在 `data/automation/`。前端构建期间请避免并行运行其他前端构建。

浏览器和接口测试使用 [本机站点](http://127.0.0.1:15173)。账号、随机密码和固定验证码保存在 [本机账号清单](../../data/automation/accounts.json)。九个账号分别用于家长、成员、儿童、家庭访客、系统运维、圈内家长、圈外家长、多家庭成员和待加入用户。匿名用例使用独立的未登录会话。

运行 `python -X utf8 test/automation/instance.py verify` 验证九个账号、权限码、业务边界、文件及安装包，成功后生成[本机自动化测试环境使用说明](../../data/automation/自动化测试环境使用说明.md)。文档包含实际密码、数据清单、操作步骤和检查结果，由 Git 忽略。`seed` 在运行中的实例补充种子、初始化应用数据并复验，`status` 查看容器，`stop` 停止服务并保留数据。测试依赖 Python 3.11 以上、`bcrypt` 和[权限码矩阵](../../docs/交付/用户权限说明.md)。[第三方服务测试](integrations/README.md)

[跨端页面对照](../ui-automation/README.md)在 GitHub 上使用临时实例，仅初始化本站核心库。独立家圃库的建表、示例数据与联机验证仍由本机完整流程负责。两种模式共用家庭、权限、媒体与分享样例，图片缩略图按后端命名规则生成。日记样例包含四张合成照片。不要把此流程指向日常开发库或线上站点。

| 脚本 | 用途 | 依赖 | 说明 |
|------|------|------|------|
| `export_window_mask.py` | 用现有 Web 窗框和树叶绘制函数导出安卓、iOS 共用的静态窗影蒙版 | Python Playwright、Chromium | 修改窗格或树叶后在仓库根执行，核对 `frontend/src/assets/lighting/window-aperture.png` 和两端的投影测试 |
| `homestead_crafting_ui.py` | 瓦舍炊烟工坊选料、报价与合并 | Python Playwright、Chromium、前端依赖 | 以本地数据挂载真实 Vue 组件，可用 `--base` 指定已有 Vite 服务 |
| `homestead_production_ui.py` | 采集目标、整批加工与探险补给 | Python Playwright、Chromium、前端依赖 | 读取生产目录并自动启动临时 Vite 服务，使用模拟接口 |
| `homestead_voyage_ui.py` | 百工渡选航线、携伴、补给、工时挑战、实战回放与返航 | Python Playwright、Chromium、前端依赖 | 自动启动临时 Vite 服务，用模拟航程检查中英布局与操作 |
| `homestead_trail_ui.py` | 巡山交付、图样、战备、共鸣与研习 | Python Playwright、Chromium、前端依赖 | 用模拟接口挂载营地，验证手机、中英文、错误恢复及物品定位 |
| `smoke_login.py` | 登录冒烟:取验证码 → 登录 → 校验 token | 标准库 | 从 `.github/workflows/ci.yml` 冒烟逻辑提取的本地可重复版 |
| `media_engine_check.py` | 放映厅媒体引擎:`/api/media/**` 配置与状态、配置局部更新不降级(未带字段保留)、作品海报墙、电影/剧集详情、播放地址与两条线路(直出/转码 HLS)一致性、直连取流与转码播放列表、字幕轨与签名中转(改 index/sourceId/userId 均须被拒)、成员播放档案(各自续看)、看过标记、进度与续看、海报签名(含篡改必须被拒;只出位图类型不透传 svg)、连通测试 | 标准库 | **39 项断言**;需本机已在设置页配好引擎,未配置则打印 SKIP 退出 0;动过的观看状态收尾自动恢复;`--read-only` 只跑读类断言(跳过配置写类 2 项) |

## 运行

```bash
# 本地后端已启动(8080)后
cd test/automation
IHOMY_TEST_PWD=<开发账号密码> python smoke_login.py

# 或显式传参
python smoke_login.py --base http://localhost:8080 --email admin@ihomy.local --password <pwd>

# 放映厅媒体引擎(需本机已配好引擎;动观看状态的断言收尾会恢复原状态)
IHOMY_TEST_PWD=<开发账号密码> python media_engine_check.py
python media_engine_check.py --read-only          # 只读断言,不写观看状态
```

- 开发环境验证码固定 `qwer`(external.yml `app.captcha-fixed-code`)。
- 密码不写进脚本/仓库;本地开发账号密码见《新人上手指南》(本地维护),CI 密码由流水线随机生成并直接 UPDATE 进库。

## 约定

1. **脚本命名**:`<域>_<动作>.py`(如 `smoke_login.py`);只做「验证」不落业务数据的脚本优先(避免污染开发库)。
2. **需要落库数据的脚本**必须自清理:结束时删除本脚本创建的测试数据(参照历史 `scripts/test_mm_api.py` 的「自清理测试数据」原则,该脚本现未随仓库保留,如重建需恢复此能力)。
3. **断言统一**:接口响应为 `{code:0, message, data}`;`code==0` 为成功,`code!=0`/HTTP 非 2xx 为失败。脚本退出码 0=通过 / 非 0=失败,便于 CI 接入。
4. **新增脚本**在本 README 的「脚本清单」登记一行。

## 与 CI 的关系

`.github/workflows/ci.yml` 内联了「captcha + login」冒烟(用 `curl` + `jq`)。`smoke_login.py` 与其断言等价,作为本地/Windows 环境下的可重复替代;两边改动时应保持断言一致。

`media_engine_check.py` 已接入 CI:同名流水线起 Jellyfin(profile 容器)→ `scripts/dev-jellyfin-seed.sh` 造测试媒体 → `scripts/ci-jellyfin-setup.sh` 自动完成首次启动向导并建库扫描 → 配置引擎后跑本脚本。
