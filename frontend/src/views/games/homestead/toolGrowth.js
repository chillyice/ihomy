import { computed, inject, provide } from 'vue'

const key = Symbol('tool-growth')

// 工具的名字和阶数跟着存档、内容表走。图鉴、配方等只拿到 code 的入口也能显示实物。
export function provideToolGrowth(toolRows, content) {
  const tools = computed(() => new Map(content.value?.tools?.map((row) => [row.code, row])))
  const rows = computed(() => new Map(toolRows.value.map((row) => [row.code, row])))
  provide(key, { tools, rows })
}

export function useToolGrowth(props) {
  const source = inject(key, null)
  const row = computed(() => source?.rows.value.get(props.code))
  return {
    tool: computed(() => source?.tools.value.get(props.code)),
    tier: computed(() => props.tier ?? row.value?.tier ?? 0),
    crowned: computed(() => !!row.value?.crowned),
  }
}
