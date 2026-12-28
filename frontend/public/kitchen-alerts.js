// Workbox importScripts. Browser push only wakes this worker; no recipe data leaves the device.
;(() => {
  const name = 'ihomy-kitchen-reminders-v1'
  function change(fn) {
    return new Promise((resolve, reject) => {
      const open = indexedDB.open(name, 1)
      open.onupgradeneeded = () => open.result.createObjectStore('plans')
      open.onerror = () => reject(open.error)
      open.onsuccess = () => {
        const db = open.result
        const tx = db.transaction('plans', 'readwrite')
        const store = tx.objectStore('plans')
        const read = store.get('state')
        let result
        read.onsuccess = () => {
          const state = read.result || { owner: '', plans: {}, sent: {} }
          result = fn(state)
          store.put(state, 'state')
        }
        tx.oncomplete = () => {
          db.close()
          resolve(result)
        }
        tx.onabort = () => {
          db.close()
          reject(tx.error)
        }
      }
    })
  }
  async function deliver() {
    if (self.Notification?.permission !== 'granted') return
    const now = Date.now()
    const due = await change((state) => {
      for (const [id, end] of Object.entries(state.sent)) if (end < now - 86400000) delete state.sent[id]
      const groups = []
      for (const [k, p] of Object.entries(state.plans)) {
        if (p.updated < now - 2 * 86400000) {
          delete state.plans[k]
          continue
        }
        const labels = []
        for (const a of p.alarms) {
          const key = JSON.stringify([k, a.id, a.end])
          if (a.end <= now + 200 && a.end > now - 120000 && !state.sent[key]) {
            labels.push(a.label)
            state.sent[key] = a.end
          }
        }
        if (labels.length) groups.push({ key: k, url: p.url, body: [...new Set(labels)].join(' · '), title: p.title })
      }
      return groups
    })
    for (const g of due)
      await self.registration.showNotification(g.title, { body: g.body, tag: 'meal:' + g.key, renotify: true, data: { meal: g.url } })
  }
  self.addEventListener('push', (event) => {
    if (!event.data) event.waitUntil(deliver())
  })
  self.addEventListener('message', (event) => {
    const m = event.data
    if (!m || m.channel !== 'ihomy-meal' || !event.source?.url || new URL(event.source.url).origin !== self.location.origin) return
    event.waitUntil(
      (async () => {
        if (m.kind === 'clear') {
          await change((s) => {
            s.plans = {}
            s.sent = {}
            s.owner = ''
          })
          for (const n of await self.registration.getNotifications()) if (n.tag.startsWith('meal:')) n.close()
        } else if (m.kind === 'plan') {
          const p = m.plan
          if (!/^\d{4}-\d{2}-\d{2}:(BREAKFAST|LUNCH|DINNER|SNACK)$/.test(p.key) || !p.url.startsWith('/kitchen/meal?')) return
          await change((s) => {
            if (s.owner !== m.owner) {
              s.plans = {}
              s.sent = {}
              s.owner = m.owner
            }
            if ((s.plans[p.key]?.revision ?? -1) <= p.revision) s.plans[p.key] = { ...p, updated: Date.now() }
          })
          await deliver()
        } else if (m.kind === 'due') await deliver()
        event.ports[0]?.postMessage(true)
      })().catch(() => event.ports[0]?.postMessage(false)),
    )
  })
  self.addEventListener('notificationclick', (event) => {
    const url = event.notification.data?.meal
    if (!url?.startsWith('/kitchen/meal?')) return
    event.notification.close()
    event.waitUntil(self.clients.openWindow(url))
  })
})()
