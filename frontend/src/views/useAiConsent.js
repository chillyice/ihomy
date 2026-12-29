import { computed, ref } from 'vue'

function valid(row) {
  if (
    !row ||
    typeof row.feature !== 'string' ||
    !row.feature ||
    typeof row.fallback !== 'boolean' ||
    typeof row.revision !== 'string' ||
    !/^[0-9a-f]{64}$/.test(row.revision) ||
    ![row.purpose, row.data, row.purposeEn, row.dataEn].every((v) => typeof v === 'string' && v.trim()) ||
    (row.canAllow && (!row.name || !row.origin))
  )
    return false
  switch (row.status) {
    case 'ASK':
    case 'REVOKED':
      return row.canAllow === true && row.canRevoke === false
    case 'ALLOWED':
      return row.canAllow === false && row.canRevoke === true
    case 'CHANGED':
      return row.canAllow === true && row.canRevoke === true
    case 'UNAVAILABLE':
      return row.canAllow === false && typeof row.canRevoke === 'boolean'
    default:
      return false
  }
}

// 账号或家庭切换时由父页面销毁。授权结果不写本地存储，写入超时只提示刷新。
export function useAiConsent({ userId, familyId, current, api }) {
  const options = ref(null)
  const busy = ref(false)
  const pending = ref(null)
  const failed = ref(false)
  const batch = computed(() =>
    (options.value ?? []).filter((row) => row.batchable === true && row.canAllow && row.feature !== 'ASSISTANT_CONTEXT'),
  )
  const revocable = computed(() => (options.value ?? []).filter((row) => row.canRevoke))
  let disposed = false
  const active = () => !disposed && userId > 0 && familyId > 0 && current(userId, familyId)
  async function load(write) {
    if (!active() || busy.value) return
    pending.value = null
    busy.value = true
    failed.value = false
    options.value = null
    try {
      if (write) await write()
      if (!active()) return
      const page = await api.aiConsent()
      if (!active()) return
      if (
        page?.userId !== userId ||
        page?.familyId !== familyId ||
        !Array.isArray(page.options) ||
        !page.options.every(valid) ||
        new Set(page.options.map((v) => v.feature + '/' + v.fallback)).size !== page.options.length
      )
        throw new Error('Invalid AI consent scope')
      options.value = page.options
    } catch {
      if (active()) failed.value = true
    } finally {
      busy.value = false
    }
  }

  function choose(row, allow) {
    if (!active() || busy.value || pending.value || !options.value?.includes(row) || !(allow ? row.canAllow : row.canRevoke)) return
    pending.value = { row, allow }
  }

  function chooseBatch(allow) {
    const rows = allow ? batch.value : revocable.value
    if (!active() || busy.value || pending.value || !rows.length) return
    pending.value = { rows: [...rows], allow }
  }

  function cancel() {
    pending.value = null
  }

  async function confirm() {
    if (!pending.value) return
    const { row, rows, allow } = pending.value
    cancel()
    if (!active()) return
    if (rows) {
      const available = allow ? batch.value : revocable.value
      if (!rows.length || available.length !== rows.length || rows.some((item, index) => item !== available[index])) return
      const request = {
        userId,
        familyId,
        entries: rows.map(({ feature, fallback, revision }) => ({ feature, fallback, revision })),
      }
      await load(() => (allow ? api.allowAllAiConsent(request) : api.revokeAllAiConsent(request)))
      return
    }
    if (!options.value?.includes(row)) return
    await load(() =>
      api.changeAiConsent({
        userId,
        familyId,
        feature: row.feature,
        fallback: row.fallback,
        revision: row.revision,
        action: allow ? 'ALLOW' : 'REVOKE',
      }),
    )
  }

  return {
    options,
    busy,
    failed,
    refresh: () => load(),
    pending,
    choose,
    batch,
    revocable,
    chooseAll: () => chooseBatch(true),
    chooseRevokeAll: () => chooseBatch(false),
    cancel,
    confirm,
    dispose: () => {
      disposed = true
      cancel()
      options.value = null
    },
  }
}
