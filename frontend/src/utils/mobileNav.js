// 移动外壳(MobileLayout)的纯逻辑:首页判据 + 子页面页头标题键。
// 抽成纯函数便于单测(vitest 无组件测试环境),组件里只负责取当前路由与 t() 包装。
//
// ⚠ 首页判据必须同时认 '/' 与 '/home':路由把 '/' 重定向到 /home(router/index.js),
// 只判 '/' 会让三 Tab 分支永远不命中——2026-09-12 经典首页由 '/' 迁到 '/home' 时判据未同步,
// 移动端因此长时间落在子页面模式(渲染桌面首页、无底部 TabBar),V10.26 修复并加回归。
import { appleInstallPlatform } from './platform'

export const MOBILE_HOME_PATHS = ['/', '/home']

export function isMobileHomePath(path) {
  return MOBILE_HOME_PATHS.includes(path)
}

// 手机端进入游戏后要收起站内外壳(页头/底栏/页脚),把整块屏幕让给游戏。
// 只认「正在玩」的路由:游戏大厅 / 一起玩房间 / 对战详情 / 桌面游戏信息页仍保留正常外壳导航。
const MOBILE_GAME_PREFIXES = [
  '/games/petlink',
  '/games/sudoku',
  '/games/embermoon',
  '/games/arrow-escape',
  '/games/huarong',
  '/games/2048',
  '/games/minesweeper',
  '/games/cards',
  '/games/tetris',
  '/games/chinese-checkers',
  '/games/gomoku',
  '/games/eight-ball',
  '/games/snake',
  '/games/mahjong',
  '/games/mahjong3d',
  '/games/ludo',
  '/games/doudizhu',
  '/games/guandan',
  '/games/baohuang',
  '/games/gouji',
  '/games/play',
  '/games/web',
  '/games/embed',
  // 工具箱里的两个播放器本质也是游戏(模拟器 / Flash)
  '/tools/gba',
  '/tools/flash',
]

export function isMobileGamePath(path) {
  if (!path) return false
  // /games/mahjong 不能连带吃掉 /games/mahjong3d 之外的兄弟路由;前缀逐条比较即可,
  // 这里只额外排除信息页与大厅(它们前缀不同,本来就不会命中,写出来方便后来者看懂边界)。
  if (path === '/games' || path === '/games/room' || path.startsWith('/games/room/') || path === '/games/match') return false
  return MOBILE_GAME_PREFIXES.some((prefix) => path === prefix || path.startsWith(`${prefix}/`) || path.startsWith(`${prefix}?`))
}

// 精确路径 → 页头标题 i18n 键
const PAGE_TITLE_KEYS = {
  '/blog': 'blog.title',
  '/diary': 'diary.title',
  '/album': 'album.title',
  '/anniversary': 'anniversary.title',
  '/announcement': 'announcement.title',
  '/notification': 'nav.notifications',
  '/shared': 'shared.title',
  '/share': 'shareInbox.title',
  '/health': 'settings.cat.health',
  '/settings/health/import': 'device.healthImportTitle',
  '/cinema': 'cinema.title',
  '/music': 'music.title',
  '/member': 'member.title',
  '/points': 'points.title',
  '/achievements': 'achievements.title',
  '/task': 'task.title',
  '/reminder': 'reminder.title',
  '/plan': 'schedule.title',
  '/wish': 'wish.title',
  '/book': 'book.title',
  '/chat': 'chat.title',
  '/tree': 'tree.title',
  '/item': 'mobile.title.item',
  '/kitchen': 'kitchen.title',
  '/touch': 'touch.title',
  '/library': 'library.title',
  '/settings': 'settings.title',
  '/ops': 'mobile.title.ops',
  '/vault': 'vault.title',
  '/login': 'mobile.title.login',
  '/app': appleInstallPlatform() ? 'settings.health.appDownload' : 'androidApp.title',
  '/recycle': 'recycle.title',
  '/iot': 'iot.title',
  '/weather': 'weatherPage.title',
  '/storage/files': 'storage.title',
  '/storage/baidu/callback': 'storage.baidu.cbTitle',
  '/tools': 'tools.title',
  '/tools/pdf': 'tools.pdf.title',
  '/tools/world-time': 'tools.worldTime.title',
  '/tools/almanac': 'tools.almanac.title',
  '/tools/markdown': 'tools.markdown.title',
  '/games': 'games.title',
  '/help': 'help.title',
  '/reset-password': 'passwordReset.resetTitle',
}

// 表单路径判据:新建与编辑的路由分别是 .../edit/:id? 与 .../new(菜谱),两者都该显示「编辑/新建」类标题。
// 原先只判 includes('/edit/')(带尾斜杠),新建时路径是 .../edit 或 .../new,标题会错显成详情页
const isFormPath = (path) => /(^|\/)(edit|new)(\/|$)/.test(path)

// 带子路由的路径前缀规则:按数组顺序取首个命中(与原先 if 链同序),表单态与详情态文案不同
const PREFIX_TITLE_RULES = [
  { prefix: '/n/', key: () => 'touch.title' },
  { prefix: '/blog/', key: (p) => (isFormPath(p) ? 'mobile.title.blogEdit' : 'mobile.title.blogDetail') },
  { prefix: '/diary', key: (p) => (isFormPath(p) ? 'mobile.title.diaryWrite' : 'diary.title') },
  { prefix: '/album/', key: () => 'mobile.title.albumDetail' },
  { prefix: '/library/', key: (p) => (isFormPath(p) ? 'mobile.title.bookEdit' : 'mobile.title.bookDetail') },
  { prefix: '/kitchen/recipe/', key: (p) => (isFormPath(p) ? 'mobile.title.recipeEdit' : 'mobile.title.recipeDetail') },
  { prefix: '/kitchen/ingredients', key: () => 'mobile.title.ingredients' },
  { prefix: '/cinema/', key: () => 'mobile.title.cinemaDetail' },
  { prefix: '/health/shared/', key: () => 'settings.cat.health' },
  { prefix: '/tools/loan', key: () => 'mobile.title.loan' },
  { prefix: '/tools/hash', key: () => 'tools.hash.title' },
  { prefix: '/tools/generator', key: () => 'tools.generator.title' },
  { prefix: '/tools/time', key: () => 'tools.time.title' },
  { prefix: '/tools/regex', key: () => 'tools.regex.title' },
  { prefix: '/tools/text', key: () => 'tools.text.title' },
  { prefix: '/tools/ops', key: () => 'tools.ops.title' },
  { prefix: '/tools/image', key: () => 'tools.image.title' },
  { prefix: '/tools/file', key: () => 'tools.file.title' },
  { prefix: '/tools/jwt', key: () => 'tools.jwt.title' },
  { prefix: '/tools/color', key: () => 'tools.color.title' },
  { prefix: '/tools/unit', key: () => 'tools.unit.title' },
  { prefix: '/tools/mindmap', key: () => 'tools.mindmap.title' },
  { prefix: '/tools/ai-playground', key: () => 'tools.aiPlayground.title' },
  { prefix: '/tools/light-lab', key: () => 'lightLab.title' },
  { prefix: '/tools/flash', key: () => 'tools.flash.title' },
  { prefix: '/tools/gba', key: () => 'tools.gba.title' },
  { prefix: '/games/petlink', key: () => 'games.petlink.title' },
  { prefix: '/games/chinese-checkers', key: () => 'games.chineseCheckers.title' },
  { prefix: '/games/gomoku', key: () => 'games.gomoku.title' },
  { prefix: '/games/eight-ball', key: () => 'games.eightBall.title' },
  { prefix: '/games/sudoku', key: () => 'games.sudoku.title' },
  { prefix: '/games/embermoon', key: () => 'games.embermoon.title' },
  { prefix: '/games/arrow-escape', key: () => 'games.arrowEscape.title' },
  { prefix: '/games/huarong', key: () => 'games.huarong.title' },
  { prefix: '/games/2048', key: () => 'games.g2048.title' },
  { prefix: '/games/match/', key: () => 'games.title' },
  { prefix: '/games/room/', key: () => 'games.title' },
  { prefix: '/games/play', key: () => 'games.title' },
  { prefix: '/games/web', key: () => 'games.title' },
]

// 路由路径 → 页头标题 i18n 键;无匹配(独立产品页 /wallpaper、/kada、/bit-pouch 与未适配页)返回空串,页头只显示返回按钮
export function mobileHeaderTitleKey(path) {
  if (!path) return ''
  const hit = PREFIX_TITLE_RULES.find((rule) => path.startsWith(rule.prefix))
  if (hit) return hit.key(path)
  return PAGE_TITLE_KEYS[path] || ''
}
