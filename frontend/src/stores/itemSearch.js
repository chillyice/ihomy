import { ref, watch } from 'vue'
import { defineStore } from 'pinia'
import { useUserStore } from '@/stores/user'

/** Retain the query and selection when the responsive shell remounts. Results are always fetched again. */
export const useItemSearchStore = defineStore('itemSearch', () => {
  const user = useUserStore()
  const query = ref('')
  const selection = ref(null)
  const submitted = ref('')
  const area = ref('all'),
    group = ref('all'),
    offset = ref(0),
    house = ref(null)
  const openedMap = ref(false)
  const resumeCard = ref(null)
  const scope = () => [user.isLoggedIn, user.userInfo?.id, user.userInfo?.familyId, user.userInfo?.role].join('/')
  function $reset() {
    openedMap.value = false
    resumeCard.value = null
    query.value = submitted.value = ''
    selection.value = house.value = null
    area.value = group.value = 'all'
    offset.value = 0
  }
  function select(row, word) {
    $reset()
    query.value = submitted.value = word?.trim() || row?.name || ''
    selection.value = row?.id ?? null
    house.value = row?.house_id ?? null
  }
  watch(scope, $reset, { flush: 'sync' })
  return { query, selection, submitted, area, group, offset, house, openedMap, resumeCard, select, $reset }
})
