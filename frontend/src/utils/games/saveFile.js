// 小游戏存档整包导出/导入:把 `ihomy:games:*` 这些 localStorage 键收成一个 JSON 文件,换设备/清缓存前可备份。
// 只做纯函数与结构校验,真正的 localStorage 由页面传入(单测在 node 环境跑)。
// 覆盖范围:本机小游戏进度(2048 各尺寸、数独、纸牌三桌、扫雷、俄罗斯方块、贪吃蛇、连连看、五子棋/跳棋等);
// 模拟器存档在服务器 `/game/{id}/saves`、小院慢生活存档在服务端,都不在这个文件里。

export const SAVE_FILE_APP = 'ihomy'
export const SAVE_FILE_KIND = 'ihomy-mini-games-save'
export const SAVE_FILE_VERSION = 1
export const SAVE_KEY_PREFIX = 'ihomy:games:'
/** 单份存档文件上限(JSON 字节数):最大档是数独 + 2048 多尺寸,正常远低于此值 */
export const SAVE_MAX_BYTES = 3 * 1024 * 1024
/** 键数上限:防止误导入超大文件把 localStorage 撑满(浏览器配额约 5MB) */
export const SAVE_MAX_KEYS = 300

/**
 * 不随存档走的键:
 * - 一起玩房间临时状态按「房间 id + 成员 id」分桶,导入别处的旧行只会让房间页认到别人的残局;
 * - 首页分类记忆与牌桌模式是界面偏好,不属于「进度」,换机后各端自己记就好。
 */
const SKIP_PATTERNS = [/^ihomy:games:eight-ball:room:/, /^ihomy:games:cat:/, /^ihomy:games:cards:mode:/, /^ihomy:games:lastRoomGame$/]

// 新游戏按成员隔离。旧设备存档不带 member 段，继续按原规则处理。
const MEMBER_PREFIX = SAVE_KEY_PREFIX + 'member:'
export const memberSavePrefix = (id) => MEMBER_PREFIX + id + ':'

function isSkipped(key, memberId) {
  if (key.startsWith(MEMBER_PREFIX)) return memberId == null || !key.startsWith(memberSavePrefix(memberId))
  return SKIP_PATTERNS.some((re) => re.test(key))
}

/** 页面可用的 localStorage;隐私模式/被禁用时返回 null(调用方当没存档处理) */
export function saveStorage() {
  try {
    const s = globalThis.localStorage
    if (s && typeof s.getItem === 'function' && typeof s.setItem === 'function') return s
  } catch (e) {
    // Storage may be disabled.
  }
  return null
}

/** 收集要进存档的键(已排序,跳过界面偏好与房间临时态) */
export function listSaveKeys(storage, memberId) {
  if (!storage || typeof storage.key !== 'function' || !Number.isInteger(storage.length)) return []
  const keys = []
  for (let i = 0; i < storage.length; i += 1) {
    const key = storage.key(i)
    if (typeof key !== 'string' || !key.startsWith(SAVE_KEY_PREFIX)) continue
    if (isSkipped(key, memberId)) continue
    keys.push(key)
  }
  return keys.sort()
}

/** 打包成存档文件对象;没有可导出的键时返回 null */
export function buildSaveFile({ storage, memberId, now = Date.now(), appVersion = '' } = {}) {
  const keys = {}
  for (const key of listSaveKeys(storage, memberId)) {
    const value = storage.getItem(key)
    if (typeof value === 'string') keys[key] = value
  }
  const count = Object.keys(keys).length
  if (!count) return null
  const file = {
    app: SAVE_FILE_APP,
    kind: SAVE_FILE_KIND,
    version: SAVE_FILE_VERSION,
    exportedAt: new Date(now).toISOString(),
    keys,
  }
  if (appVersion) file.appVersion = appVersion
  return { file, count }
}

/** 下载文件名:ihomy-mini-games-20261129-2310.json */
export function saveFileName(now = Date.now()) {
  const d = new Date(now)
  const pad = (n) => String(n).padStart(2, '0')
  return `ihomy-mini-games-${d.getFullYear()}${pad(d.getMonth() + 1)}${pad(d.getDate())}-${pad(d.getHours())}${pad(d.getMinutes())}.json`
}

const byteLength = (text) => {
  if (typeof TextEncoder === 'function') return new TextEncoder().encode(text).length
  return text.length
}

const fail = (reason) => ({ ok: false, reason })

/**
 * 解析导入的文本。失败原因用码返回,文案由页面按 i18n 出:
 * EMPTY / TOO_LARGE / NOT_JSON / NOT_SAVE_FILE / BAD_VERSION / NO_KEYS / TOO_MANY_KEYS
 * 只收 `ihomy:games:` 前缀且值为字符串的键,别的一概不写。
 */
export function parseSaveFile(text, memberId) {
  if (typeof text !== 'string' || !text.trim()) return fail('EMPTY')
  if (byteLength(text) > SAVE_MAX_BYTES) return fail('TOO_LARGE')
  let raw
  try {
    raw = JSON.parse(text)
  } catch (e) {
    return fail('NOT_JSON')
  }
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return fail('NOT_JSON')
  if (raw.app !== SAVE_FILE_APP || raw.kind !== SAVE_FILE_KIND) return fail('NOT_SAVE_FILE')
  if (!Number.isInteger(raw.version) || raw.version < 1 || raw.version > SAVE_FILE_VERSION) return fail('BAD_VERSION')
  if (!raw.keys || typeof raw.keys !== 'object' || Array.isArray(raw.keys)) return fail('NO_KEYS')

  const entries = {}
  for (const [key, value] of Object.entries(raw.keys)) {
    if (!key.startsWith(SAVE_KEY_PREFIX) || isSkipped(key, memberId)) continue
    if (typeof value !== 'string') continue
    entries[key] = value
    if (Object.keys(entries).length > SAVE_MAX_KEYS) return fail('TOO_MANY_KEYS')
  }
  const count = Object.keys(entries).length
  if (!count) return fail('NO_KEYS')
  return {
    ok: true,
    count,
    file: { version: raw.version, exportedAt: typeof raw.exportedAt === 'string' ? raw.exportedAt : '', keys: entries },
  }
}

/** 把解析结果写回 storage;写不进去(配额满/被禁用)时抛错,由页面提示 */
export function applySaveFile(file, storage, memberId) {
  if (!file || !file.keys || !storage) return 0
  let written = 0
  for (const [key, value] of Object.entries(file.keys)) {
    if (isSkipped(key, memberId)) continue
    storage.setItem(key, value)
    written += 1
  }
  return written
}
