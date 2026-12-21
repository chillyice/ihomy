<template>
  <WorkPane :key="memoryKey" v-bind="$attrs" :initial-work="concreteRequest" :action-rows="rows">
    <template #catalog="{ selected, open }">
      <div ref="catalog" class="gather-catalog">
        <section v-for="band in bands" :key="band.tier" class="gather-scene">
          <header class="gather-heading">
            <h3>{{ band.name || $t('games.homestead.remake.harvestTier') }}</h3>
            <small>{{ $t('games.homestead.remake.gatherTier', { n: band.tier }) }}</small>
          </header>
          <ItemTiles
            class="work-cards"
            :rows="band.rows"
            :selected="selected"
            :label="band.name || $t('games.homestead.remake.harvestTier')"
            @select="choose($event, open)"
          >
            <template #default="{ row }">
              <span class="gather-mark" aria-hidden="true">
                <PlaceArt v-if="row.gatherAll" :code="'ZONE_' + row.skill + '_T' + band.tier" />
                <MaterialIcon v-else-if="itemArt(row.item)" :code="row.item" />
                <img v-else-if="skillArt[row.skill]" :src="skillArt[row.skill]" alt="" width="34" height="34" />
              </span>
              <span class="gather-copy">
                <strong>{{ row.gatherAll ? row.name : itemName(row.item) }}</strong>
                <small :class="{ 'locked-level': row.level > level }">{{ $t('games.homestead.workCard.level', { n: row.level }) }}</small>
              </span>
            </template>
          </ItemTiles>
          <div class="mastery" v-if="band.last && masteryRows.length">
            <h4>{{ $t('games.homestead.growth.master') }}</h4>
            <button
              type="button"
              v-for="row in masteryRows"
              :key="row.code"
              :class="{ 'is-locked': row.state === 'LOCKED', 'is-active': row.current || selected === row.code }"
              :data-hs-item="row.outputs?.[0]?.item || undefined"
              @click="open(row.code)"
              aria-haspopup="dialog"
            >
              <MaterialIcon :code="row.outputs[0]?.item" />
              <strong>{{ row.name }}</strong>
              <span>{{ $t('games.homestead.workCard.level', { n: row.level }) }}</span>
            </button>
          </div>
        </section>
      </div>
    </template>
  </WorkPane>
</template>

<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import WorkPane from './WorkPane.vue'
import ItemTiles from './ItemTiles.vue'
import MaterialIcon from './MaterialIcon.vue'
import PlaceArt from './PlaceArt.vue'
import { itemArt } from './productionArt'
import { skillArt } from './skillArt'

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
const catalog = ref(null)
const focus = ref('')
const masteryRows = computed(() => props.rows.filter((row) => !row.zone && row.level > 100))
const lines = computed(() => new Map(props.materials.map((mat) => [mat.item, mat.line])))
const stages = computed(() => props.jobs.filter((job) => job.targets.length === 1).sort((a, b) => a.tier - b.tier))
const bands = computed(() => {
  const actions = new Map(props.rows.map((row) => [row.code, row]))
  const scenes = new Map(props.rows.filter((row) => row.gatherAll).map((row) => [row.zoneTier, row]))
  return stages.value.map(({ tier, level, targets }, index) => {
    const last = index === stages.value.length - 1
    const scene = scenes.get(tier)
    const aux = props.jobs.find((job) => job.tier === tier && job.targets.length > 1)
    const rows = []
    for (const target of [...targets, ...(aux?.targets || [])]) {
      const line = lines.value.get(target.item)
      const row = actions.get(target.action)
      if (row) rows.push({ ...row, item: target.item, line, muted: row.state !== 'READY' })
    }
    if (scene) rows.push({ ...scene, accent: true, muted: scene.state !== 'READY' })
    return { tier, level, last, name: scene?.name, rows }
  })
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
function choose(row, open) {
  if (row.line && row.line !== 'MAIN') {
    focus.value = row.code
    remember()
  }
  open(row.code)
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
watch(
  concreteRequest,
  (code) => {
    if (!code) return
    nextTick(() => catalog.value?.querySelector('.hs-tile.is-chosen')?.scrollIntoView({ block: 'nearest' }))
  },
  { immediate: true },
)
</script>

<style scoped>
.gather-catalog {
  min-width: 0;
  container-type: inline-size;
}
.gather-scene + .gather-scene {
  margin-top: 16px;
}
.gather-heading {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  color: var(--color-text-secondary);
  font-size: 12px;
}
.gather-heading {
  gap: 6px 10px;
  margin-bottom: 6px;
}
.gather-heading h3 {
  font-size: 14px;
  color: var(--color-text);
  margin: 0;
}
.gather-heading small,
.gather-copy small {
  font-size: 12px;
}
.mastery {
  margin-top: 8px;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 6px;
}
.mastery h4 {
  grid-column: 1/-1;
  font-size: 13px;
  margin: 0;
  color: var(--color-text-secondary);
}
.mastery button {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 8px;
  padding: 8px 10px;
  font: inherit;
  font-size: 13px;
  text-align: start;
  cursor: pointer;
  border: 1px solid var(--hs-line);
  background: var(--color-card);
  border-radius: 8px;
  color: var(--color-text);
}
.mastery .is-locked,
.mastery small {
  color: var(--color-text-secondary);
}
.mastery button:hover,
.mastery .is-active {
  border-color: var(--gs-accent);
}
.mastery small {
  flex: 1 0 100%;
  font-size: 12px;
}
.gather-catalog .work-cards.hs-tiles {
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
}
.gather-catalog .work-cards :deep(.hs-tile) {
  --hs-material-size: 34px;
  display: flex;
  justify-content: flex-start;
  align-items: center;
  min-width: 0;
  gap: 8px;
  padding: 8px 10px;
  text-align: start;
}
.gather-catalog .work-cards :deep(.is-region) {
  border-color: color-mix(in srgb, var(--gs-accent) 55%, var(--color-border));
  background: color-mix(in srgb, var(--gs-accent) 7%, var(--color-card));
}
.gather-catalog .work-cards :deep(.hs-tile:is(:hover, :focus-visible, .is-chosen)) {
  border-color: var(--gs-accent);
  background: color-mix(in srgb, var(--gs-accent) 13%, var(--color-card));
}
.gather-mark {
  display: grid;
  flex: none;
}
.gather-mark :deep(.hs-place-icon),
.gather-mark img {
  width: var(--hs-material-size);
  height: var(--hs-material-size);
}
.gather-copy {
  display: grid;
  align-content: center;
  gap: 2px;
  min-width: 0;
  color: var(--color-text-secondary);
  font-size: 13px;
  overflow-wrap: anywhere;
}
.gather-copy strong {
  color: var(--color-text);
}
.gather-copy b {
  color: var(--leaf-ink);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}
html.ht-mode .gather-mark {
  display: none;
}
@container (max-width: 575px) {
  .gather-catalog .work-cards.hs-tiles {
    grid-template-columns: repeat(auto-fit, minmax(min(100%, 67px), 1fr));
    gap: 6px;
  }
  .gather-catalog .work-cards :deep(.hs-tile) {
    --hs-material-size: 32px;
    flex-direction: column;
    justify-content: center;
    align-items: center;
    padding: 8px 3px 6px;
    gap: 4px;
    text-align: center;
  }
  .gather-copy {
    gap: 3px;
  }
  .gather-copy strong {
    font-weight: 620;
    font-size: 12px;
    line-height: 1.35;
  }
}
.locked-level {
  color: var(--color-text-secondary);
}
</style>
