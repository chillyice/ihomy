<template>
  <div :class="picker ? 'hs-service' : 'hs-bench'">
    <template v-if="picker">
      <!-- 拆解:先在选择框里挑一件背包里有的稀有物,选中后才展开拆解面板 -->
      <ItemPicker
        v-if="pickerRows.length"
        v-model="chosen"
        :label="$t('games.homestead.picker.recycleItem')"
        :placeholder="$t('games.homestead.picker.choose', { n: pickerRows.length })"
        :groups="pickerGroups"
      />
      <p v-else class="hs-empty">{{ $t('games.homestead.workshop.recycleEmpty') }}</p>
    </template>
    <div v-else class="hs-bench-list">
      <section v-if="regions.length">
        <h3 class="hs-sub">{{ $t('games.homestead.workshop.stage.ZONE') }}</h3>
        <div class="hs-work-choices" role="group" :aria-label="$t('games.homestead.workshop.stage.ZONE')">
          <button
            v-for="group in regions"
            :key="group.key"
            type="button"
            class="hs-filter-chip work-stop"
            :class="{ 'is-on': group.key === region?.key, 'is-locked': group.locked }"
            :aria-pressed="group.key === region?.key"
            @click="pickRegion(group)"
          >
            <el-icon aria-hidden="true"><Lock v-if="group.locked" /><Location v-else /></el-icon>
            <span>{{ group.name }}</span>
            <small v-if="group.locked">{{ $t('games.homestead.level', { n: group.level }) }}</small>
          </button>
        </div>
      </section>
      <section v-for="group in tileGroups" :key="group.key">
        <h3 v-if="group.heading" class="hs-sub">{{ group.label }}</h3>
        <ItemTiles class="work-cards" :rows="group.tiles" :selected="row?.code" :label="group.label" @select="chosen = $event.code">
          <template #default="{ row: job }">
            <span class="work-name">
              <el-icon aria-hidden="true">
                <Timer v-if="job.current" /><Lock v-else-if="job.state === 'LOCKED'" /><Location v-else-if="job.zone" /><Box v-else />
              </el-icon>
              {{ job.name }}
            </span>
            <small>{{ job.tagText || job.badge }}</small>
          </template>
        </ItemTiles>
      </section>
    </div>
    <article v-if="row" class="hs-inspector">
      <header class="hs-card-head">
        <h3 class="hs-card-name">{{ row.name }}</h3>
        <span class="hs-card-lv">{{ $t('games.homestead.preparation.levels', { need: row.level, current: row.currentLevel }) }}</span>
      </header>
      <p v-if="row.state !== 'READY'" class="hs-card-tag" :class="'is-' + row.state.toLowerCase()">{{ row.tagText }}</p>
      <p class="hs-card-line work-metrics">
        <el-icon aria-hidden="true"><Timer /></el-icon
        >{{ $t('games.homestead.actionMeta', { s: preview ? +(preview.perMs / 1000).toFixed(2) : row.per, xp: preview?.xp ?? row.xp }) }}
      </p>
      <template v-if="preview">
        <p>
          {{
            $t('games.homestead.preparation.rates', { xp: preview.xpPerHour, qty: preview.outputPerHour, pct: preview.efficiencyBp / 100 })
          }}
        </p>
        <details>
          <summary>{{ $t('games.homestead.preparation.bonuses') }}</summary>
          <p v-if="!bonusRows.length">{{ $t('games.homestead.preparation.noBonuses') }}</p>
          <p v-for="group in bonusRows" :key="group.key">{{ $t('games.homestead.preparation.' + group.key) }} · {{ group.text }}</p>
        </details>
      </template>
      <button v-else-if="previewFailed" type="button" class="hs-mini" @click="retry++">
        {{ $t('games.homestead.preparation.retry') }}
      </button>
      <template v-if="row.battleText">
        <p class="hs-card-line is-battle">{{ row.battleText }} · {{ $t('games.homestead.weakTo', { types: row.weakText }) }}</p>
        <details class="hs-defenses">
          <summary>{{ $t('games.homestead.compareStyles') }}</summary>
          <table>
            <thead>
              <tr>
                <th v-for="column in ['style', 'hit', 'evade', 'resist']" :key="column" scope="col">
                  {{ $t('games.homestead.defenseColumns.' + column) }}
                </th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="defense in row.defenseRows" :key="defense.type">
                <th scope="row">
                  {{ defense.name }} <small v-if="defense.equipped">({{ $t('games.homestead.current') }})</small>
                </th>
                <td>{{ defense.hitBp / 100 }}%</td>
                <td>{{ defense.dodgeBp / 100 }}%</td>
                <td>{{ defense.resistBp / 100 }}%</td>
              </tr>
            </tbody>
          </table>
        </details>
      </template>
      <div v-if="row.inputs.length" class="hs-recipe-line">
        <strong>{{ $t('games.homestead.workshop.inputs') }}</strong>
        <button
          v-for="need in row.inputs"
          :key="need.item"
          class="hs-mini"
          :class="{ 'hs-short': need.have < need.qty }"
          @click="$emit('inspect', need.item)"
        >
          {{ need.name }} · {{ need.have }} / {{ need.qty }}
        </button>
      </div>
      <div v-if="row.zone" class="hs-recipe-line">
        <strong>{{ $t('games.homestead.workshop.zonePool') }}</strong>
        <button v-for="out in row.poolRows" :key="out.item" class="hs-mini" @click="$emit('inspect', out.item)">
          {{ out.name }} · {{ out.percent }}%
        </button>
      </div>
      <div v-else class="hs-recipe-line">
        <strong>{{ $t('games.homestead.workshop.outputs') }}</strong>
        <button v-for="out in row.outputs" :key="out.item" class="hs-mini" @click="$emit('inspect', out.item)">
          {{ out.name }} ×{{ out.qty }}
        </button>
      </div>
      <p v-for="(rare, ri) in row.rareRows" :key="ri" class="hs-card-line is-rare">
        <button type="button" class="hs-mini" @click="$emit('inspect', rare.item)">
          {{ $t('games.homestead.actionRare', { p: rare.percent, list: rare.text }) }}
        </button>
      </p>
      <p v-if="row.missingText" class="hs-card-line is-warn">
        {{ $t('games.homestead.actionMissing', { list: row.missingText }) }}
      </p>
      <p v-if="row.toolText" class="hs-card-line is-tool">{{ row.toolText }}</p>
      <LoadoutSelect v-model="loadoutIndex" :loadouts="loadouts" />
      <div v-if="!picker" class="hs-run-row">
        <label class="hs-runs">
          <span>{{ $t('games.homestead.queue.times') }}</span>
          <input
            v-model="runTimes"
            class="hs-runs-input"
            type="number"
            inputmode="numeric"
            min="1"
            max="9999"
            step="1"
            :placeholder="$t('games.homestead.queue.timesHint')"
          />
          <em>{{ $t('games.homestead.queue.timesUnit') }}</em>
        </label>
        <button
          type="button"
          class="hs-card-go"
          :class="{ 'is-stop': row.current }"
          :disabled="busy || (!row.current && row.state !== 'READY')"
          @click="row.current ? stopAction() : startAction(row.code, runTimesValue, loadoutIndex)"
        >
          {{ row.current ? $t('games.homestead.stop') : $t('games.homestead.start') }}
        </button>
        <!-- 有活在干时就在开工后面排下一件,不打断正在做的 -->
        <button
          type="button"
          class="hs-queue-add"
          :disabled="busy || queueFull || row.state !== 'READY'"
          @click="enqueueAction(row.code, runTimesValue)"
        >
          {{ queueFull ? $t('games.homestead.queue.full') : $t('games.homestead.queue.add') }}
        </button>
      </div>
      <!-- 拆解页只处理挑中的那件稀有物,没有次数和队列 -->
      <button
        v-else
        type="button"
        class="hs-card-go"
        :class="{ 'is-stop': row.current }"
        :disabled="busy || (!row.current && row.state !== 'READY')"
        @click="row.current ? stopAction() : startAction(row.code, 0, loadoutIndex)"
      >
        {{ row.current ? $t('games.homestead.stop') : $t('games.homestead.start') }}
      </button>
    </article>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { homesteadApi } from '@/api'
import LoadoutSelect from './LoadoutSelect.vue'
import { useI18n } from 'vue-i18n'
import { Box, Location, Lock, Timer } from '@element-plus/icons-vue'
import ItemTiles from './ItemTiles.vue'
import ItemPicker from './ItemPicker.vue'
import { buildRegions } from './workRegions'
const { t } = useI18n()
const props = defineProps({
  actionRows: Array,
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
defineEmits(['inspect'])
const chosen = ref('')
/** 开工/加入队列共用的「执行 x 次」:空或 0 = 不限(做到材料断掉) */
const runTimes = ref('')
const runTimesValue = computed(() => {
  const n = Math.floor(Number(runTimes.value))
  if (!Number.isFinite(n) || n <= 0) return 0
  return Math.min(n, 9999)
})
const pickerRows = computed(() => props.actionRows.filter((r) => r.inputs.some((need) => Number(need.have) > 0)))
const pickerGroups = computed(() => [
  {
    key: 'RECYCLE',
    name: t('games.homestead.workshop.recycle'),
    rows: pickerRows.value.map((r) => ({ key: r.code, label: `${r.name} ×${Number(r.inputs[0]?.have) || 0}` })),
  },
])
const tile = (r) => ({
  ...r,
  badge: r.current
    ? t('games.homestead.current')
    : r.zone
      ? t('games.homestead.workshop.regionBadge')
      : t('games.homestead.level', { n: r.level }),
  accent: !!r.zone,
  muted: r.state !== 'READY',
})
const tiles = computed(() => props.actionRows.map(tile))
// 初步加工(本阶原料直接做)与二次加工(吃掉加工/精炼品)分成两块,和工具/装备拆栏同一套排法
// 任一档只剩一条时小标题比内容还抢眼(酿造压浆、炼金研粉就是这种),这种手艺直接平铺
const staged = computed(() => {
  if (!props.stageSplit) return []
  const groups = [
    { stage: 'FIRST', rows: props.actionRows.filter((r) => r.stage !== 'SECOND') },
    { stage: 'SECOND', rows: props.actionRows.filter((r) => r.stage === 'SECOND') },
  ]
  return groups.every((group) => group.rows.length > 1) ? groups.map((group) => ({ ...group, tiles: group.rows.map(tile) })) : []
})
// 采集地区:同阶的单采工作、特产与地区动作合成一块,先挑地区再挑活
const regions = computed(() => (props.zoneSplit ? buildRegions(props.actionRows) : []))
const pickedRegion = ref('')
const region = computed(() => {
  return (
    regions.value.find((group) => group.key === pickedRegion.value) ||
    regions.value.find((group) => group.zone.current || group.rows.some((r) => r.current)) ||
    regions.value.find((group) => !group.locked) ||
    regions.value[0]
  )
})
const tileGroups = computed(() => {
  const group = region.value
  if (group) return [{ key: group.key, label: group.name, heading: true, tiles: [...group.rows, group.zone].map(tile) }]
  if (staged.value.length)
    return staged.value.map((part) => ({
      key: part.stage,
      label: t('games.homestead.workshop.stage.' + part.stage),
      heading: true,
      tiles: part.tiles,
    }))
  return [{ key: 'all', label: t('games.homestead.tabWork'), tiles: tiles.value }]
})
const row = computed(() => {
  const group = region.value
  const choices = group ? [...group.rows, group.zone] : props.actionRows
  return choices.find((r) => r.code === chosen.value) || (props.picker ? null : choices.find((r) => r.current) || choices[0])
})
const loadoutIndex = ref(null)
const preview = ref(null)
const previewFailed = ref(false)
const retry = ref(0)
watch(
  [() => row.value?.code, () => props.snapshotTime, retry],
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
  powerBp: 'power',
  sellBonusBp: 'sell',
  extraCapHours: 'cap',
  taskSpeedBp: 'taskSpeed',
  taskDamageBp: 'taskDamage',
}
const bonusRows = computed(() =>
  Object.entries(preview.value?.bonusRows || {}).map(([key, stats]) => {
    const values = Object.entries(bonusLabels)
      .filter(([stat]) => stats[stat] > 0)
      .map(([stat, label]) => {
        const name = t('games.homestead.bonus.' + label)
        return stat === 'extraCapHours'
          ? t('games.homestead.bonusCap', { label: name, h: stats[stat] })
          : t('games.homestead.bonusValue', { label: name, p: stats[stat] / 100 })
      })
    return { key, text: values.join(' · ') || '—' }
  }),
)

function pickRegion(group) {
  pickedRegion.value = group.key
  const first = group.rows.find((one) => one.state === 'READY') || group.rows[0]
  chosen.value = (first || group.zone).code
}
</script>

<style scoped>
.work-stop,
.work-name,
.work-metrics {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}
.work-cards.hs-tiles {
  grid-template-columns: repeat(auto-fill, minmax(min(126px, 100%), 1fr));
}
.hs-bench-list .work-cards :deep(.hs-tile) {
  align-content: center;
  justify-items: start;
  min-height: 52px;
  padding: 6px 9px;
  gap: 3px;
  text-align: start;
  background: var(--color-card);
  box-shadow: none;
}
.hs-bench-list .work-cards :deep(.hs-tile.is-chosen) {
  border-color: var(--gs-accent);
  background: color-mix(in srgb, var(--gs-accent) 9%, var(--color-card));
}
.work-name {
  font-weight: 650;
}
.work-cards small {
  color: var(--color-text-secondary);
}
.hs-defenses summary {
  cursor: pointer;
}
.hs-defenses table {
  margin-block: 0.5rem;
  width: 100%;
  font-variant-numeric: tabular-nums;
}
.hs-defenses th,
.hs-defenses td {
  text-align: end;
  padding: 0.2rem;
}
.hs-defenses th:first-child {
  text-align: start;
}

/* 开工一行:左边「执行 x 次」,右边开工/收工;空着就一直做 */
.hs-run-row {
  display: flex;
  width: 100%;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  padding-top: 10px;
  border-top: 1px dashed var(--color-border);
}
.hs-runs {
  display: flex;
  align-items: center;
  gap: 4px;
  flex: 1 0 100%;
  font-size: 11px;
  color: var(--color-text-secondary);
  white-space: nowrap;
}
.hs-runs-input {
  width: 110px;
  max-width: 55%;
  height: 30px;
  padding: 0 4px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: none;
  color: var(--color-text);
  font: inherit;
  font-size: 12px;
  text-align: center;
  appearance: textfield;
  -moz-appearance: textfield;
}
.hs-runs-input::-webkit-outer-spin-button,
.hs-runs-input::-webkit-inner-spin-button {
  appearance: none;
  margin: 0;
}
.hs-run-row .hs-card-go {
  flex: 1;
  min-width: 0;
  margin-top: 0;
}
/* 加入队列紧跟开工,排在开工后面的次要按钮 */
.hs-queue-add {
  flex: 0 0 auto;
  height: 32px;
  padding: 0 10px;
  border: 1px solid var(--color-border);
  border-radius: 8px;
  background: none;
  color: var(--color-text-secondary);
  font: inherit;
  font-size: 11.5px;
  white-space: nowrap;
  cursor: pointer;
}
.hs-queue-add:disabled {
  cursor: not-allowed;
  opacity: 0.45;
}
</style>
