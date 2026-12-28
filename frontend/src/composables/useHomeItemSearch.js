import { ref, onMounted, onBeforeUnmount, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useUserStore } from '@/stores/user'
import { useItemSearchStore } from '@/stores/itemSearch'
import { itemApi } from '@/api'
import { orderMatches, canSeePlan, sameId } from '@/utils/itemLookup'

/** 两种首页只使用当前账号的可见结果。跳转用内存中的关键词和选择，不把收纳信息写进地址栏。 */
export function useHomeItemSearch(houseId, focus) {
  const user = useUserStore(),
    memory = useItemSearchStore(),
    router = useRouter()
  const itemKeyword = ref(''),
    rows = ref([]),
    searched = ref(false),
    searching = ref(false),
    source = ref(''),
    failure = ref('')
  let controller,
    revision = 0
  function clearItemSearch() {
    ++revision
    controller?.abort()
    itemKeyword.value = ''
    rows.value = []
    source.value = failure.value = ''
    searched.value = searching.value = false
  }
  function openItemResult(row) {
    if (!row || !user.isLoggedIn) return
    memory.select(row, rows.value.includes(row) ? itemKeyword.value : row.name)
    router.push({ path: '/item', state: { itemOrigin: 'home' }, query: { focus: 'search', ...(canSeePlan(row) ? { view: 'map' } : {}) } })
  }
  async function run(savedId = null) {
    const kw = itemKeyword.value.trim()
    if (!kw || !user.isLoggedIn) return clearItemSearch()
    const seq = ++revision
    controller?.abort()
    controller = new AbortController()
    rows.value = []
    failure.value = ''
    searched.value = searching.value = false
    source.value = 'keyword'
    try {
      let matches = await itemApi.list({ keyword: kw }, controller.signal)
      if (seq !== revision) return
      if (!matches.length) {
        searching.value = true
        source.value = 'ai'
        matches = (await itemApi.aiFind({ query: kw }, controller.signal))?.matches || []
      }
      if (seq !== revision) return
      rows.value = orderMatches(matches, kw, houseId())
      if (!rows.value.length) return
      const index = Math.max(
        0,
        rows.value.findIndex((row) => sameId(savedId, row.id)),
      )
      if (!focus && index > 0) rows.value.unshift(...rows.value.splice(index, 1))
      // 户型图延迟加载或失败时保留文字结果。
      if (focus) void Promise.resolve(focus(index)).catch(() => {})
    } catch {
      if (seq === revision) failure.value = searching.value ? 'semanticOffline' : 'searchFailed'
    } finally {
      if (seq === revision) {
        searched.value = true
        searching.value = false
      }
    }
  }
  const search = () => run()
  onMounted(() => {
    const saved = memory.resumeCard
    if (!saved || !user.isLoggedIn) return
    memory.resumeCard = null
    itemKeyword.value = saved.word
    void run(saved.id)
  })
  watch(() => [user.isLoggedIn, user.userInfo?.id, user.userInfo?.familyId, user.userInfo?.role].join('/'), clearItemSearch, {
    flush: 'sync',
  })
  onBeforeUnmount(clearItemSearch)
  return { itemKeyword, rows, searching, searched, source, failure, search, clearItemSearch, openItemResult }
}
