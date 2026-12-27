import { computed, onScopeDispose, ref, watch } from 'vue'

/** 管理列表与当月账本分别读取。写入已成功时，列表读取失败只能重读，不能再提交一次。 */
export function useBookManager(props, emit, fetchList) {
  const rows = ref([])
  const accounts = ref([])
  const loading = ref(false)
  const failed = ref(false)
  const dialogVisible = computed({
    get: () => props.visible,
    set: (value) => emit('update:visible', value),
  })
  let sequence = 0

  const load = async () => {
    if (!props.visible) return
    const request = ++sequence
    loading.value = true
    try {
      const result = await fetchList()
      if (request !== sequence) return
      rows.value = Array.isArray(result.rows) ? result.rows : []
      accounts.value = Array.isArray(result.accounts) ? result.accounts : []
      failed.value = false
    } catch {
      // 请求层已提示原因。保留单独的重试入口，不把读取失败当作空账本。
      if (request === sequence) failed.value = true
    } finally {
      if (request === sequence) loading.value = false
    }
  }

  const saved = () => {
    emit('saved')
    return load()
  }

  const clear = () => {
    sequence++
    rows.value = []
    accounts.value = []
    failed.value = false
    loading.value = false
  }
  watch(
    () => props.visible,
    (visible) => {
      if (visible) load()
      else clear()
    },
    { immediate: true, flush: 'sync' },
  )
  onScopeDispose(() => {
    sequence++
  })

  return { dialogVisible, rows, accounts, loading, failed, load, saved }
}
