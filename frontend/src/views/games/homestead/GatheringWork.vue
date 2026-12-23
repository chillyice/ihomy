<template>
  <div class="gather-work" @click.capture="rememberClick">
    <WorkPane :key="memoryKey" v-bind="$attrs" :initial-work="concreteRequest" :action-rows="rows" zone-split />
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import WorkPane from './WorkPane.vue'

defineOptions({ inheritAttrs: false })
const props = defineProps({
  jobs: Array,
  rows: Array,
  materials: Array,
  itemName: Function,
  requestedAction: String,
  level: Number,
  account: [Number, String],
})
const focus = ref('')
const lines = computed(() => new Map((props.materials || []).map((mat) => [mat.item, mat.line])))
const targetItems = computed(() => {
  const map = new Map()
  for (const job of props.jobs || []) for (const target of job.targets || []) map.set(target.action, target.item)
  return map
})
const memoryKey = computed(() =>
  props.account && props.jobs[0] ? 'ihomy:homestead:gather:' + props.account + ':' + props.jobs[0].skill : '',
)
function remember() {
  if (!memoryKey.value) return
  try {
    localStorage.setItem(memoryKey.value, JSON.stringify({ focus: focus.value }))
  } catch {
    // 禁用本地存储时仍然能开工。
  }
}
function rememberClick(event) {
  const tile = event.target?.closest?.('.hs-tile')
  const code = tile?.dataset?.hsItem || ''
  const line = lines.value.get(targetItems.value.get(code))
  if (line && line !== 'MAIN') {
    focus.value = code
    remember()
  }
}
watch(
  memoryKey,
  (key) => {
    let saved
    try {
      saved = key && JSON.parse(localStorage.getItem(key))
    } catch {
      saved = null
    }
    focus.value = saved?.focus || ''
  },
  { immediate: true },
)
// 旧任务可能只指定辅材工作。保留上次选择的具体素材，单采和一同采集则直接打开对应卡。
const concreteRequest = computed(() => {
  const job = props.jobs.find((entry) => entry.code === props.requestedAction)
  return job?.targets.find((target) => target.action === focus.value)?.action || job?.targets[0]?.action || props.requestedAction
})
</script>

<style scoped>
.gather-work {
  display: contents;
}
</style>
