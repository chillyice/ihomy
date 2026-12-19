// 天气→AI 生图背景:生成/缓存/落库(家庭级 7 天缓存),供首页卡 + 暖居全屏氛围背景使用
// 当前天气无图时回退「上次生成的最后一张」(本机缓存 → 家庭「AI 生图」相册),避免背景留白
// 首页(Home.vue)与暖居外壳(WarmLayout)同源(同一缓存键,家庭内去重)
import { ref } from 'vue'
import { aiApi, albumApi, photoApi } from '@/api'
import { useUserStore } from '@/stores/user'
import { readWeatherBgConfig, rememberWeatherArtwork, weatherArtwork } from '@/utils/weatherBackground'

const FEATURE = 'WEATHER_IMAGE'
const CACHE_KEY = 'ihomy:weather-bg:v1'
const ALBUM_NAME = 'AI 生图'
// 同一页面内首页、外壳与屏保可能同时取图，共享生成及入册操作。
const pending = new Map()

// 本机缓存治理:data: URL(内联图,体积大)只留内存不落盘;条目上限 + 最长保留期,写入前裁剪
const CACHE_MAX = 12
const CACHE_MAX_AGE = 30 * 86400000
// 兜底图年龄上限:本机缓存比它更旧时就改要家庭「AI 生图」相册的最新一张,
// 避免某台设备长期抢不到生成窗口时一直挂着自己几周前那张
const FALLBACK_MAX_AGE = 12 * 3600000
const isPersistable = (e) => Boolean(e && e.url && !/^data:/i.test(e.url))

// 写本机缓存:data: URL 跳过;裁剪过期/超量条目;配额超限删最旧一条重试一次
const writeCache = (key, url) => {
  if (/^data:/i.test(url)) return
  try {
    const now = Date.now()
    const cache = JSON.parse(localStorage.getItem(CACHE_KEY) || '{}')
    cache[key] = { url, ts: now }
    const kept = Object.entries(cache)
      .filter(([, e]) => isPersistable(e) && now - e.ts < CACHE_MAX_AGE)
      .sort((a, b) => b[1].ts - a[1].ts)
      .slice(0, CACHE_MAX)
    try {
      localStorage.setItem(CACHE_KEY, JSON.stringify(Object.fromEntries(kept)))
    } catch {
      // 配额超限:丢最旧一条再试一次
      if (kept.length > 1) localStorage.setItem(CACHE_KEY, JSON.stringify(Object.fromEntries(kept.slice(0, -1))))
      else localStorage.removeItem(CACHE_KEY)
    }
  } catch {}
}

// 兜底:本机缓存里最新的天气图条目(优先当前城市,其次任意城市);不判过期,由调用方决定能否直接用
const latestCachedEntry = (w) => {
  try {
    const cache = JSON.parse(localStorage.getItem(CACHE_KEY) || '{}')
    const city = w?.city || ''
    let same = null
    let any = null
    for (const k in cache) {
      const e = cache[k]
      if (!isPersistable(e)) continue
      if (city && k.startsWith(city + '|') && (!same || e.ts > same.ts)) same = e
      if (!any || e.ts > any.ts) any = e
    }
    return same || any || null
  } catch {
    return null
  }
}

/** 本机兜底图够不够新(够新就直接用,否则去问家庭相册的最新一张) */
const isFresh = (e) => Boolean(e) && Date.now() - e.ts < FALLBACK_MAX_AGE

// 兜底:家庭「AI 生图」相册的最新一张(跨设备持久;本机缓存为空或过旧时兜底)。
// 会话内缓存 5 分钟——别的设备新出的图过一会儿也能跟上;请求失败则重置,允许下次调用重试
let lastAlbumPromise = null
let lastAlbumAt = 0
const ALBUM_CACHE_TTL = 5 * 60000
const lastFromAlbum = () => {
  if (lastAlbumPromise && Date.now() - lastAlbumAt < ALBUM_CACHE_TTL) return lastAlbumPromise
  lastAlbumAt = Date.now()
  lastAlbumPromise = (async () => {
    try {
      const albums = await albumApi.list()
      const found = (albums || []).find((a) => a.name === ALBUM_NAME)
      return found?.cover || ''
    } catch {
      lastAlbumPromise = null
      return ''
    }
  })()
  return lastAlbumPromise
}

// 「上次生成的最后一张图」:当前天气没图可展示时回退用它(本机缓存 → 家庭相册)
export async function lastWeatherBgUrl(w, isLoggedIn) {
  const entry = latestCachedEntry(w)
  if (isFresh(entry)) return entry.url
  if (!isLoggedIn) return entry?.url || ''
  const fromAlbum = await lastFromAlbum()
  return fromAlbum || entry?.url || ''
}

export function useWeatherBg() {
  const weatherBg = ref('')
  let latestLoad = 0
  const userStore = useUserStore()
  let aiStatusChecked = false
  let aiImageAvail = false
  let albumPromise = null

  // 落库文件名:城市-日期-上下午-时间(如 济南-2026-09-13-下午-17:30,冒号由后端落盘时归一为 _)
  const weatherImageName = (city) => {
    const d = new Date()
    const pad = (n) => String(n).padStart(2, '0')
    const c = city || '未知城市'
    const date = `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
    const ampm = d.getHours() < 12 ? '上午' : '下午'
    const time = `${pad(d.getHours())}:${pad(d.getMinutes())}`
    return `${c}-${date}-${ampm}-${time}`
  }

  const ensureAlbum = () => {
    if (albumPromise) return albumPromise
    albumPromise = (async () => {
      try {
        const albums = await albumApi.list()
        const found = (albums || []).find((a) => a.name === ALBUM_NAME)
        if (found) return found.id
        const created = await albumApi.create({ name: ALBUM_NAME, type: 'private' })
        return created.id
      } catch {
        albumPromise = null
        return null
      }
    })()
    return albumPromise
  }

  const generate = async (w, cfg, artwork) => {
    const { prompt, key } = artwork
    if (!aiStatusChecked) {
      aiImageAvail = !!(await aiApi.status())?.weatherImage?.available
      aiStatusChecked = true
    }
    if (!aiImageAvail) return ''
    const res = await aiApi.image({ prompt, size: cfg.size, watermark: cfg.watermark === true }, FEATURE)
    const first = res?.[0] || {}
    let url = first.url || (first.b64_json ? 'data:image/png;base64,' + first.b64_json : '')
    if (!url) return ''
    // 冷却命中时服务端回的是家里最新一张(带 cached 标记):直接展示,不再入册、不写本机缓存,
    // 这样下次加载还会去要家庭最新的一张,别把别人生成的图错记成本机这个天气键的缓存
    if (first.cached) return url
    rememberWeatherArtwork(artwork)
    const albumId = await ensureAlbum()
    if (albumId && (/^https?:\/\//i.test(url) || /^data:/i.test(url))) {
      try {
        // 相册描述限 255 字；完整提示词只发给模型。
        const description = [w.city, w.text, cfg.sceneTheme === 'custom' && cfg.scene].filter(Boolean).join(' · ').slice(0, 255)
        const photos = await photoApi.saveFromUrl(albumId, { url, name: weatherImageName(w.city), description })
        url = photos?.[0]?.url || url
      } catch {}
    }
    writeCache(key, url)
    return url
  }

  const load = async (w) => {
    const seq = ++latestLoad
    const cfg = readWeatherBgConfig()
    if (!cfg.enabled) {
      weatherBg.value = ''
      return
    }
    // 无天气数据:有「上次生成的最后一张」就顶上,不留白
    if (!w) {
      if (!weatherBg.value) {
        const url = await lastWeatherBgUrl(null, userStore.isLoggedIn)
        if (seq === latestLoad) weatherBg.value = url
      }
      return
    }
    const artwork = weatherArtwork(w, cfg)
    const { key } = artwork
    const ttl = Math.max(1, cfg.refreshDays ?? 7) * 86400000
    // 当前天气状态有缓存且在保鲜期内:直接命中
    try {
      const cache = JSON.parse(localStorage.getItem(CACHE_KEY) || '{}')
      const hit = cache[key]
      if (hit && Date.now() - hit.ts < ttl) {
        weatherBg.value = hit.url
        return
      }
    } catch {}
    // 当前天气无图:先回退「上次生成的最后一张」,避免生成期间/失败时背景留白。
    // 本机缓存同步顶上;缓存过旧或为空时异步取家庭相册最新一张(跨设备),不阻塞生成
    if (!weatherBg.value) {
      const entry = latestCachedEntry(w)
      if (entry) weatherBg.value = entry.url
      if (!isFresh(entry) && userStore.isLoggedIn)
        lastWeatherBgUrl(w, true).then((u) => {
          if (seq === latestLoad && u && u !== weatherBg.value) weatherBg.value = u
        })
    }
    if (!userStore.isLoggedIn) return
    const requestKey = JSON.stringify([userStore.userInfo?.familyId, key])
    try {
      if (!pending.has(requestKey)) {
        pending.set(
          requestKey,
          generate(w, cfg, artwork).finally(() => pending.delete(requestKey)),
        )
      }
      const url = await pending.get(requestKey)
      if (seq === latestLoad && url) weatherBg.value = url
    } catch {
      // 本机或家庭相册的兜底图继续展示，下次加载可重试。
    }
  }

  return { weatherBg, load }
}
