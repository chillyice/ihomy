<template>
  <div class="hs-recipe-line">
    <label>
      {{ $t('games.homestead.remake.harvestTier') }}
      <select v-model.number="tier" @change="remember">
        <option v-for="band in bands" :key="band.tier" :value="band.tier">
          T{{ band.tier }} · {{ $t('games.homestead.level', { n: band.level }) }}
        </option>
      </select>
    </label>
    <label v-if="masteryRows.length">
      {{ $t('games.homestead.remake.harvestMethod') }}
      <select v-model="method" @change="remember">
        <option value="">{{ $t('games.homestead.remake.basic') }}</option>
        <option v-for="row in masteryRows" :key="row.code" :value="row.code">
          {{ row.name }} · {{ $t('games.homestead.level', { n: row.level }) }}
        </option>
      </select>
    </label>
    <label v-if="auxiliary.length">
      {{ $t('games.homestead.remake.gatherTarget') }}
      <select v-model="focus" @change="remember">
        <option v-for="target in auxiliary" :key="target.action" :value="target.action">
          {{ itemName(target.item) }} · {{ $t('games.homestead.remake.lines.' + materialLines[target.item]) }}
        </option>
      </select>
    </label>
  </div>
  <WorkPane v-bind="$attrs" :initial-work="concreteRequest" :action-rows="visible" :zone-split="false" :stage-split="false" />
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
const tier = ref(1)
const focus = ref('')
const method = ref('')
const materialLines = computed(() => Object.fromEntries((props.materials || []).map((mat) => [mat.item, mat.line])))
const bands = computed(() => props.jobs.filter((job) => job.targets.length === 1).sort((a, b) => a.tier - b.tier))
const auxiliary = computed(() => props.jobs.find((job) => job.tier === tier.value && job.targets.length > 1)?.targets || [])
const masteryRows = computed(() => (tier.value === bands.value.at(-1)?.tier ? props.rows.filter((row) => row.level > 100) : []))
const memoryKey = computed(() =>
  props.account && props.jobs[0] ? 'ihomy:homestead:gather:' + props.account + ':' + props.jobs[0].skill : '',
)
const concreteRequest = computed(() => {
  const job = props.jobs.find((entry) => entry.code === props.requestedAction)
  return job?.targets.find((target) => target.action === focus.value)?.action || job?.targets[0]?.action || props.requestedAction
})
function remember() {
  if (memoryKey.value) localStorage.setItem(memoryKey.value, JSON.stringify({ tier: tier.value, focus: focus.value, method: method.value }))
}
watch(
  [() => props.jobs[0]?.skill, memoryKey],
  () => {
    let saved
    try {
      saved = memoryKey.value && JSON.parse(localStorage.getItem(memoryKey.value))
    } catch {
      saved = null
    }
    tier.value =
      bands.value.find((row) => row.tier === saved?.tier)?.tier || bands.value.filter((row) => row.level <= props.level).at(-1)?.tier || 1
    focus.value = auxiliary.value.find((target) => target.action === saved?.focus)?.action || auxiliary.value[0]?.action || ''
    method.value = masteryRows.value.find((row) => row.code === saved?.method)?.code || ''
  },
  { immediate: true },
)
watch(
  [() => props.requestedAction, () => props.jobs[0]?.skill],
  ([requested]) => {
    if (!requested) return
    const job = props.jobs.find((entry) => entry.code === requested || entry.targets.some((target) => target.action === requested))
    if (job) {
      tier.value = job.tier
      if (job.targets.length === 1) method.value = ''
      if (job.targets.some((target) => target.action === requested) && job.targets.length > 1) focus.value = requested
    } else if (props.rows.some((row) => row.code === requested && row.level > 100)) {
      tier.value = bands.value.at(-1)?.tier || 1
      method.value = requested
    }
  },
  { immediate: true },
)
watch(
  auxiliary,
  (targets) => {
    if (!targets.some((row) => row.action === focus.value)) focus.value = targets[0]?.action || ''
  },
  { immediate: true },
)
const visible = computed(() => {
  const main =
    masteryRows.value.find((row) => row.code === method.value)?.code ||
    bands.value.find((row) => row.tier === tier.value)?.targets[0]?.action
  return props.rows.filter((row) => row.code === main || row.code === focus.value)
})
</script>
