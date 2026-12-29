import { ref, shallowRef, computed, onBeforeUnmount } from 'vue'
import { ElMessageBox } from 'element-plus'
import { officeApi } from '@/api'
import { state, pack, unpack } from './sync'

export function useOfficeSync(scope, store, projects, project, t) {
  const api = officeApi(scope)
  const cloud = shallowRef(null),
    syncing = ref(false),
    status = ref(''),
    transfer = ref(-1)
  let active = true,
    seq = 0
  const remote = (row) => cloud.value?.get(row.id)
  const mode = (row) => (cloud.value ? state(row, remote(row)) : row.synced ? 'offline' : 'local')
  const external = computed(() => {
    const ids = new Set(projects.value.map((p) => p.id))
    return [...(cloud.value?.values() || [])].filter((r) => !ids.has(r.id))
  })
  function update(row) {
    if (!active) return
    if (project.value?.id === row.id) project.value = row
    const rest = projects.value.filter((x) => x.id !== row.id)
    projects.value = [row, ...rest]
  }
  async function refresh() {
    const n = ++seq
    try {
      const rows = await api.list()
      if (!Array.isArray(rows)) throw Error()
      if (active && seq === n) cloud.value = new Map(rows.map((r) => [r.id, r]))
    } catch {
      if (active && seq === n) cloud.value = null
    }
  }
  function progress(e) {
    if (e.total) transfer.value = Math.min(100, Math.round((100 * e.loaded) / e.total))
  }
  async function run(fn) {
    if (syncing.value) return
    syncing.value = true
    status.value = ''
    transfer.value = -1
    try {
      await fn()
    } catch (e) {
      if (e instanceof Error || e?.code) {
        status.value = t(['conflict', 'syncLimit', 'invalidPack'].includes(e.message) ? e.message : 'syncFail')
        if (active) await refresh()
      }
    } finally {
      syncing.value = false
      transfer.value = -1
    }
  }
  async function publish(local, automatic = false) {
    return run(async () => {
      if (!automatic && !local.synced) await ElMessageBox.confirm(t('uploadNotice'), t('enable'))
      if (!active || (automatic && !local.synced)) return
      let row = await store.prepare(local)
      update(row)
      const blob = await pack(row, store.read)
      if (!active) return
      const response = await api.upload(row, blob, progress)
      if (response.revision !== row.revision) throw Error('conflict')
      row = await store.link(row, row.revision)
      update(row)
      await refresh()
      status.value = t('synced')
    })
  }
  async function receive(item, local) {
    let received
    await run(async () => {
      const collision = local && mode(local) === 'collision'
      if (collision) await ElMessageBox.confirm(t('bothHint'), t('both'))
      if (!active) return
      const data = await api.pull(item, progress)
      if (!active) return
      const archive = unpack(data, item)
      received = await store.restore(archive, local, collision)
      projects.value = await store.list()
      status.value = t('synced')
    })
    return received
  }
  function disconnect(row) {
    return run(async () => {
      const item = remote(row)
      if (item) {
        await ElMessageBox.confirm(t('disconnectHint'), t('disconnect'))
        if (!active) return
        await api.remove(item)
      }
      if (row.scope) update(await store.link(row, null))
      await refresh()
      status.value = t('detached')
    })
  }
  function foreground() {
    if (!document.hidden && !syncing.value) refresh()
  }
  document.addEventListener('visibilitychange', foreground)
  onBeforeUnmount(() => {
    active = false
    seq++
    document.removeEventListener('visibilitychange', foreground)
  })
  return { cloud, status, external, syncing, transfer, refresh, mode, publish, receive, disconnect, remote }
}
