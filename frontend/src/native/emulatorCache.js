// EmulatorJS 的下载缓存与存档分库。只访问这三个缓存表，不碰 EmulatorJS-states、IDBFS 或本地设置。
// 本地选取的文件以 blob: 打开，EmulatorJS 不把它们写进 ROM 下载缓存。
const CACHE_STORES = [
  ['EmulatorJS-core', 'core'],
  ['EmulatorJS-roms', 'rom'],
  ['EmulatorJS-bios', 'bios'],
]

function openExisting(name) {
  return new Promise((resolve, reject) => {
    const request = indexedDB.open(name)
    // 排在另一个被阻塞的升级或删除请求之后时，open 本身可能收不到 blocked。
    const timer = setTimeout(blocked, 8000)
    function blocked() {
      clearTimeout(timer)
      // 取消不了排队的 open。稍后获准时只关闭连接，不补做清理。
      request.onsuccess = () => request.result.close()
      reject(new Error('emulator-cache-blocked'))
    }
    request.onblocked = blocked
    // 并非所有 WebView 都支持 indexedDB.databases()。中止首次建库，避免留下没有表的 v1 空库。
    request.onupgradeneeded = () => {
      clearTimeout(timer)
      request.onerror = (event) => event.preventDefault()
      request.transaction.abort()
      resolve(null)
    }
    request.onerror = () => {
      clearTimeout(timer)
      reject(request.error)
    }
    request.onsuccess = () => {
      clearTimeout(timer)
      resolve(request.result)
    }
  })
}

async function visitCache(name, storeName, usage) {
  const db = await openExisting(name)
  if (!db) return
  try {
    if (!db.objectStoreNames.contains(storeName)) return
    await new Promise((resolve, reject) => {
      const tx = db.transaction(storeName, usage ? 'readonly' : 'readwrite')
      tx.oncomplete = () => resolve()
      tx.onabort = () => reject(tx.error || new Error('emulator-cache-aborted'))
      const store = tx.objectStore(storeName)
      if (!usage) {
        store.clear()
        return
      }
      // ROM 可能很大，逐项统计，跳过 EJS 自己维护的键列表。
      const request = store.openCursor()
      request.onsuccess = () => {
        const cursor = request.result
        if (!cursor) return
        if (cursor.key !== '?EJS_KEYS!') {
          const data = cursor.value?.data
          const size = data?.byteLength ?? data?.size
          if (Number.isSafeInteger(size) && size >= 0) {
            usage.bytes += size
            usage.count++
          }
        }
        cursor.continue()
      }
    })
  } finally {
    db.close()
  }
}

export async function emulatorCacheUsage() {
  const usage = { group: 'emulator', bytes: 0, count: 0 }
  if (globalThis.indexedDB) {
    for (const [db, store] of CACHE_STORES) await visitCache(db, store, usage)
  }
  return usage
}

export async function clearEmulatorCache() {
  if (!globalThis.indexedDB) return
  for (const [db, store] of CACHE_STORES) await visitCache(db, store)
}
