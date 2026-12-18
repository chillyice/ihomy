// 应用内更新的纯逻辑:版本号解析/比较、安装包文件名、更新必要性判定。
// 与界面无关,便于单测;真正的下载与安装分别在 native/appUpdate.js 与原生插件 IhomyUpdater。
//
// 版本号形态固定 `V<主>.<次>`(见 AGENTS.md 版本号规则),解析不出来一律不提示更新(宁漏不误)。

const VERSION_RE = /^V(\d+)\.(\d+)$/i

/** 'V11.84' → { major: 11, minor: 84 };非法返回 null */
export function parseVersion(value) {
  const m = VERSION_RE.exec(String(value || '').trim())
  return m ? { major: Number(m[1]), minor: Number(m[2]) } : null
}

/** 比较两个版本号:-1 / 0 / 1;任一侧非法返回 null */
export function compareVersion(a, b) {
  const left = parseVersion(a)
  const right = parseVersion(b)
  if (!left || !right) return null
  if (left.major !== right.major) return left.major < right.major ? -1 : 1
  if (left.minor !== right.minor) return left.minor < right.minor ? -1 : 1
  return 0
}

/** 安装包缓存文件名;版本号非法时返回空串(调用方据此放弃下载) */
export function apkFileName(version) {
  const v = parseVersion(version)
  return v ? `ihomy-V${v.major}.${v.minor}.apk` : ''
}

/** Web 资源包缓存文件名;版本号非法时返回空串 */
export function webFileName(version) {
  const v = parseVersion(version)
  return v ? `ihomy-web-V${v.major}.${v.minor}.zip` : ''
}

/**
 * 更新必要性判定。
 *
 * - `current` 或 `latest` 解析失败 → `unknown`(不打扰用户);
 * - 不低于 `latest` → `none`;
 * - 有 `minSupported` 且 current 低于它 → `required`(客户端只留「立即更新」);
 * - 否则 `optional`。
 */
export function updatePlan({ current, latest, minSupported } = {}) {
  const cmpLatest = compareVersion(current, latest)
  if (cmpLatest === null) return { kind: 'unknown', required: false }
  if (cmpLatest >= 0) return { kind: 'none', required: false }
  const cmpMin = minSupported ? compareVersion(current, minSupported) : 1
  const required = cmpMin !== null && cmpMin < 0
  return { kind: required ? 'required' : 'optional', required }
}

/**
 * 分级更新判定:先大更新(APK),再小更新(Web 资源包),都没有则最新。
 *
 * - 壳版本低于服务端 APK 最新版 → `apk`(受 `minSupported` 影响,可强制);
 * - 否则 `web` 存在、版本高于当前页面版本,且壳版本不低于 `web.minShell` → `web`(可选,不重装);
 * - 老壳没有热更能力(`webSupported === false`)或 web 信息不合法 → 只按 APK 判定;
 * - 壳版本解析失败 → `unknown`,不打扰用户。
 */
export function chooseUpdate({ shellVersion, pageVersion, apkLatest, minSupported, web, webSupported = true } = {}) {
  const apkPlan = updatePlan({ current: shellVersion, latest: apkLatest, minSupported })
  if (apkPlan.kind === 'optional' || apkPlan.kind === 'required') {
    return { kind: 'apk', required: apkPlan.required, version: String(apkLatest || '') }
  }
  if (!parseVersion(shellVersion)) return { kind: 'unknown', required: false, version: '' }
  if (!webSupported || !web || typeof web !== 'object') return { kind: 'none', required: false, version: '' }
  const webVersion = web.version
  const minShell = web.minShell
  if (!parseVersion(webVersion) || !parseVersion(minShell)) return { kind: 'none', required: false, version: '' }
  if (compareVersion(shellVersion, minShell) < 0) return { kind: 'none', required: false, version: '' }
  const page = parseVersion(pageVersion) ? pageVersion : shellVersion
  const cmpPage = compareVersion(webVersion, page)
  if (cmpPage > 0) return { kind: 'web', required: false, version: webVersion }
  return { kind: 'none', required: false, version: '' }
}

/**
 * 网页端是否需要提示刷新:服务端版本严格高于当前页面跑的 bundle 版本才提示。
 * 版本号解析失败(dev 构建、unknown)一律不提示——宁漏不误;同版本刷新毫无意义。
 */
export function webRefreshNeeded({ server, current } = {}) {
  const cmp = compareVersion(server, current)
  return cmp !== null && cmp > 0
}

/** 字节数 → '54.4 MB'(下载进度展示用) */ export function formatBytes(bytes) {
  const n = Number(bytes)
  if (!Number.isFinite(n) || n <= 0) return '0 MB'
  const mb = n / (1024 * 1024)
  if (mb >= 1) return `${mb.toFixed(1)} MB`
  return `${Math.max(1, Math.round(n / 1024))} KB`
}

/**
 * 下载进度百分比(0–99)。
 * - 总量未知(系统下载器还没拿到 Content-Length)→ null,界面不显示百分比;
 * - 满 100 由调用方在「确认为成功」后置位,进度里封顶 99,避免 100% 了却还在装;
 * - 已下字节非法/为负按 0 处理。
 */
export function downloadPercent(bytes, total) {
  const all = Number(total)
  if (!Number.isFinite(all) || all <= 0) return null
  const done = Number(bytes)
  if (!Number.isFinite(done) || done <= 0) return 0
  return Math.min(99, Math.round((done / all) * 100))
}
