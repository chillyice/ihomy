<template>
  <div class="work-directory">
    <template v-if="picker">
      <!-- 拆解:左边虚线方框挑稀有物,右边操作卡常驻,点完直接开工,不再弹窗 -->
      <div v-if="pickerRows.length" class="hs-service">
        <ItemPicker
          :model-value="chosen"
          :label="$t('games.homestead.picker.recycleItem')"
          :placeholder="$t('games.homestead.picker.choose', { n: pickerRows.length })"
          :groups="pickerGroups"
          @update:model-value="openWork"
        />
        <div v-if="row" class="hs-inspector">
          <h3>{{ row.name }}</h3>
          <p class="work-metrics">
            <el-icon aria-hidden="true"><Timer /></el-icon>
            {{ $t('games.homestead.actionMeta', { s: preview ? +(preview.perMs / 1000).toFixed(2) : row.per, xp: preview?.xp ?? row.xp }) }}
          </p>
          <p v-if="row.tagText" class="work-state">{{ row.tagText }}</p>
          <div class="work-res">
            <section v-if="row.inputs.length" class="work-res-block">
              <h3>{{ $t('games.homestead.preparation.consume') }}</h3>
              <button
                v-for="need in row.inputs"
                :key="'in:' + need.item"
                type="button"
                class="work-res-row"
                :class="{ 'is-short': need.have < need.qty }"
                @click="$emit('inspect', need.item)"
              >
                <span class="work-res-art" aria-hidden="true">
                  <MaterialIcon v-if="materialArt[need.item]" :code="need.item" />
                  <el-icon v-else><Box /></el-icon>
                </span>
                <span class="work-res-name">{{ need.name }}</span>
                <b>{{ need.have }} / {{ need.qty }}</b>
              </button>
            </section>
            <section v-if="gainRows.length" class="work-res-block">
              <h3>{{ $t('games.homestead.preparation.gain') }}</h3>
              <button
                v-for="gain in gainRows"
                :key="gain.key"
                type="button"
                class="work-res-row"
                :class="{ 'is-rare': gain.rare }"
                @click="$emit('inspect', gain.item)"
              >
                <span class="work-res-art" aria-hidden="true">
                  <MaterialIcon v-if="materialArt[gain.item]" :code="gain.item" />
                  <el-icon v-else><Box /></el-icon>
                </span>
                <span class="work-res-name">{{ gain.name }}</span>
                <b>{{ gain.value }}</b>
              </button>
            </section>
          </div>
          <p v-if="preview" class="work-estimate">
            {{
              $t('games.homestead.preparation.rates', {
                xp: preview.xpPerHour,
                qty: preview.outputPerHour,
                pct: (preview.saveBp || 0) / 100,
              })
            }}
          </p>
          <button v-else-if="previewFailed" type="button" class="work-retry" @click="retry++">
            {{ $t('games.homestead.preparation.retry') }}
          </button>
          <p v-else class="work-level" role="status">{{ $t('common.loading') }}</p>
          <div class="action-buttons">
            <button
              type="button"
              class="hs-card-go"
              :class="{ 'is-stop': row.current }"
              :disabled="busy || (!row.current && row.state !== 'READY')"
              @click="perform(row.current ? 'STOP' : 'START')"
            >
              {{ row.current ? $t('games.homestead.stop') : $t('games.homestead.start') }}
            </button>
          </div>
        </div>
        <div v-else class="hs-inspector is-idle">
          <h3>{{ $t('games.homestead.picker.idleTitle') }}</h3>
          <p class="hs-empty">{{ $t('games.homestead.picker.recycleHint') }}</p>
          <div class="action-buttons">
            <button type="button" class="hs-card-go" disabled>{{ $t('games.homestead.start') }}</button>
          </div>
        </div>
      </div>
      <p v-else class="hs-empty">{{ $t('games.homestead.workshop.recycleEmpty') }}</p>
    </template>
    <div v-else class="work-layout" :class="{ 'hs-place-dir': !!region }">
      <!-- 采集地区目录:左列竖排(图标 + 地区名),右侧摆这一带的活 -->
      <nav v-if="region" class="hs-place-list work-zones" :aria-label="$t('games.homestead.workshop.stage.ZONE')">
        <button
          v-for="group in regions"
          :key="group.key"
          type="button"
          class="hs-place-item"
          :class="{ 'is-on': group.key === region.key, 'is-locked': group.locked }"
          :aria-pressed="group.key === region.key"
          @click="pickedRegion = group.key"
        >
          <span class="hs-place-art" aria-hidden="true">
            <PlaceArt :code="group.key" :size="32" />
          </span>
          <span class="hs-place-copy">
            <strong>{{ group.name }}</strong>
            <small>{{ $t('games.homestead.level', { n: group.level }) }}</small>
          </span>
        </button>
      </nav>
      <div class="hs-place-body work-zone-body">
        <div v-if="staged.length" class="action-tabs work-stages" role="group" :aria-label="$t('games.homestead.tabWork')">
          <button
            v-for="part in staged"
            :key="part.stage"
            type="button"
            :class="{ 'is-on': stage === part.stage }"
            :aria-pressed="stage === part.stage"
            @click="stage = part.stage"
          >
            {{ $t('games.homestead.workshop.stage.' + part.stage) }}
          </button>
        </div>
        <ItemTiles
          class="work-cards"
          :rows="pageTiles"
          :selected="isOpen ? chosen : ''"
          :label="catalogLabel"
          @select="openWork($event.code)"
        >
          <template #default="{ row: job }">
            <span class="work-mark" aria-hidden="true">
              <PlaceArt v-if="job.zone" :code="job.code" class="work-place-art" />
              <MaterialIcon v-else-if="materialArt[job.outputItem]" :code="job.outputItem" />
              <img v-else-if="skillArt[job.skill]" :src="skillArt[job.skill]" alt="" width="34" height="34" />
              <el-icon v-else><Box /></el-icon>
            </span>
            <span class="work-copy">
              <strong>{{ job.name }}</strong>
              <small>{{ job.tagText || job.badge }}</small>
            </span>
          </template>
        </ItemTiles>
        <el-pagination
          v-if="catalog.length > catalogSize"
          v-model:current-page="catalogPage"
          size="small"
          :page-size="catalogSize"
          :total="catalog.length"
          layout="prev, slot, next"
          class="work-pages"
        >
          <span>{{ catalogPage }} / {{ Math.ceil(catalog.length / catalogSize) }}</span>
        </el-pagination>
      </div>
    </div>

    <ActionDialog v-if="!picker" v-model="isOpen" :title="row?.name || ''">
      <template v-if="row">
        <div class="work-brief">
          <p class="work-metrics">
            <el-icon aria-hidden="true"><Timer /></el-icon>
            {{ $t('games.homestead.actionMeta', { s: preview ? +(preview.perMs / 1000).toFixed(2) : row.per, xp: preview?.xp ?? row.xp }) }}
          </p>
          <small class="work-level">{{ $t('games.homestead.preparation.levels', { need: row.level, current: row.currentLevel }) }}</small>
          <p v-if="row.tagText" class="work-state">{{ row.tagText }}</p>
          <div class="work-fields">
            <LoadoutSelect v-model="loadoutIndex" :loadouts="loadouts" />
            <label v-if="!picker" class="work-runs">
              <span>{{ $t('games.homestead.queue.times') }}</span>
              <input
                :value="runTimes"
                type="text"
                inputmode="numeric"
                autocomplete="off"
                maxlength="4"
                :placeholder="$t('games.homestead.queue.timesHint')"
                @input="runTimes = digitsOnly($event.target.value)"
              />
            </label>
          </div>
        </div>
        <div class="work-res">
          <section v-if="row.inputs.length" class="work-res-block">
            <h3>{{ $t('games.homestead.preparation.consume') }}</h3>
            <button
              v-for="need in row.inputs"
              :key="'in:' + need.item"
              type="button"
              class="work-res-row"
              :class="{ 'is-short': need.have < need.qty }"
              @click="$emit('inspect', need.item)"
            >
              <span class="work-res-art" aria-hidden="true">
                <MaterialIcon v-if="materialArt[need.item]" :code="need.item" />
                <el-icon v-else><Box /></el-icon>
              </span>
              <span class="work-res-name">{{ need.name }}</span>
              <b>{{ need.have }} / {{ need.qty }}</b>
            </button>
          </section>
          <section v-if="gainRows.length" class="work-res-block">
            <h3>{{ $t('games.homestead.preparation.gain') }}</h3>
            <button
              v-for="gain in gainRows"
              :key="gain.key"
              type="button"
              class="work-res-row"
              :class="{ 'is-rare': gain.rare }"
              @click="$emit('inspect', gain.item)"
            >
              <span class="work-res-art" aria-hidden="true">
                <MaterialIcon v-if="materialArt[gain.item]" :code="gain.item" />
                <el-icon v-else><Box /></el-icon>
              </span>
              <span class="work-res-name">{{ gain.name }}</span>
              <b>{{ gain.value }}</b>
            </button>
          </section>
        </div>
        <p v-if="preview" class="work-estimate">
          {{
            $t('games.homestead.preparation.rates', {
              xp: preview.xpPerHour,
              qty: preview.outputPerHour,
              pct: (preview.saveBp || 0) / 100,
            })
          }}
        </p>
        <button v-else-if="previewFailed" type="button" class="work-retry" @click="retry++">
          {{ $t('games.homestead.preparation.retry') }}
        </button>
        <p v-else class="work-level" role="status">{{ $t('common.loading') }}</p>
        <ul v-if="bonusRows.length" class="work-bonus-list">
          <li v-for="entry in bonusRows" :key="entry.key">
            <small>{{ entry.label }}</small>
            <span>{{ entry.value }}</span>
          </li>
        </ul>
      </template>
      <template #footer>
        <div v-if="row" class="action-buttons">
          <button
            v-if="!picker"
            type="button"
            class="work-queue"
            :disabled="busy || queueFull || row.state !== 'READY'"
            @click="perform('QUEUE')"
          >
            {{ queueFull ? $t('games.homestead.queue.full') : $t('games.homestead.queue.add') }}
          </button>
          <button
            type="button"
            class="hs-card-go"
            :class="{ 'is-stop': row.current }"
            :disabled="busy || (!row.current && row.state !== 'READY')"
            @click="perform(row.current ? 'STOP' : 'START')"
          >
            {{ row.current ? $t('games.homestead.stop') : $t('games.homestead.start') }}
          </button>
        </div>
      </template>
    </ActionDialog>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { homesteadApi } from '@/api'
import LoadoutSelect from './LoadoutSelect.vue'
import { useI18n } from 'vue-i18n'
import { Box, Timer } from '@element-plus/icons-vue'
import ItemTiles from './ItemTiles.vue'
import PlaceArt from './PlaceArt.vue'
import MaterialIcon from './MaterialIcon.vue'
import { materialArt } from './materialArt'
import ActionDialog from './ActionDialog.vue'
import ItemPicker from './ItemPicker.vue'
import { buildRegions } from './workRegions'
import { skillArt } from './skillArt'
import { digitsOnly } from '@/utils/games/homesteadTimes'
const { t } = useI18n()
const props = defineProps({
  actionRows: Array,
  initialWork: String,
  /** 任务页「前往」预填的执行次数(0 表示不预填) */
  initialRuns: { type: Number, default: 0 },
  /** 每次「前往」自增,保证同一项工作连点两次也能重新打开并按新次数预填 */
  initialSeq: { type: Number, default: 0 },
  snapshotTime: Number,
  loadouts: Array,
  busy: Boolean,
  startAction: Function,
  stopAction: Function,
  enqueueAction: Function,
  /** 队列明细显示在顶部「当前工作」卡里,这里只留加入队列按钮的满员状态 */
  queueFull: Boolean,
  /** 只有加工/精炼手艺分「初步加工 / 二次加工」;采集、战斗、服务仍是一张平铺网格 */
  stageSplit: Boolean,
  /** 采集技能:先挑地区,再摆这一带的单采工作,地区动作排在最后(扫一片随机出一件) */
  zoneSplit: Boolean,
  /** 拆解页:先选背包里有的稀有物,再展开该物品的拆解面板 */
  picker: Boolean,
})
const emit = defineEmits(['inspect', 'prepared'])
const isOpen = ref(false)
const chosen = ref('')
const row = computed(() => props.actionRows.find((r) => r.code === chosen.value))
const runTimes = ref('')
const loadoutIndex = ref(null)
const runTimesValue = computed(() => {
  const count = Math.floor(Number(runTimes.value))
  return Number.isFinite(count) ? Math.min(9999, Math.max(0, count)) : 0
})
const pickerRows = computed(() => props.actionRows.filter((r) => r.current || r.inputs.some((need) => Number(need.have) > 0)))
const pickerGroups = computed(() => [
  {
    key: 'RECYCLE',
    name: t('games.homestead.workshop.recycle'),
    rows: pickerRows.value.map((r) => ({ key: r.code, name: r.name, badge: '×' + (Number(r.inputs[0]?.have) || 0) })),
  },
])
const regions = computed(() => (props.zoneSplit ? buildRegions(props.actionRows) : []))
const pickedRegion = ref('')
const region = computed(
  () =>
    regions.value.find((group) => group.key === pickedRegion.value) ||
    regions.value.find((group) => group.zone.current || group.rows.some((r) => r.current)) ||
    regions.value.find((group) => !group.locked) ||
    regions.value[0],
)
const stage = ref('FIRST')
const staged = computed(() => {
  if (!props.stageSplit) return []
  const groups = [
    { stage: 'FIRST', rows: props.actionRows.filter((r) => r.stage !== 'SECOND') },
    { stage: 'SECOND', rows: props.actionRows.filter((r) => r.stage === 'SECOND') },
  ]
  return groups.every((group) => group.rows.length > 1) ? groups : []
})
const catalog = computed(() => {
  if (region.value) return [...region.value.rows, region.value.zone]
  return staged.value.find((part) => part.stage === stage.value)?.rows || props.actionRows
})
const catalogLabel = computed(
  () => region.value?.name || t(staged.value.length ? 'games.homestead.workshop.stage.' + stage.value : 'games.homestead.tabWork'),
)
const catalogPage = ref(1)
const shortViewport = window.matchMedia?.('(max-height: 530px)')
const compact = ref(!!shortViewport?.matches)
function updateViewport(event) {
  compact.value = event.matches
}
onMounted(() => shortViewport?.addEventListener('change', updateViewport))
onBeforeUnmount(() => shortViewport?.removeEventListener('change', updateViewport))
const catalogSize = computed(() => (compact.value ? 4 : 6))
const pageTiles = computed(() =>
  catalog.value.slice((catalogPage.value - 1) * catalogSize.value, catalogPage.value * catalogSize.value).map((r) => ({
    ...r,
    outputItem: r.outputs?.[0]?.item,
    badge: r.current
      ? t('games.homestead.current')
      : r.zone
        ? t('games.homestead.workshop.regionBadge')
        : t('games.homestead.level', { n: r.level }),
    accent: r.zone,
    muted: r.state !== 'READY',
  })),
)
watch(
  [() => region.value?.key, stage, catalogSize],
  () => {
    catalogPage.value = 1
  },
  { flush: 'sync' },
)
watch(
  () => catalog.value.length,
  (length) => {
    catalogPage.value = Math.max(1, Math.min(catalogPage.value, Math.ceil(length / catalogSize.value)))
  },
)
watch(row, (value) => {
  if (!value) isOpen.value = false
})
function openWork(code) {
  if (!props.actionRows.some((r) => r.code === code)) return
  chosen.value = code
  runTimes.value = ''
  loadoutIndex.value = null
  // 拆解页是内联操作卡,选中即展开,不再弹对话框
  isOpen.value = !props.picker
}
async function perform(operation) {
  const code = row.value?.code
  if (!code || props.busy) return
  let result
  if (operation === 'STOP') result = await props.stopAction()
  else if (operation === 'QUEUE') result = await props.enqueueAction(code, runTimesValue.value)
  else result = await props.startAction(code, props.picker ? 0 : runTimesValue.value, loadoutIndex.value)
  if (result && chosen.value === code) isOpen.value = false
}
const preview = ref(null)
const previewFailed = ref(false)
const retry = ref(0)
watch(
  [() => (isOpen.value || props.picker ? row.value?.code : null), () => props.snapshotTime, retry],
  async ([code], _, onCleanup) => {
    let active = true
    onCleanup(() => {
      active = false
    })
    if (preview.value?.code !== code) preview.value = null
    previewFailed.value = false
    if (!code) return
    try {
      const result = await homesteadApi.actionPreview(code)
      if (active) preview.value = result
    } catch {
      if (active) {
        preview.value = null
        previewFailed.value = true
      }
    }
  },
  { immediate: true },
)
const bonusLabels = {
  speedBp: 'speed',
  xpBp: 'xp',
  yieldBp: 'yield',
  rareBp: 'rare',
  efficiencyBp: 'efficiency',
  saveBp: 'save',
  powerBp: 'power',
  sellBonusBp: 'sell',
  extraCapHours: 'cap',
  taskSpeedBp: 'taskSpeed',
  taskDamageBp: 'taskDamage',
}
const gainRows = computed(() => {
  const job = row.value
  if (!job) return []
  // 地区采集按候选池等概率出件,单件采集按固定产量;稀有产出单列并标百分率
  const yields = job.zone
    ? job.poolRows.map((out) => ({ key: 'pool:' + out.item, item: out.item, name: out.name, value: `${out.percent}%` }))
    : job.outputs.map((out) => ({ key: 'out:' + out.item, item: out.item, name: out.name, value: `×${out.qty}` }))
  return [
    ...yields,
    ...job.rareRows.map((rare) => ({
      key: 'rare:' + rare.item,
      item: rare.item,
      name: rare.text,
      value: `${rare.percent}%`,
      rare: true,
    })),
  ]
})
const bonusRows = computed(() => {
  const entries = []
  if (row.value?.toolText) entries.push({ key: 'tool', label: t('games.homestead.preparation.TOOL'), value: row.value.toolText })
  for (const [source, stats] of Object.entries(preview.value?.bonusRows || {})) {
    for (const [stat, name] of Object.entries(bonusLabels)) {
      if (!(stats[stat] > 0)) continue
      const label = t('games.homestead.bonus.' + name)
      const value =
        stat === 'extraCapHours'
          ? t('games.homestead.bonusCap', { label, h: stats[stat] })
          : t('games.homestead.bonusValue', { label, p: stats[stat] / 100 })
      entries.push({ key: source + ':' + stat, label: t('games.homestead.preparation.' + source), value })
    }
  }
  return entries
})
// 村口推荐与任务「前往」可能属于任意地区或加工阶段；关闭弹窗时应看到刚点的那一项。
watch(
  () => [props.initialWork, props.initialSeq],
  ([code]) => {
    const job = code ? props.actionRows.find((candidate) => candidate.code === code) : null
    if (!job) return
    const group = regions.value.find((group) => group.key === job.code || group.rows.some((candidate) => candidate.code === job.code))
    if (group) pickedRegion.value = group.key
    if (staged.value.length) stage.value = job.stage === 'SECOND' ? 'SECOND' : 'FIRST'
    const index = catalog.value.findIndex((candidate) => candidate.code === job.code)
    if (index >= 0) catalogPage.value = Math.floor(index / catalogSize.value) + 1
    openWork(job.code)
    if (props.initialRuns > 0) runTimes.value = String(Math.min(9999, Math.floor(props.initialRuns)))
    emit('prepared')
  },
  { immediate: true },
)
</script>

<style scoped>
.work-directory {
  display: grid;
  align-content: start;
  gap: 12px;
}
.work-layout {
  display: grid;
  align-content: start;
  gap: 12px;
  min-width: 0;
}
.work-runs input {
  max-width: 100%;
  min-width: 0;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  padding: 5px 8px;
  color: var(--color-text);
  background: var(--color-card);
  font: inherit;
}
.work-cards.hs-tiles {
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}
.work-cards :deep(.hs-tile) {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  gap: 9px;
  min-height: 55px;
  padding: 8px;
  text-align: start;
  background: var(--color-card);
  box-shadow: none;
}
.work-mark {
  --hs-material-size: 100%;
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 8px;
  color: var(--gs-accent);
  background: color-mix(in srgb, var(--gs-accent) 10%, var(--color-card));
}
.work-mark .work-place-art {
  width: 100%;
  height: 100%;
}
.work-mark img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: contain;
}
html.ht-mode .work-mark {
  display: none;
}
.work-stages {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
}
.work-stages button {
  padding: 5px 12px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: var(--color-card);
  color: var(--color-text-secondary);
  font: inherit;
  font-size: 13px;
  cursor: pointer;
}
.work-stages button.is-on {
  border-color: var(--gs-accent);
  color: var(--gs-accent);
  font-weight: 650;
}
.work-copy {
  display: grid;
  align-content: center;
  gap: 2px;
  min-width: 0;
  overflow-wrap: anywhere;
}
.work-copy strong {
  font-size: 13px;
  font-weight: 650;
}
.work-copy small,
.work-level {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.work-pages {
  justify-self: center;
  justify-content: center;
  gap: 8px;
  font-variant-numeric: tabular-nums;
}
.work-pages span {
  min-width: 3em;
  text-align: center;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.work-brief {
  display: grid;
  gap: 6px;
}
.work-state,
.work-estimate,
.work-metrics,
p.work-level {
  margin: 0;
  font-size: 13px;
}
.work-state,
.work-res-row.is-short {
  color: var(--color-danger);
}
.work-metrics {
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--color-text);
  font-weight: 600;
}
.work-fields {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  align-items: end;
  gap: 8px;
}
.work-fields :deep(.hs-loadout-select) {
  display: grid;
  gap: 4px;
  min-width: 0;
  font-size: 12px;
}
.work-fields :deep(select) {
  min-width: 0;
  width: 100%;
  min-height: 32px;
  box-sizing: border-box;
}
.work-runs {
  display: grid;
  gap: 4px;
  min-width: 0;
  font-size: 12px;
}
.work-runs input {
  min-width: 0;
  width: 100%;
  min-height: 32px;
  box-sizing: border-box;
}
.work-res {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(160px, 1fr));
  gap: 10px;
  margin-top: 10px;
}
.work-res-block {
  display: grid;
  align-content: start;
  gap: 4px;
  min-width: 0;
}
.work-res-block h3 {
  margin: 0 0 2px;
  font-size: 12px;
  font-weight: 650;
  color: var(--color-text-secondary);
}
.work-res-row {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
  margin: 0;
  padding: 4px 7px;
  border: 1px solid var(--color-border);
  border-radius: 7px;
  color: var(--color-text);
  background: var(--color-card);
  font: inherit;
  font-size: 13px;
  text-align: start;
  cursor: pointer;
  overflow-wrap: anywhere;
}
.work-res-row:hover {
  border-color: var(--gs-accent);
}
.work-res-art {
  --hs-material-size: 22px;
  flex: none;
  display: grid;
  place-items: center;
  width: 22px;
  height: 22px;
  color: var(--color-text-secondary);
}
.work-res-name {
  flex: 1 1 auto;
  min-width: 0;
}
.work-res-row b {
  flex: none;
  font-variant-numeric: tabular-nums;
  font-weight: 600;
}
.work-res-row.is-rare {
  border-style: dashed;
  border-color: color-mix(in srgb, var(--gs-accent) 45%, var(--color-border));
}
.work-estimate {
  margin-top: 10px;
}
.work-bonus-list {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 4px 10px;
  margin: 8px 0 0;
  padding: 0;
  list-style: none;
}
.work-bonus-list li {
  display: flex;
  justify-content: space-between;
  gap: 6px;
  min-width: 0;
  font-size: 12px;
}
.work-bonus-list small {
  color: var(--color-text-secondary);
}
.work-bonus-list span {
  flex: none;
  font-variant-numeric: tabular-nums;
}
.work-queue,
.work-retry {
  font: inherit;
  font-size: 13px;
  padding: 5px 10px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  color: var(--color-text);
  background: var(--color-card);
  cursor: pointer;
}
/* 拆解卡里的开工按钮和弹窗底部同宽 */
.action-buttons {
  display: flex;
  width: 100%;
  gap: 8px;
}
.action-buttons > button {
  flex: 1;
  min-height: 38px;
}
.work-queue:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}
@media (max-width: 680px) {
  .work-cards.hs-tiles {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  /* 地区目录占掉一列后,右侧只够一列活计卡 */
  .work-layout.hs-place-dir .work-cards.hs-tiles {
    grid-template-columns: minmax(0, 1fr);
  }
}
@media (max-height: 530px) and (orientation: landscape) {
  .work-directory,
  .work-layout {
    gap: 5px;
  }
  .work-zone-body {
    gap: 4px;
  }
  .work-zones {
    max-height: min(52vh, 200px);
  }
  .work-cards.hs-tiles {
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 4px;
  }
  .work-cards :deep(.hs-tile) {
    gap: 5px;
    min-height: 40px;
    padding: 4px;
  }
  .work-mark {
    width: 24px;
    height: 24px;
  }
  .work-copy strong {
    font-size: 12px;
  }
  .work-copy small {
    font-size: 11px;
  }
  .work-brief {
    grid-template-columns: 1fr auto;
    align-items: center;
    gap: 4px;
  }
  .work-fields,
  .work-state {
    grid-column: 1/-1;
  }
  .work-fields {
    gap: 6px;
  }
  .work-res {
    gap: 6px;
    margin-top: 6px;
  }
  .work-res-row {
    padding: 2px 6px;
  }
}
</style>
