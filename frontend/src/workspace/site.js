import policy from '../../workspaces/WorkspacePolicy.json'

const site = /^https:\/\/review(?:-[a-z0-9]{1,20})?\.(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$/
const marker = /^review\/[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/

export function allowedOrigin(value) {
  return typeof value === 'string' && value.length <= 261 && site.test(value) && !/\s/.test(value) ? value : null
}

export const demoOrigin = allowedOrigin(policy.demoOrigin)
export function isReviewHost(hostname) {
  return /^review[.-]/i.test(hostname)
}

export const isDemoSite = typeof location !== 'undefined' && isReviewHost(location.hostname)

export function canBootDemo({ origin, approved, api, hosted, native, worker }) {
  return (
    !!allowedOrigin(approved) && origin === approved && !hosted && !native && !worker && (!api || api === '/api' || api === origin + '/api')
  )
}

// Only the dedicated origin calls this. Never migrate, clear or inspect family state here.
export async function proveWorkspace(origin, request, storage, signal) {
  if (signal?.aborted || !allowedOrigin(origin)) return false
  const path = origin + '/api/public/health'
  try {
    const response = await request(path, {
      method: 'GET',
      mode: 'same-origin',
      redirect: 'error',
      credentials: 'omit',
      cache: 'no-store',
      referrerPolicy: 'no-referrer',
      signal,
    })
    if (signal?.aborted || !response.ok || response.redirected || response.url !== path) return false
    const cycle = response.headers.get('X-Ihomy-Workspace')
    if (!marker.test(cycle || '')) return false
    const previous = storage.getItem('ihomy.review.cycle')
    if (previous !== null && previous !== cycle) return false
    storage.setItem('ihomy.review.cycle', cycle)
    return true
  } catch {
    return false
  }
}

export async function admitWorkspace(hosted, native) {
  const origin = location.origin
  try {
    if (
      !canBootDemo({
        origin,
        approved: demoOrigin,
        api: import.meta.env.VITE_API_BASE,
        hosted,
        native,
        worker: !!navigator.serviceWorker?.controller,
      })
    )
      return false
    const csp = document.createElement('meta')
    csp.httpEquiv = 'Content-Security-Policy'
    csp.content =
      "connect-src 'self' wss://" +
      location.host +
      "; form-action 'self'; base-uri 'self'; frame-src 'self' blob:; object-src 'none'; img-src 'self' blob: data:; media-src 'self' blob: data:"
    document.head.appendChild(csp)
    const controller = new AbortController()
    const timer = setTimeout(() => controller.abort(), 8000)
    try {
      return await proveWorkspace(origin, window.fetch.bind(window), localStorage, controller.signal)
    } finally {
      clearTimeout(timer)
    }
  } catch {
    return false
  }
}

export function blockedMessage(language) {
  return language?.startsWith('zh')
    ? '演示工作区未通过隔离检查。请关闭此页，联系维护者核对环境与审核批次。'
    : 'The demo workspace could not be verified. Close this page and contact support.'
}
