# ihomy

[![CI](https://github.com/chillyice/ihomy/actions/workflows/ci.yml/badge.svg)](https://github.com/chillyice/ihomy/actions/workflows/ci.yml)

> 一个自托管的家庭数字空间：记录生活、共享回忆、协作日常。PC / Android / iOS 全端可用，数据留在自己手里。

ihomy 不是又一个「家庭群 + 网盘」的拼装组合。它把一家人真正会一起用的事情——写日记、传照片、排日程、记账、找东西、玩游戏——做成一套彼此打通的私有平台：光影首页会跟着真实太阳位置变化，物品挂在自家户型图上，相册、日程、账本都按家庭成员分权。

## 截图

| 首页 · 沉浸式光影 | 照片瀑布流 |
|:---:|:---:|
| <img src="docs/images/home-light.jpg" width="420" alt="首页沉浸式光影"> | <img src="docs/images/cascade.jpg" width="420" alt="照片瀑布流"> |
| 物品定位 · 户型图画布（已打码） | 工具箱 · 脑图设计 |
| <img src="docs/images/floor-plan.jpg" width="420" alt="物品定位户型图画布（已打码）"> | <img src="docs/images/mindmap.jpg" width="420" alt="脑图设计"> |
| 厨房 · 家庭菜谱 | 日记本 · 家庭手记 |
| <img src="docs/images/kitchen.jpg" width="420" alt="家庭菜谱"> | <img src="docs/images/diary.jpg" width="420" alt="家庭日记本"> |

## ✨ 核心亮点

- **光影系统**：首页按**真实太阳位置**渲染室内光照——太阳方位、亮度、色温随时间流动，窗户投影与台灯夜光联动和风天气（晴天暖光 / 阴天冷调 / 雨雪粒子），清晨与黄昏各有表情。这是 ihomy 区别于普通家庭应用的核心体验。
- **两种气质，一套内容**：暖居与光尘两套主题共用同一套首页模块；桌沿小物件、窗下桌面与屏保按时段变化，白天与夜里各有一套表情。
- **物品定位 · 户型图画布**：自绘房子 / 房间 / 家具三级平面图，物品落在真实坐标上，找东西点开即见；支持底图 PDF 标定、多楼层、库内家具拖入摆放。
- **首页模块化**：插一条 `sys_home_module` 记录即扩展一个首页模块，导航、首页、移动端三处自动同步，前端零框架改动。
- **家庭数据边界**：OWNER / MEMBER / CHILD / GUEST 四级家庭角色 + 独立运维角色 OPS；内容分 PUBLIC → CIRCLE → FAMILY → PRIVATE 四档可见性，跨家庭越权一律按不存在处理。
- **数据自持**：整套服务可跑在一台 2 GB 服务器或家里的 NAS 上；备份、迁移、恢复、导出都在站内完成，文件保存在自己的磁盘，不依赖任何厂商云。

## 功能一览

### 内容与回忆
博客、日记（含手绘涂鸦）、相册（瀑布流 / 回收站 / 外链分享）、放映厅（Jellyfin / 本地媒体 / Flash）、音乐与背景音乐、愿望单、书架（epub 阅读器）、厨房（菜单菜谱与食材）。

### 生活与家庭
家庭计划（日程、阳历 / 农历纪念日、提醒）、任务悬赏、记账与理财（多账本、贷款、周期账单）、家谱、物品定位、健康数据（手表 / 手机上报、睡眠与体征报表、7 天只读分享）、智能家居（Home Assistant）、家庭保险箱、家圃时光（自家窗台的种花手记）。

### 互动
聊天室（WebSocket 实时）、语音视频通话（WebRTC，可配 TURN 中继）、通知中心、点赞评论、分享收件箱。

### 游戏与娱乐
单机小游戏合集（2048、贪吃蛇、俄罗斯方块、扫雷、数独、连连看、五子棋、台球等）、牌局房间（麻将、斗地主、掼蛋、保皇、够级等，手牌点对点、房主裁判）、老游戏模拟器（EmulatorJS）与 Flash（Ruffle）、自研经营游戏「瓦舍炊烟」。

### 系统与运维
签到积分与商城、成就墙、多家庭切换、中英双语、明暗 / 暖居主题、站内备份与迁移、运维后台（traceId 全链路日志、三方调用审计、开源组件台账）。

### 独立产品
同一域名下还托管着三个自成一体的小产品：**咔哒**（Kada，桌面快捷键工具）、**比特口袋**（bit_pouch，开发者小工具集合）、**壁纸页**（家庭氛围屏 / 桌面壁纸）。Android APK 与 iOS 原生壳基于 Capacitor，与 Web 共用同一套前端。

## 技术栈

| 端 | 技术 |
|----|------|
| 前端 | Vue 3.5 + Vite 8 + Element Plus + Pinia + vue-i18n + GSAP + PWA |
| 移动端 | Capacitor 8（Android / iOS 原生壳，与 Web 同构） |
| 后端 | Spring Boot 4.1（JDK 21 虚拟线程）+ MyBatis-Plus + JWT 双 token |
| 数据 | MySQL 8.4（主库 135 张表 + 独立 `games` 库）+ Redis 8（缓存 / 验证码 / 令牌黑名单） |
| 通信 | REST + WebSocket（聊天室 / 牌局房间）+ WebRTC（通话） |
| 媒体 | HLS.js、Ruffle、EmulatorJS、Jellyfin、three.js（3D 麻将） |

## 快速开始（本地开发）

**环境要求**：JDK 21、Node.js ≥ 22.12、Docker Desktop。Windows 上第一次只需运行一次初始化，之后双击 `start.bat` 即可。

```powershell
# 1. 一键初始化（检查环境、生成 config/external.yml、用 docker compose 起 MySQL/Redis 并导入 schema、安装前端依赖）
.\scripts\setup.ps1

# 2. 日常开发：同时启动后端 :8080 与前端 :5173，并打开浏览器
.\start.bat
```

手动方式：

```bash
# 数据服务（首次启动自动执行 schema.sql 建库建表与种子）
docker compose up -d mysql redis

# 后端（必须在 backend 目录执行）
cd backend && ./mvnw spring-boot:run

# 前端
cd frontend && npm ci && npm run dev
```

打开 <http://localhost:5173>。后端 context-path 为 `/api`，Vite 已代理 `/api`、`/files` 与 WebSocket。演示账号与初始密码见维护者提供的《新人上手指南》（不入仓库）。

敏感配置一律走外挂文件：复制 `backend/src/main/resources/external.yml.template` 为 `external.yml`，用环境变量 `IHOMY_CONFIG_PATH` 指向它。仓库内的 `schema.sql` 只含本机开发凭证，生产必须换成独立强密码。

## Windows 桌面宠物

[桌面宠物](desktop-pet/README.md)可以在桌面散步、待机和换装。单击打开 ihomy 快捷菜单，右键编辑。单独运行，无需启动本地服务。

## 目录结构

```
backend/      Spring Boot 应用（controller / service / mapper / entity / security / homestead / garden）
frontend/     Vue 3 应用（views 按业务域分目录，api / stores / composables / utils）
scripts/      构建、发布、备份、文档生成与开发工具
test/         功能测试用例与前端 Vitest 用例入口
docs/         架构设计、需求说明书、踩坑速查、部署与备份等文档
desktop-pet/       Windows 桌面宠物（WPF）
wallpaper-engine/  Wallpaper Engine 网页壁纸包
```

## 测试与质量

- 前端单元测试：`cd frontend && npm test`（Vitest），`npm run lint`、`npm run format:check`。
- 日常改动按影响面跑用例：仓库根执行 `node scripts/related-tests.mjs --run`；测试入口与用例清单见 [test/README.md](test/README.md)。
- 每次推送自动跑 CI：前后端构建 + compose 起库导入 `schema.sql` + 后端启动 + 登录冒烟，保证仓库在全新机器上自给自足。

## 部署

生产推荐 Linux（2 GB 内存即可）：Nginx 托管前端静态资源、反代 `/api` 与 `/files`，Spring Boot 以独立用户运行，MySQL 本机、Redis 容器仅绑回环。构建与上传由 `scripts/deploy.ps1` 完成。

完整流程见 [docs/部署指导-Linux.md](docs/部署指导-Linux.md) 与 [docs/部署指导-Windows.md](docs/部署指导-Windows.md)（脱敏入库版，凭证一律占位符）；备份、迁移与恢复见 [docs/数据备份与迁移.md](docs/数据备份与迁移.md)。

## 文档

- 文档总索引：[docs/README.md](docs/README.md)
- 架构与请求流转：[docs/架构设计.md](docs/架构设计.md)
- 项目规则与 AI 会话约定：[AGENTS.md](AGENTS.md)
- 功能、数据库与接口：[需求设计说明书](docs/需求设计说明书.md)、[表结构明细](docs/表结构明细.md)、[接口明细](docs/接口明细.md)
- 踩坑与排查：[docs/踩坑速查.md](docs/踩坑速查.md)

## License

GPL-3.0
