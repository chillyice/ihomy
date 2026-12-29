// 导航共享数据与纯逻辑:首页模块(sys_home_module)→ 导航分组 的单一数据源。
// AppSidebar(光尘/默认主题)、WarmLayout(暖居主题)、MobileMoreGrid(移动端)三处渲染共用,
// 未来新增主题或导航样式时,只需写自己的渲染层,复用这里的数据与分组规则。
// 新增功能模块时,只需在 NAV_PATHS 加一行 code→路由,三端自动同步。
import { isChildAllowedPath } from './displayMode'
import {
  Document,
  Notebook,
  Picture,
  Calendar,
  VideoPlay,
  Headset,
  Trophy,
  Medal,
  Aim,
  AlarmClock,
  List,
  Star,
  Wallet,
  Share,
  User,
  Box,
  MapLocation,
  ChatDotRound,
  Food,
  PriceTag,
  Reading,
  Setting,
  Monitor,
  Tools,
  Sunny,
  Lock,
  MagicStick,
  QuestionFilled,
  Promotion,
  Delete,
  FirstAidKit,
} from '@element-plus/icons-vue'

// code → 路由路径(后端 sys_home_module.code 为字符串标识)
// 注意:照片瀑布(cascade)已并入相册页内视图,不再是独立模块,故此处无其映射(旧链接由路由重定向兜底)
export const NAV_PATHS = {
  blog: '/blog',
  diary: '/diary',
  album: '/album',
  anniversary: '/anniversary',
  cinema: '/cinema',
  music: '/music',
  member: '/member',
  points: '/points',
  achievement: '/achievements',
  task: '/task',
  reminder: '/reminder',
  plan: '/plan',
  wish: '/wish',
  book: '/book',
  chat: '/chat',
  tree: '/tree',
  item: '/item',
  kitchen: '/kitchen',
  touch: '/touch',
  library: '/library',
  settings: '/settings',
  ops: '/ops',
  storage: '/storage/files',
  tools: '/tools',
  games: '/games',
  vault: '/vault',
  health: '/health',
  iot: '/iot',
  help: '/help',
  announcement: '/announcement',
  recycle: '/recycle',
}

// code → 图标组件(Element Plus 线性图标,统一风格)
export const ICON_MAP = {
  blog: Document,
  diary: Notebook,
  album: Picture,
  anniversary: Calendar,
  cinema: VideoPlay,
  music: Headset,
  points: Trophy,
  achievement: Medal,
  task: Aim,
  reminder: AlarmClock,
  plan: List,
  wish: Star,
  book: Wallet,
  tree: Share,
  member: User,
  storage: Box,
  item: MapLocation,
  chat: ChatDotRound,
  kitchen: Food,
  touch: PriceTag,
  library: Reading,
  settings: Setting,
  ops: Monitor,
  tools: Tools,
  weather: Sunny,
  games: Aim,
  vault: Lock,
  health: FirstAidKit,
  iot: MagicStick,
  help: QuestionFilled,
  announcement: Promotion,
  recycle: Delete,
}
export const iconComp = (code) => ICON_MAP[code] || Document

// 分组顺序 + 中文名(相册 album 已并入 content,不单独成组)
// family 组(V10.85):物品定位/家庭公告/智能家居 从生活组拆出,固定排在生活之后;
// 工具箱(V12.23)归回生活组殿后(sort_order 17 仍是生活组内最大);
// member(V10.93)并入 family 组成为组内第一位,「成员(social)」分组随之取消。
// 只在此处登记顺序与名称,三端(sidebar/暖居/移动端)自动同步
export const NAV_GROUP_ORDER = ['content', 'life', 'family', 'system']
export const CATEGORY_LABELS = { content: '内容', life: '生活', family: '家庭', system: '系统' }
export const categoryLabel = (cat) => CATEGORY_LABELS[cat] || '功能'

// album 归入 content;历史 social(成员组)归入 family,避免自定义模块仍停在旧分类时整组消失;空分类兜底 life
const normalizeCategory = (cat) => (cat === 'album' ? 'content' : cat === 'social' ? 'family' : cat || 'life')

// 原始模块 → 扁平导航项:过滤无路径映射/停用模块,追加「设置」+「运维管理」虚拟入口,按 sortOrder 升序。
// 不做儿童模式与功能开关过滤——那两个是「给谁看」的策略,留给 buildNavItems / buildFeatureCatalog。
function rawNavItems(modules, { hasOps = false } = {}) {
  const list = (modules || [])
    .filter((m) => NAV_PATHS[m.code] && m.enabled !== 0)
    .map((m) => ({
      code: m.code,
      title: m.title,
      path: NAV_PATHS[m.code] || m.path,
      category: m.category || 'life',
      sortOrder: m.sortOrder ?? 99,
    }))
  list.push({ code: 'settings', title: '设置', path: '/settings', category: 'system', sortOrder: 90 })
  // 帮助:与设置/运维同为不入 sys_home_module 的虚拟入口(标题同样写死,nav 现状即如此)
  list.push({ code: 'help', title: '帮助', path: '/help', category: 'system', sortOrder: 92 })
  // 天气:同样不入 sys_home_module。此前桌面靠侧栏迷你天气/首页天气卡片进入,移动端无任何入口,
  // 手机上等于「有页面但到不了」。sortOrder 15 落在 vault(14) 与 chat(16) 之间,不破「工具箱殿后」;
  // health(V12.89)模块行同为 15 且先入列表,实际顺序为 保险箱 → 健康 → 天气 → 聊天室。
  list.push({ code: 'weather', title: '天气', path: '/weather', category: 'life', sortOrder: 15 })
  if (hasOps) list.push({ code: 'ops', title: '运维管理', path: '/ops', category: 'system', sortOrder: 95 })
  return list.sort((a, b) => a.sortOrder - b.sortOrder)
}

// 导航项:过滤无路径映射/停用模块,追加虚拟入口,再按「给谁看」过滤。
// hasOps:是否展示运维管理(拥有 ops:view 权限)。child:儿童模式下只留白名单入口(与路由守卫同一口径)。
// isVisible(code):功能开关判定(见 composables/useFeatureGates),不传=全部可见。
export function buildNavItems(modules, { hasOps = false, child = false, isVisible = null } = {}) {
  return rawNavItems(modules, { hasOps }).filter((m) => (!child || isChildAllowedPath(m.path)) && (!isVisible || isVisible(m.code)))
}

// 设置页「功能开关」的完整功能清单:与导航同源,不看当前可见性(关掉的功能也要能改回来)。
// 不含「设置」自身与运维入口(运维属角色权限,不该被本机开关影响)。
export function buildFeatureCatalog(modules, { hasOps = false } = {}) {
  return rawNavItems(modules, { hasOps }).filter((m) => m.code !== 'settings' && m.code !== 'ops')
}

// 扁平导航项 → 按 category 分组(顺序 NAV_GROUP_ORDER),每组 { category, label, items }
export function groupNavItems(items) {
  const groups = {}
  for (const m of items) {
    const cat = normalizeCategory(m.category)
    if (!groups[cat]) groups[cat] = []
    groups[cat].push(m)
  }
  return NAV_GROUP_ORDER.filter((c) => groups[c] && groups[c].length).map((c) => ({
    category: c,
    label: CATEGORY_LABELS[c] || '功能',
    items: groups[c],
  }))
}

// 便捷入口:原始模块 → 分组导航(无需二次加工的主题直接渲染用)
export function buildNavGroups(modules, options) {
  return groupNavItems(buildNavItems(modules, options))
}

// 路由高亮:当前路径是否命中该导航项(首页 '/' 单独判断,其余前缀匹配)
export const isActive = (path, route) => (path === '/' ? route.path === '/' : route.path.startsWith(path))
