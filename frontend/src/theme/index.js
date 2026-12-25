// 主题系统:两轴矩阵——主题(theme,装修风格)× 晨暮(mode,时间光照档)
// 主题注册表与晨暮两档独立，外观设置与浏览器主题色共用此目录。
// 应用方式:html.theme-{id} + html.dark(=dusk,驱动 Element Plus 暗色 css-vars)
// 持久化 key 沿用 'ihomy-theme',做旧 {dark, autoMode} → {theme, mode, autoMode} 迁移

import dawnWindowMark from '@/assets/brand/ihomy-window-96.png'
import duskWindowMark from '@/assets/brand/ihomy-window-dark-96.png'

export const THEME_STORAGE_KEY = 'ihomy-theme'

export function windowMarkForMode(mode) {
  return mode === 'dusk' ? duskWindowMark : dawnWindowMark
}

export const THEMES = {
  warm: {
    id: 'warm',
    label: { zh: '暖居', en: 'Warm Dwelling' },
    meta: { dawn: '#F1E7D6', dusk: '#241A12' },
  },
  guangchen: {
    id: 'guangchen',
    label: { zh: '光尘', en: 'Light & Dust' },
    meta: { dawn: '#EDE4D3', dusk: '#0F1A2E' },
  },
  liquid: {
    id: 'liquid',
    label: { zh: '流动玻璃', en: 'Liquid Glass' },
    meta: { dawn: '#DCE8FA', dusk: '#0B1424' },
  },
  // 窗边主题已下线:只留条目给遗留样式(html.theme-window)与旧偏好识别,不再出现在主题选择里
  window: {
    id: 'window',
    label: { zh: '窗边', en: 'By the Window' },
    meta: { dawn: '#F5F2E9', dusk: '#262824' },
  },
}

export const THEME_IDS = Object.keys(THEMES)

// 可选主题(主题卡与壁纸页主题栏都只列这份);窗边已下线,旧偏好加载时回落到暖居
export const SELECTABLE_THEME_IDS = ['warm', 'guangchen', 'liquid']

export const DEFAULT_THEME = { theme: 'warm', mode: 'dawn', autoMode: true }

// 旧格式迁移:{dark, autoMode} → {theme, mode, autoMode}
function migrate(raw) {
  if (raw && (raw.theme || raw.mode)) return raw
  return {
    theme: 'warm',
    mode: raw?.dark ? 'dusk' : 'dawn',
    autoMode: raw?.autoMode ?? true,
  }
}

export function loadTheme() {
  try {
    const raw = localStorage.getItem(THEME_STORAGE_KEY)
    if (!raw) return { ...DEFAULT_THEME }
    const m = migrate(JSON.parse(raw))
    if (!SELECTABLE_THEME_IDS.includes(m.theme)) m.theme = DEFAULT_THEME.theme
    if (m.mode !== 'dawn' && m.mode !== 'dusk') m.mode = DEFAULT_THEME.mode
    return { ...DEFAULT_THEME, ...m }
  } catch {
    return { ...DEFAULT_THEME }
  }
}

// —— 晨暮切换扫光(暖居专属):克隆旧主题整页 DOM 为幕布,方向性柔和蒙版从一侧划到另一侧露出新主题 ——
// 太阳方位角/高度角上下文,由 useSunLight 每次刷新场景时写入(模块级单例,跨 store/composable 共享)
let _sun = { azimuth: 180, altitude: 0, isNight: true }
export function setSunContext(ctx) {
  if (!ctx || ctx.azimuth == null) return
  _sun = { azimuth: ctx.azimuth, altitude: ctx.altitude ?? 0, isNight: !!ctx.isNight }
}

// 上次已应用状态(区分「首次加载」与「真实切换」,首次不扫光)
let _current = null

// 计算「晨→暮」暗色扫过方向(单位向量,屏幕坐标 y 向下)
// 规则:暗色沿「垂直于光束」的方向扫过,取「暮光从下往上蔓延」的一侧——
//   上午~正午(太阳在东/正南)向右上扫;下午(太阳在西)向左上扫;正午纯水平向右;夜晚无定向光默认水平向右。
//   (方位角约定 90=东/180=南/270=西,与 windowLight.sourceX 东左西右一致)
function sweepVector(sun) {
  if (sun.isNight) return { dx: 1, dy: 0 }
  const az = sun.azimuth
  const bx = -Math.max(-1, Math.min(1, (az - 180) / 90)) // 上午>0、正午=0、下午<0
  const by = Math.max(0, Math.sin(((sun.altitude || 0) * Math.PI) / 180)) // 高度角→光束向下分量 0..1
  const dx = bx >= 0 ? by : -by
  const dy = bx >= 0 ? -bx : bx
  const len = Math.hypot(dx, dy) || 1
  return { dx: dx / len, dy: dy / len }
}

// 克隆当前(旧主题)整页 DOM 为「旧主题幕布」,冻结旧主题 CSS 变量与滚动位置;
// 之后蒙版软边从一侧划到另一侧,划过去的地方露出(已切换的)新主题,未划到的仍是旧主题的真实渲染。
function cloneOldTheme(root) {
  const overlay = document.createElement('div')
  overlay.className = 'theme-sweep-old'
  overlay.inert = true

  const app = document.getElementById('app')
  const clone = app ? app.cloneNode(true) : null
  if (clone) {
    clone.removeAttribute('id')
    overlay.appendChild(clone)
  }

  // 冻结旧主题 CSS 变量:把 html 当前所有 --* 计算值内联到幕布,后代 var() 不再跟随 html 类切换
  const cs = getComputedStyle(root)
  for (let i = 0; i < cs.length; i++) {
    const name = cs[i]
    if (name.startsWith('--')) overlay.style.setProperty(name, cs.getPropertyValue(name))
  }
  // 幕布底色:旧主题背景色(克隆 #app 本身透明,需自铺底色遮住 html 背景)
  const oldBg = cs.getPropertyValue('--color-bg').trim() || '#F1E7D6'
  overlay.style.background = oldBg

  document.body.appendChild(overlay)
  if (app && clone) copyScroll(app, clone)
  return overlay
}

// 克隆 DOM 不保留内部容器的滚动位置,需按结构一一回填(否则滚动页切换时旧主题会跳到顶部)
function copyScroll(orig, clone) {
  const ow = document.createTreeWalker(orig, NodeFilter.SHOW_ELEMENT)
  const cw = document.createTreeWalker(clone, NodeFilter.SHOW_ELEMENT)
  let o = ow.currentNode
  let c = cw.currentNode
  while (o && c) {
    if (o.scrollTop || o.scrollLeft) {
      c.scrollTop = o.scrollTop
      c.scrollLeft = o.scrollLeft
    }
    o = ow.nextNode()
    c = cw.nextNode()
  }
}

function beginModeSweep(root, prevDusk) {
  const toDusk = !prevDusk // true=晨→暮(暗色扫入),false=暮→晨(亮色扫入)
  const dir = sweepVector(_sun)
  const vx = toDusk ? dir.dx : -dir.dx // 扫光前进方向(新主题从该侧露出来)
  const vy = toDusk ? dir.dy : -dir.dy
  // 蒙版渐变轴:0%(透明=新主题已露出)在扫光来向一侧,100%(不透明=旧主题未划到)在前进方向一侧。
  // CSS linear-gradient 角度:0deg=向上/90deg=向右/180deg=向下/270deg=向左,故 angle=atan2(vx, -vy)。
  const angle = (Math.atan2(vx, -vy) * 180) / Math.PI
  const grad = `linear-gradient(${angle}deg, rgba(0,0,0,0) 0%, rgba(0,0,0,0) calc(var(--sweep-p) - 8%), #000 calc(var(--sweep-p) + 8%), #000 100%)`

  const overlay = cloneOldTheme(root)
  overlay.style.webkitMask = `${grad} no-repeat center / 100% 100%`
  overlay.style.mask = `${grad} no-repeat center / 100% 100%`
  overlay.style.setProperty('--sweep-p', '-10%')
  void overlay.offsetWidth // 提交起点值(--sweep-p 初值为 -150%,幕布已布局时须强制一次重排,否则过渡从 -150% 起跑)

  // 扫光期间禁 html/body/#app 的 1s 颜色过渡(否则与幕布交叉淡入打架)
  root.classList.add('theme-sweeping')

  return () => {
    let done = false
    const cleanup = () => {
      if (done) return
      done = true
      overlay.remove()
      root.classList.remove('theme-sweeping')
    }
    const travelMs = 1700
    try {
      overlay.style.transition = `--sweep-p ${travelMs}ms cubic-bezier(.4,0,.2,1)`
      // 先提交起点,下一帧再切到终点触发过渡(--sweep-p 已用 @property 注册为可过渡)
      requestAnimationFrame(() =>
        requestAnimationFrame(() => {
          overlay.style.setProperty('--sweep-p', '110%')
        }),
      )
    } catch {
      cleanup()
      return
    }
    // 只认幕布自身的 --sweep-p 过渡结束(transitionend 会从后代冒泡,别让首次气泡提前清掉幕布)
    const onEnd = (e) => {
      if (e.target !== overlay || e.propertyName !== '--sweep-p') return
      overlay.removeEventListener('transitionend', onEnd)
      cleanup()
    }
    overlay.addEventListener('transitionend', onEnd)
    setTimeout(cleanup, travelMs + 300) // 兜底清理(过渡异常/被中断时)
  }
}

// persist=false:只接管 html 类与 theme-color,不写站点偏好(独立产品页用自己的偏好时用,如壁纸页)
// sweep=false:首次接管时不做晨暮扫光(此时页面还没铺好,幕布只会白闪一下)
export function applyTheme(state, { persist = true, sweep = true } = {}) {
  const t = { ...DEFAULT_THEME, ...state }
  const root = document.documentElement
  const nextDusk = t.mode === 'dusk'
  const prevDusk = _current ? _current.mode === 'dusk' : null
  const isModeChange = prevDusk != null && prevDusk !== nextDusk
  const withinWarm = _current && _current.theme === 'warm' && t.theme === 'warm'

  // 暖居内晨↔暮切换:切类前克隆旧主题整页为幕布,切类后蒙版扫光露出新主题
  const finishSweep = sweep && isModeChange && withinWarm ? beginModeSweep(root, prevDusk) : null

  root.classList.remove(...THEME_IDS.map((id) => 'theme-' + id))
  root.classList.add('theme-' + t.theme)
  root.classList.toggle('theme-auto-mode', t.autoMode)
  root.classList.toggle('dark', nextDusk)
  const meta = document.querySelector('meta[name="theme-color"]')
  if (meta) meta.setAttribute('content', THEMES[t.theme].meta[t.mode])
  if (persist) localStorage.setItem(THEME_STORAGE_KEY, JSON.stringify(t))
  _current = { ...t }

  if (finishSweep) finishSweep()
  return t
}

export function initTheme() {
  return applyTheme(loadTheme())
}
