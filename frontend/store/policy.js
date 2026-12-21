export const version = '2026-12-21'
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
export function exportRecord(user, profile) {
  const { id, nickname, username } = user
  return {
    id,
    nickname,
    username,
    version: profile.version,
    families: profile.families,
    cases: profile.cases.filter((e) => e.actorId === id),
  }
}
