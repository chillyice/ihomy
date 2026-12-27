import { computed, ref, watch } from 'vue'
import { districts, locateSites } from './yardMap'

// 筛选只影响寻址。开建或完工时保留眼前的场地，避免下一次操作落到别处。
export function useYardVisit(props) {
  const sites = computed(() => locateSites(props.buildingRows))
  const code = ref(props.initialCode || props.buildingRows.find((r) => r.phase)?.code)
  const filter = ref('all')
  const preview = ref(null)
  const matches = computed(() => ({
    all: props.buildingRows,
    working: props.buildingRows.filter((r) => r.phase),
    ready: props.buildingRows.filter((r) => r.ok || r.alternate?.ok),
  }))
  const selected = computed(() => props.buildingRows.find((r) => r.code === code.value) || props.buildingRows[0])
  const site = computed(() => sites.value.find((s) => s.code === selected.value?.code || s.decor?.code === selected.value?.code))
  const isDecor = computed(() => selected.value?.group === 'DECOR')
  const partner = computed(() => (isDecor.value ? site.value?.row : site.value?.decor))
  const entry = computed(() => site.value && 'place:' + site.value.code)
  const level = computed(() => preview.value ?? selected.value?.level)
  const visible = computed(() => new Set(matches.value[filter.value].map((r) => r.code)))
  const districtRows = computed(() => {
    const rows = districts.map(() => [])
    for (const s of sites.value) {
      if (visible.value.has(s.code)) rows[s.district].push(s.row)
      // 通常只在建筑之间移动。筛选后也可直接找到需要处理的摆件。
      if (filter.value !== 'all' && s.decor && visible.value.has(s.decor.code)) rows[s.district].push(s.decor)
    }
    return rows
  })
  const nearby = computed(() => districtRows.value[site.value?.district] || [])

  function pick(key) {
    if (!visible.value.has(key)) filter.value = 'all'
    code.value = key
    preview.value = null
  }
  function applyFilter(key) {
    const first = matches.value[key][0]
    if (!first) return
    filter.value = key
    if (!visible.value.has(selected.value.code)) pick(nearby.value[0]?.code || first.code)
  }
  function move(step) {
    const rows = nearby.value
    if (rows.length < 2) return
    const here = filter.value === 'all' ? site.value.code : selected.value.code
    const index = rows.findIndex((r) => r.code === here)
    pick(rows[(index + step + rows.length) % rows.length].code)
  }
  watch(
    () => props.initialCode,
    (key) => {
      if (key) pick(key)
    },
  )
  watch([() => selected.value?.code, () => selected.value?.level, () => selected.value?.phase], () => {
    preview.value = null
  })
  watch(visible, (keys) => {
    if (!keys.has(selected.value?.code)) filter.value = 'all'
  })

  return {
    sites,
    site,
    selected,
    matches,
    filter,
    visible,
    districtRows,
    nearby,
    partner,
    entry,
    preview,
    level,
    isDecor,
    pick,
    applyFilter,
    move,
  }
}
