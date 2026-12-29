import { hostSession, isHostedPage } from '@/native/hostSession'
import { downloadBlob } from '../pdfTools'

const lifetime = 30 * 86400000
function openDb() {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open('ihomy-office', 1)
    request.onupgradeneeded = () => {
      const db = request.result
      db.createObjectStore('projects', { keyPath: ['scope', 'id'] }).createIndex('scope', 'scope')
      db.createObjectStore('files')
    }
    request.onerror = () => reject(request.error)
    request.onsuccess = () => resolve(request.result)
  })
}
function result(req) {
  return new Promise((resolve, reject) => {
    req.onsuccess = () => resolve(req.result)
    req.onerror = () => reject(req.error)
  })
}
async function transact(fn) {
  const db = await openDb()
  try {
    const tx = db.transaction(['projects', 'files'], 'readwrite')
    const done = new Promise((resolve, reject) => {
      tx.oncomplete = resolve
      tx.onabort = () => reject(tx.error || Error('storage'))
    })
    try {
      const value = await fn(tx.objectStore('projects'), tx.objectStore('files'))
      await done
      return value
    } catch (e) {
      try {
        tx.abort()
      } catch {
        /* completed */
      }
      await done.catch(() => {})
      throw e
    }
  } finally {
    db.close()
  }
}
export const library = (scope) => {
  if (!scope || scope.includes('undefined')) throw Error('storage')
  function erase(p, files, id) {
    p.delete([scope, id])
    files.delete(IDBKeyRange.bound([scope, id], [scope, id, []]))
  }
  return {
    list: () =>
      transact(async (p, files) => {
        const rows = await result(p.index('scope').getAll(scope))
        const now = Date.now()
        for (const row of rows) if (row.expires <= now) erase(p, files, row.id)
        return rows.filter((r) => r.expires > now).sort((a, b) => b.at - a.at)
      }),
    create: (name, bytes) =>
      transact(async (p, files) => {
        const id = crypto.randomUUID(),
          at = Date.now()
        const row = { scope, id, name, at, expires: at + lifetime, size: bytes.length, versions: [], revision: crypto.randomUUID() }
        p.add(row)
        files.add(bytes, [scope, id, 0, 'source'])
        return row
      }),
    save: (project, base, caption, artifacts, options = {}) =>
      transact(async (p, files) => {
        const row = await result(p.get([scope, project.id]))
        if (!row || row.expires <= Date.now() || row.revision !== project.revision || row.versions.length !== project.versions.length)
          throw Error('conflict')
        row.revision = crypto.randomUUID()
        const number = row.versions.length + 1,
          info = {}
        for (const [ext, bytes] of Object.entries(artifacts)) {
          if (bytes.length > 8388608) throw Error('limit')
          info[ext] = bytes.length
          files.add(bytes, [scope, row.id, number, ext])
        }
        row.at = Date.now()
        row.versions.push({ number, base, caption, info, options, at: row.at })
        p.put(row)
        return row
      }),
    read: (id, number = 0, ext = 'source') =>
      transact(async (p, files) => {
        const row = await result(p.get([scope, id]))
        if (!row || row.expires <= Date.now()) throw Error('conflict')
        const file = await result(files.get([scope, id, number, ext]))
        if (!file) throw Error('storage')
        return file
      }),
    // A previous release did not assign a revision until the first sync.
    prepare: (project) =>
      transact(async (p) => {
        const row = await result(p.get([scope, project.id]))
        if (!row || row.revision !== project.revision || row.expires <= Date.now()) throw Error('conflict')
        if (!row.revision) {
          row.revision = crypto.randomUUID()
          p.put(row)
        }
        return row
      }),
    link: (project, revision) =>
      transact(async (p) => {
        const row = await result(p.get([scope, project.id]))
        if (!row || row.revision !== project.revision || row.synced !== project.synced) throw Error('conflict')
        row.synced = revision
        p.put(row)
        return row
      }),
    restore: ({ row, entries }, prior, keepBoth = false) =>
      transact(async (p, files) => {
        const old = await result(p.get([scope, row.id]))
        if (!!old !== !!prior || old?.revision !== prior?.revision || old?.synced !== prior?.synced) throw Error('conflict')
        if (old) {
          if (!keepBoth && (!old.synced || old.revision !== old.synced)) throw Error('conflict')
          if (keepBoth) {
            const id = crypto.randomUUID()
            const parts = await result(files.getAllKeys(IDBKeyRange.bound([scope, old.id], [scope, old.id, []])))
            for (const key of parts) files.add(await result(files.get(key)), [scope, id, key[2], key[3]])
            p.add({ ...old, id, name: '(local) ' + old.name.slice(-240), revision: crypto.randomUUID(), synced: null })
          }
          erase(p, files, row.id)
        }
        const updated = { ...row, scope }
        for (const { number, ext, bytes } of entries) files.add(bytes, [scope, row.id, number, ext])
        p.put(updated)
        return updated
      }),
    remove: (id) => transact((p, files) => erase(p, files, id)),
  }
}

export async function exportFile(bytes, name, ext) {
  if (!isHostedPage) {
    downloadBlob(new Blob([bytes]), name + '.' + ext)
    return
  }
  let binary = ''
  for (let i = 0; i < bytes.length; i += 16384) binary += String.fromCharCode(...bytes.subarray(i, i + 16384))
  if (!(await hostSession('officeExport', '', { ext, data: btoa(binary) }))) throw Error('exportError')
}
