export const version = '2026-12-21.2'
export const operatorEmail = 'chillyice@live.com'
export const deployment = { region: '', backupDays: 0 }
export function destination(url) {
  try {
    const u = new URL(url)
    if (u.protocol !== 'ihomy:' || u.username || u.password || u.port || !['', '/'].includes(u.pathname)) return null
    const routes = new Map([
      ['timer', '/timer'],
      ['album', '/album'],
      ['share', '/album'],
      ['plan', '/home'],
      ['anniversary', '/home'],
      ['reminder', '/home'],
      ['schedule', '/home'],
      ['home', '/home'],
    ])
    return routes.get(u.hostname) || null
  } catch {
    return null
  }
}
export function snapshot(items, translate) {
  return items
    .filter((i) => ['REMINDER', 'PLAN', 'ANNIVERSARY', 'TASK'].includes(i.kind) && !i.shared && !i.readOnly)
    .slice(0, 100)
    .map(({ key, kind, date, time, days, done }) => ({ key, kind, date, time, days, done: !!done, title: translate('store.' + kind) }))
}
export function validInbox(p, scope, now) {
  return (
    !!scope &&
    p?.has === true &&
    p.storeOwner === scope &&
    p.receivedAt <= now &&
    now - p.receivedAt < 3600000 &&
    Array.isArray(p.files) &&
    p.files.length > 0 &&
    p.files.length <= 10 &&
    p.files.every((f) => f.mime?.startsWith('image/'))
  )
}
export function deletionReceipt() {
  return Array.from(crypto.getRandomValues(new Uint8Array(32)), (v) => v.toString(16).padStart(2, '0')).join('')
}
export function recognizedServer(data) {
  return (
    data?.dedicated === true &&
    data.version === version &&
    typeof data.region === 'string' &&
    data.region.trim().length > 0 &&
    Number.isInteger(data.backupDays) &&
    data.backupDays >= 1 &&
    data.backupDays <= 30
  )
}
