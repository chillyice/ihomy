// 路由表 + 登录守卫:默认所有页面游客可浏览,仅纯写/个人页需登录
import { createRouter, createWebHistory } from 'vue-router'
import { createBackAwareRouter } from './browserBack'
import { pages } from './legalPages'
import { includeLargeGames } from '@/utils/games/gameEntries'
import { useUserStore } from '@/stores/user'
import { privacyRoute, isPrivacyPanel } from '@/utils/privacyRoute'
import { getDisplayMode } from '@/composables/useDisplayMode'
import { isPathHiddenNow } from '@/composables/useFeatureGates'
import { isChildAllowedPath } from '@/utils/displayMode'
import { isChunkLoadError, nextHealStep, purgeOfflineCaches } from '@/utils/chunkHeal'

const routes = [
  ...Object.entries(pages).map(([legalPage, path]) => ({
    path,
    name: 'Public-' + legalPage,
    component: () => import('@/views/legal/PublicCenter.vue'),
    meta: { public: true, standalone: true, legalPage },
  })),
  {
    path: '/privacy',
    redirect: (to) => privacyRoute(useUserStore(), to.query.review === '1'),
  },
  { path: '/login', name: 'Login', component: () => import('@/views/Login.vue'), meta: { public: true } },
  // 密码找回:无 token=请求发送邮件;带 ?token=... =凭邮件链接设置新密码。公开页,不套登录守卫
  {
    path: '/reset-password',
    name: 'ResetPassword',
    component: () => import('@/views/ResetPassword.vue'),
    meta: { public: true, parent: '/login' },
  },
  // 首页:/ 恒重定向到模块化首页 /home(暖居/光尘共用同一首页,由主题切换系统决定外壳)
  { path: '/', redirect: '/home' },
  { path: '/home', name: 'Home', component: () => import('@/views/HomeRoute.vue'), meta: { public: true } },
  { path: '/blog', name: 'BlogList', component: () => import('@/views/blog/BlogList.vue'), meta: { public: true } },
  { path: '/blog/:id', name: 'BlogDetail', component: () => import('@/views/blog/BlogDetail.vue'), meta: { public: true, zoomable: true } },
  { path: '/blog/edit/:id?', name: 'BlogEdit', component: () => import('@/views/blog/BlogEdit.vue'), meta: { requiresAuth: true } },
  { path: '/diary', name: 'DiaryList', component: () => import('@/views/diary/DiaryList.vue'), meta: { public: true } },
  {
    path: '/diary/book/:authorId',
    name: 'DiaryBook',
    component: () => import('@/views/diary/DiaryBook.vue'),
    meta: { public: true, zoomable: true },
  },
  { path: '/diary/edit/:id?', name: 'DiaryEdit', component: () => import('@/views/diary/DiaryEdit.vue'), meta: { requiresAuth: true } },
  // 提醒/纪念日已并入「家庭计划」页签,旧书签与导航统一跳过去
  { path: '/anniversary', redirect: { path: '/plan', query: { tab: 'anniversary' } } },
  { path: '/announcement', name: 'Announcement', component: () => import('@/views/Announcement.vue'), meta: { public: true } },
  // 回收站:照片/相册/视频/图书的逻辑删内容恢复与彻底删除,家庭内部数据须登录
  { path: '/recycle', name: 'Recycle', component: () => import('@/views/Recycle.vue'), meta: { requiresAuth: true } },
  { path: '/album', name: 'Album', component: () => import('@/views/album/Album.vue'), meta: { public: true } },
  { path: '/album/shared/:token', name: 'AlbumShared', component: () => import('@/views/album/AlbumDetail.vue'), meta: { public: true } },
  { path: '/album/:id', name: 'AlbumDetail', component: () => import('@/views/album/AlbumDetail.vue'), meta: { public: true } },
  { path: '/cinema', name: 'Cinema', component: () => import('@/views/cinema/Cinema.vue'), meta: { public: true } },
  { path: '/cinema/:itemId', name: 'CinemaDetail', component: () => import('@/views/cinema/CinemaDetail.vue'), meta: { public: true } },
  { path: '/music', name: 'Music', component: () => import('@/views/music/Music.vue'), meta: { public: true } },
  { path: '/member', name: 'Member', component: () => import('@/views/Member.vue'), meta: { requiresAuth: true } },
  { path: '/points', name: 'Points', component: () => import('@/views/points/Points.vue'), meta: { public: true } },
  // 成就墙:游客看登录引导(页面内判登录态),与积分页同口径
  { path: '/achievements', name: 'Achievements', component: () => import('@/views/achievements/Achievements.vue'), meta: { public: true } },
  { path: '/task', name: 'Task', component: () => import('@/views/task/Task.vue'), meta: { public: true } },
  { path: '/reminder', redirect: { path: '/plan', query: { tab: 'today' } } },
  { path: '/plan', name: 'Plan', component: () => import('@/views/schedule/Schedule.vue'), meta: { public: true } },
  { path: '/wish', name: 'Wish', component: () => import('@/views/wish/Wish.vue'), meta: { public: true } },
  { path: '/book', name: 'Book', component: () => import('@/views/book/Book.vue'), meta: { public: true } },
  // 智能家居中控(Home Assistant 接入):设备/历史/控制属家庭内部数据,要登录
  { path: '/iot', name: 'Iot', component: () => import('@/views/iot/Iot.vue'), meta: { requiresAuth: true } },
  // 家庭保险箱(密码管理器):家庭共享的账号密码保管箱,须登录
  { path: '/vault', name: 'Vault', component: () => import('@/views/vault/Vault.vue'), meta: { requiresAuth: true } },
  // 健康数据(手机上报的睡眠/体征/活动):健康数据本人独占,页面本身须登录
  { path: '/health', name: 'Health', component: () => import('@/views/health/Health.vue'), meta: { requiresAuth: true } },
  {
    path: '/settings/health/import',
    name: 'HealthImport',
    component: () => import('@/views/settings/HealthImportPage.vue'),
    meta: { requiresAuth: true, parent: '/settings?tab=health' },
  },
  // 健康报表分享快照:免登录公开只读页,凭令牌只看那一份冻结报告(7 天到期即失效)
  {
    path: '/health/shared/:token',
    name: 'HealthShared',
    component: () => import('@/views/health/HealthShared.vue'),
    // 公开分享快照:顶栏返回落到首页,别把游客的「上一级」指去要登录的 /health
    meta: { public: true, parent: '/home' },
  },
  // 家谱已并入「家庭成员」页,旧书签/导航统一跳到图谱标签
  { path: '/tree', redirect: { path: '/member', query: { tab: 'tree' } } },
  { path: '/weather', name: 'Weather', component: () => import('@/views/weather/Weather.vue'), meta: { public: true } },
  // 照片瀑布已并入相册(相册页内视图):保留旧链接/书签,重定向到相册并自动打开瀑布
  { path: '/cascade', redirect: { path: '/album', query: { cascade: '1' } } },
  { path: '/chat', name: 'Chat', component: () => import('@/views/chat/Chat.vue'), meta: { requiresAuth: true } },
  // 通知中心:桌面侧栏气泡之外的整页入口,后台未读通知「打开通知」深链落点
  {
    path: '/notification',
    name: 'Notification',
    component: () => import('@/views/notification/Notification.vue'),
    meta: { requiresAuth: true },
  },
  // 分享给我的:亲友圈接收侧聚合入口(入口在设置-家庭-亲友圈)
  {
    path: '/shared',
    name: 'Shared',
    component: () => import('@/views/shared/Shared.vue'),
    meta: { requiresAuth: true, parent: '/settings?tab=family' },
  },
  { path: '/settings', name: 'Settings', component: () => import('@/views/Settings.vue'), meta: { requiresAuth: true } },
  // 百度网盘 OAuth 授权回调页(须与百度开放平台注册的「授权回调页地址」一致)
  {
    path: '/storage/baidu/callback',
    name: 'BaiduCallback',
    component: () => import('@/views/storage/BaiduCallback.vue'),
    meta: { public: true, parent: '/settings?tab=storage' },
  },
  // 文件浏览:独立功能页,登录用户浏览/预览/下载存储设备文件(管理操作仅 OWNER)
  // 文件浏览与 OAuth 回调都属于设置页的「存储」子屏。
  {
    path: '/storage/files',
    name: 'FileBrowse',
    component: () => import('@/views/storage/FileBrowse.vue'),
    meta: { requiresAuth: true, parent: '/settings?tab=storage' },
  },
  { path: '/item', name: 'Item', component: () => import('@/views/item/Item.vue'), meta: { public: true } },
  { path: '/touch', name: 'Touch', component: () => import('@/views/touch/Touch.vue'), meta: { requiresAuth: true } },
  { path: '/n/:code', name: 'TouchOpen', component: () => import('@/views/touch/TouchOpen.vue'), meta: { requiresAuth: true } },
  { path: '/kitchen/meal', name: 'KitchenMeal', component: () => import('@/views/kitchen/Meal.vue') },
  { path: '/kitchen', name: 'Kitchen', component: () => import('@/views/kitchen/Kitchen.vue'), meta: { public: true } },
  { path: '/kitchen/ingredients', name: 'Ingredient', component: () => import('@/views/kitchen/Ingredient.vue'), meta: { public: true } },
  {
    path: '/kitchen/recipe/:id',
    name: 'RecipeDetail',
    component: () => import('@/views/kitchen/RecipeDetail.vue'),
    meta: { public: true },
  },
  {
    path: '/kitchen/recipe/new',
    name: 'RecipeNew',
    component: () => import('@/views/kitchen/RecipeEdit.vue'),
    meta: { requiresAuth: true },
  },
  {
    path: '/kitchen/recipe/:id/edit',
    name: 'RecipeEdit',
    component: () => import('@/views/kitchen/RecipeEdit.vue'),
    meta: { requiresAuth: true },
  },
  { path: '/library', name: 'LibraryList', component: () => import('@/views/library/LibraryList.vue'), meta: { public: true } },
  {
    path: '/library/edit/:id?',
    name: 'LibraryEdit',
    component: () => import('@/views/library/LibraryEdit.vue'),
    meta: { requiresAuth: true },
  },
  // 工具箱:功能聚合页 + 脑图设计(列表游客可见,编辑器需登录)
  { path: '/tools', name: 'Tools', component: () => import('@/views/tools/Tools.vue'), meta: { public: true } },
  { path: '/tools/mindmap', name: 'MindMapList', component: () => import('@/views/tools/MindMap.vue'), meta: { public: true } },
  {
    path: '/tools/mindmap/:id',
    name: 'MindMapEditor',
    component: () => import('@/views/tools/MindMapEditor.vue'),
    meta: { requiresAuth: true },
  },
  // AI 测试台(临时):对话/图片/语音输入输出调试,依赖 /ai/** 登录接口
  {
    path: '/tools/ai-playground',
    name: 'AiPlayground',
    component: () => import('@/views/tools/AiWorkspace.vue'),
    meta: { requiresAuth: true },
  },
  // 3D 光影实验台(临时):Three.js 太阳模拟+真实阴影,未来场景主题的 3D 基础模型
  {
    path: '/tools/light-lab',
    name: 'LightLab',
    component: () => import('@/views/tools/LightLab.vue'),
    meta: { public: true, immersive: true, parent: '/settings?tab=appearance' },
  },
  // PDF 转换:PDF↔图片、PDF 提取文字,全部在本机浏览器完成(不上传服务器)
  { path: '/tools/pdf', name: 'PdfConverter', component: () => import('@/views/tools/PdfConverter.vue'), meta: { public: true } },
  // 开发者工具(JSON/编码/进制/报文/子网/哈希/随机/时间/正则/文本/运维/JWT)只在比特口袋在线工具
  // (/bit-pouch/tools)里维护;ihomy 的旧地址保留重定向,老书签与外部链接照常可用。
  { path: '/tools/json', redirect: '/bit-pouch/tools/json' },
  { path: '/tools/codec', redirect: '/bit-pouch/tools/codec' },
  { path: '/tools/base', redirect: '/bit-pouch/tools/base' },
  { path: '/tools/packet', redirect: '/bit-pouch/tools/packet' },
  { path: '/tools/subnet', redirect: '/bit-pouch/tools/subnet' },
  { path: '/tools/hash', redirect: '/bit-pouch/tools/hash' },
  { path: '/tools/generator', redirect: '/bit-pouch/tools/generator' },
  { path: '/tools/time', redirect: '/bit-pouch/tools/time' },
  { path: '/tools/regex', redirect: '/bit-pouch/tools/regex' },
  { path: '/tools/text', redirect: '/bit-pouch/tools/text' },
  { path: '/tools/ops', redirect: '/bit-pouch/tools/ops' },
  { path: '/tools/jwt', redirect: '/bit-pouch/tools/jwt' },
  // 图片工具:压缩 / ICO 打包 / EXIF 查看,纯前端 Canvas
  {
    path: '/tools/image',
    name: 'ImageTool',
    component: () => import('@/views/tools/ImageTool.vue'),
    meta: { public: true },
  },
  // 文件工具:类型识别 / ZIP 打包 / ZIP 解压,本地处理
  {
    path: '/tools/file',
    name: 'FileTool',
    component: () => import('@/views/tools/FileTool.vue'),
    meta: { public: true },
  },
  // 颜色与前端设计:格式互转/WCAG 对比度/配色/CSS 片段
  {
    path: '/tools/color',
    name: 'ColorTool',
    component: () => import('@/views/tools/ColorTool.vue'),
    meta: { public: true },
  },
  // 单位换算:长度/面积/体积/重量/温度/速度/压力/数据量/时间
  {
    path: '/tools/unit',
    name: 'UnitTool',
    component: () => import('@/views/tools/UnitTool.vue'),
    meta: { public: true },
  },
  // 世界时间:全球主要城市与地区的当前时间、日期与 UTC 偏移(纯前端 Intl)
  {
    path: '/tools/world-time',
    name: 'WorldTime',
    component: () => import('@/views/tools/WorldTime.vue'),
    meta: { public: true },
  },
  // 老黄历:农历、干支、宜忌、冲煞与时辰吉凶(纯前端离线推算)
  {
    path: '/tools/almanac',
    name: 'Almanac',
    component: () => import('@/views/tools/Almanac.vue'),
    meta: { public: true },
  },
  // Markdown 阅读器:本地阅读 .md 文件，支持标题 / 代码块 / 列表 / 链接等语法
  {
    path: '/tools/markdown',
    name: 'MarkdownReader',
    component: () => import('@/views/tools/MarkdownReader.vue'),
    meta: { public: true, zoomable: true },
  },
  // 旧的比特口袋在线工具页:工具已搬进 bit_pouch 自己的页面(/bit-pouch/tools),旧链接保持可用
  { path: '/tools/bit-pouch', redirect: '/bit-pouch/tools' },
  // 贷款计算器:纯前端试算(等额本息/等额本金、商业/公积金/组合贷、提前还款对比),不依赖后端
  { path: '/tools/loan', name: 'LoanCalculator', component: () => import('@/views/tools/LoanCalculator.vue'), meta: { public: true } },
  // Flash 播放器(Ruffle):本地加载 .swf 怀旧小游戏
  { path: '/tools/flash', name: 'FlashPlayer', component: () => import('@/views/tools/FlashPlayer.vue'), meta: { public: true } },
  // 模拟器播放器(EmulatorJS):本地打开 GBA/GB/GBC/NES/SNES/MD·GG/街机/NDS 的 ROM;机种按扩展名自动判定
  { path: '/tools/gba', name: 'EmulatorPlayer', component: () => import('@/views/games/EmulatorPlayer.vue'), meta: { public: true } },
  // 小游戏:家庭游戏库(导入的 swf/ROM/网页游戏 + 内置 H5),需登录
  { path: '/games', name: 'Games', component: () => import('@/views/games/Games.vue'), meta: { requiresAuth: true } },
  { path: '/games/play/:id', name: 'GamePlayer', component: () => import('@/views/games/GamePlayer.vue'), meta: { requiresAuth: true } },
  // 网页游戏:站内 iframe 直接打开外部游戏页(LINK 类型),不再新标签页跳走
  { path: '/games/web/:id', name: 'WebGame', component: () => import('@/views/games/WebGame.vue'), meta: { requiresAuth: true } },
  // 开源小游戏:五款已本地化为 Vue 组件(embedded/),只剩 space-cadet 整包静态页站内 iframe 直跑
  { path: '/games/embed/:slug', name: 'EmbedGame', component: () => import('@/views/games/EmbedGame.vue'), meta: { requiresAuth: true } },
  // 宠物连连看 H5(自 Flash 移植的原生小游戏,通关发积分),需登录
  { path: '/games/petlink', name: 'PetLinkLink', component: () => import('@/views/games/PetLinkLink.vue'), meta: { requiresAuth: true } },
  // 数独 H5(唯一解生成、笔记/提示/撤销,通关发积分),需登录
  { path: '/games/sudoku', name: 'Sudoku', component: () => import('@/views/games/Sudoku.vue'), meta: { requiresAuth: true } },
  {
    path: '/games/embermoon',
    name: 'Embermoon',
    component: () => import('@/views/games/Embermoon.vue'),
    meta: { requiresAuth: true },
  },
  // 箭头出逃：平面折线与立体积木，按成员在本机保存关数
  {
    path: '/games/arrow-escape',
    name: 'ArrowEscape',
    component: () => import('@/views/games/ArrowEscape.vue'),
    meta: { requiresAuth: true },
  },
  // 华容道(单机滑块解谜,本机续局)
  { path: '/games/huarong', name: 'Huarong', component: () => import('@/views/games/Huarong.vue'), meta: { requiresAuth: true } },
  // 2048 H5(方向键/滑动合并数字,达成 2048 发积分),需登录
  { path: '/games/2048', name: 'Game2048', component: () => import('@/views/games/Game2048.vue'), meta: { requiresAuth: true } },
  // 扫雷 H5(首点安全/插旗/和弦,通关发积分),需登录
  {
    path: '/games/minesweeper',
    name: 'Minesweeper',
    component: () => import('@/views/games/Minesweeper.vue'),
    meta: { requiresAuth: true },
  },
  // 纸牌:玩法大厅(/games/cards)→ 具体牌桌(/games/cards/klondike|spider)两级纵深,通关发积分
  { path: '/games/cards/:game?', name: 'Cards', component: () => import('@/views/games/Cards.vue'), meta: { requiresAuth: true } },
  { path: '/games/solitaire', redirect: '/games/cards/klondike' },
  { path: '/games/spider', redirect: '/games/cards/spider' },
  // 俄罗斯方块 H5(7-bag/暂存/硬降,消行达标发积分),需登录
  { path: '/games/tetris', name: 'Tetris', component: () => import('@/views/games/Tetris.vue'), meta: { requiresAuth: true } },
  // 贪吃蛇 H5(键盘/滑动/方向键,得分达标发积分),需登录
  { path: '/games/snake', name: 'Snake', component: () => import('@/views/games/Snake.vue'), meta: { requiresAuth: true } },
  // 小院慢生活(放置:服务端存档 + 离线结算,七个技能采集/加工闭环 + 家庭指数榜),需登录
  {
    path: '/games/homestead',
    name: 'Homestead',
    ...(includeLargeGames ? { component: () => import('@/views/games/Homestead.vue') } : { redirect: '/games' }),
    meta: { requiresAuth: true, standalone: true },
  },
  { path: '/games/pool', redirect: '/games/eight-ball' },
  {
    path: '/games/chinese-checkers',
    name: 'ChineseCheckers',
    component: () => import('@/views/games/ChineseCheckers.vue'),
    meta: { requiresAuth: true },
  },
  { path: '/games/gomoku', name: 'Gomoku', component: () => import('@/views/games/Gomoku.vue'), meta: { requiresAuth: true } },
  {
    path: '/games/eight-ball',
    name: 'EightBall',
    component: () => import('@/views/games/EightBall.vue'),
    meta: { requiresAuth: true },
  },
  // 麻将 H5(推倒胡简化版,玩家对三 AI,胡牌发积分),需登录
  { path: '/games/mahjong', name: 'Mahjong', component: () => import('@/views/games/Mahjong.vue'), meta: { requiresAuth: true } },
  // 立体麻将(同规则内核,three.js 真 3D 牌桌 + 透视主视角),需登录
  { path: '/games/mahjong3d', name: 'Mahjong3d', component: () => import('@/views/games/Mahjong3d.vue'), meta: { requiresAuth: true } },
  // 默认进入航线 52，带房间参数时加载联机棋桌。
  { path: '/games/ludo', name: 'Ludo', component: () => import('@/views/games/Runway52.vue'), meta: { requiresAuth: true } },
  // 对抗牌局(单机对 AI,标准人数):斗地主 3 人 / 掼蛋 4 人 / 保皇 5 人 / 够级 6 人
  { path: '/games/doudizhu', name: 'Doudizhu', component: () => import('@/views/games/Doudizhu.vue'), meta: { requiresAuth: true } },
  { path: '/games/guandan', name: 'Guandan', component: () => import('@/views/games/Guandan.vue'), meta: { requiresAuth: true } },
  { path: '/games/baohuang', name: 'Baohuang', component: () => import('@/views/games/Baohuang.vue'), meta: { requiresAuth: true } },
  { path: '/games/gouji', name: 'Gouji', component: () => import('@/views/games/Gouji.vue'), meta: { requiresAuth: true } },
  // 贪吃蛇 1v1 对战(实时,WS 输入同步)
  {
    path: '/games/snake/match/:id',
    name: 'SnakeMatch',
    component: () => import('@/views/games/SnakeMatch.vue'),
    meta: { requiresAuth: true },
  },
  // 家庭对战详情(邀请卡/结果卡落点:查看比分/加入/开赛)
  { path: '/games/match/:id', name: 'GameMatch', component: () => import('@/views/games/MatchDetail.vue'), meta: { requiresAuth: true } },
  // 「一起玩」房间大厅(2~8 人,PK/COOP):邀请卡落点,准备齐后自动进入游戏页
  { path: '/games/room/:id', name: 'GameRoom', component: () => import('@/views/games/GameRoom.vue'), meta: { requiresAuth: true } },
  // 运维管理页:仅 OPS 角色可访问
  { path: '/ops', name: 'Ops', component: () => import('@/views/ops/Ops.vue'), meta: { ops: true } },
  // 咔哒软件首页:独立下载页(托管在 ihomy 域名下),standalone 不套 ihomy 外壳
  { path: '/kada', name: 'Kada', component: () => import('@/views/Kada.vue'), meta: { public: true, standalone: true } },
  // 平板看板/相框已并入统一屏保(设置 → 外观与显示 → 屏保)
  // bit_pouch 在线工具:属于 bit_pouch 自己的页面,standalone 不套 ihomy 外壳;目录 + 单工具两条路由
  {
    path: '/bit-pouch/tools',
    name: 'BitPouchTools',
    component: () => import('@/views/bitpouch/BitPouchTools.vue'),
    meta: { public: true, standalone: true },
  },
  // 在线目录与 bit_pouch 打包工具对齐后的旧链接:合并 / 改名的工具保持可达
  { path: '/bit-pouch/tools/json', redirect: '/bit-pouch/tools/format' },
  { path: '/bit-pouch/tools/markup', redirect: '/bit-pouch/tools/format' },
  { path: '/bit-pouch/tools/time', redirect: '/bit-pouch/tools/timestamp' },
  { path: '/bit-pouch/tools/markdown', redirect: '/bit-pouch/tools' },
  {
    path: '/bit-pouch/tools/:id',
    name: 'BitPouchTool',
    component: () => import('@/views/bitpouch/BitPouchTool.vue'),
    meta: { public: true, standalone: true },
  },
  // bit_pouch 发布页:独立下载页,品牌写法带下划线(与产品名一致),两种写法都可达
  {
    path: '/bit-pouch',
    alias: '/bit_pouch',
    name: 'BitPouch',
    component: () => import('@/views/BitPouch.vue'),
    meta: { public: true, standalone: true },
  },
  // 壁纸页:家庭私有只读氛围屏(桌面壁纸/常开副屏用),登录后只展示照片/光影/天气;standalone 不套外壳
  { path: '/wallpaper', name: 'Wallpaper', component: () => import('@/views/Wallpaper.vue'), meta: { public: true, standalone: true } },
  // 使用帮助:给家人看的纯文案页,不需要登录
  { path: '/help', name: 'Help', component: () => import('@/views/Help.vue'), meta: { public: true } },
  // 安卓客户端下载页:公开(装机前没有账号也能看),版本与安装包地址由后端下发
  { path: '/app', name: 'AppDownload', component: () => import('@/views/AppDownload.vue'), meta: { public: true } },
  // 系统分享收件(壳内「分享 → ihomy」的落点页):需登录才能落到家庭内容
  { path: '/share', name: 'ShareInbox', component: () => import('@/views/ShareInbox.vue'), meta: { requiresAuth: true } },
  // 兜底:未匹配的路由重定向回首页
  { path: '/:pathMatch(.*)*', redirect: '/' },
]

const router = createBackAwareRouter(() => createRouter({ history: createWebHistory(), routes }))

// 全局前置守卫:仅 requiresAuth 页面拦截;OPS 专属页仅运维角色放行
router.beforeEach((to) => {
  if (to.meta.legalPage) return
  const userStore = useUserStore()
  // 需登录的页面(写操作/个人设置)才拦截
  if (to.meta.requiresAuth && !userStore.isLoggedIn) {
    return { name: 'Login', query: { redirect: to.fullPath } }
  }
  // 受限账号与儿童也必须能查回执、申诉或完成当面配对。
  if (isPrivacyPanel(to) && to.name === (userStore.isPureOps ? 'Ops' : 'Settings')) return
  // 纯 OPS 账号(无家庭角色)只能访问运维页
  if (userStore.isPureOps && to.name !== 'Ops') {
    return { name: 'Ops' }
  }
  // 运维页要求 OPS 或家长(OWNER)身份;家长仅看 AI 统计/天气,其余由页面内角色渲染控制
  if (to.meta.ops && !(userStore.isOps || userStore.isOwner)) {
    return { name: 'Home' }
  }
  // 儿童模式:只放行内容消费白名单(首页/相册/图书馆…),设置、记账、保险箱等一律回首页。
  // 这是本机 UX 门槛,不改变账号权限;家长点右下角入口输密码即可退出。
  if (getDisplayMode() === 'child' && !isChildAllowedPath(to.fullPath)) {
    return { name: 'Home' }
  }
  // 功能开关:被关掉(或「仅成年人」而当前是未成年模式)的功能,直达链接也回首页。
  // 与导航过滤同一口径(utils/featureGates.js),不含设置页与运维页——否则会把自己锁在外面。
  if (isPathHiddenNow(to.fullPath)) {
    return { name: 'Home' }
  }
})

// 懒加载 chunk 失败自愈(两级):重新构建后哈希文件名全变,旧标签页/旧预缓存仍引用已删除的文件(404)。
// PWA 的 Service Worker 会用预缓存的旧 index.html 把刷新顶回旧构建,所以第一级刷新前先让它要一次新清单;
// 仍然失败 → 注销 SW + 清 Cache Storage 再刷新(壁纸大屏/桌面壁纸没有 Ctrl+Shift+R 的机会)。
// 同一轮故障只走这两级,断网直接放弃(刷新只会更糟)。判定见 utils/chunkHeal.js。
const HEAL_KEY = 'ihomy:chunk-heal'

function readHealState() {
  try {
    return JSON.parse(sessionStorage.getItem(HEAL_KEY) || 'null')
  } catch (e) {
    return null
  }
}

router.onError((error, to) => {
  if (!to || !isChunkLoadError(error) || !navigator.onLine) return
  const step = nextHealStep(readHealState())
  if (!step) return
  try {
    sessionStorage.setItem(HEAL_KEY, JSON.stringify({ at: Date.now(), stage: step }))
  } catch (e) {
    // 无痕模式禁用 storage:照样刷新一次
  }
  const target = to.fullPath || window.location.pathname
  if (step === 1) {
    navigator.serviceWorker
      ?.getRegistration?.()
      .then((reg) => reg?.update?.())
      .catch(() => {})
    window.location.href = target
    return
  }
  purgeOfflineCaches({ sw: navigator.serviceWorker, cacheStorage: window.caches }).finally(() => {
    window.location.href = target
  })
})

export default router
