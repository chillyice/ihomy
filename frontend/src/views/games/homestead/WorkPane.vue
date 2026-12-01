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
    <template v-else>
      <!-- 采集:先挑地区(点一下就进这一带),再摆这一带的活;最后一块是这个地区本身,扫一片随机出一件 -->
      <div v-if="regions.length" class="hs-regions">
        <div class="hs-region-pick" role="group" :aria-label="$t('games.homestead.workshop.stage.ZONE')">
          <button
            v-for="group in regions"
            :key="group.key"
            type="button"
            class="hs-filter-chip hs-region-chip"
            :class="{ 'is-on': group.key === region?.key, 'is-locked': group.locked }"
            :aria-pressed="group.key === region?.key"
            @click="pickRegion(group)"
          >
            {{ group.name }}
            <small v-if="group.locked">{{ $t('games.homestead.level', { n: group.level }) }}</small>
          </button>
        </div>
        <ItemTiles :rows="regionTiles" :selected="row?.code" :label="region?.name" @select="chosen = $event.code" />
      </div>
      <div v-else-if="staged.length > 1" class="hs-bench-list">
        <section v-for="group in staged" :key="group.stage" class="hs-bench-group">
          <h3 class="hs-sub">{{ $t('games.homestead.workshop.stage.' + group.stage) }}</h3>
          <ItemTiles
            :rows="group.tiles"
            :selected="row?.code"
            :label="$t('games.homestead.workshop.stage.' + group.stage)"
            @select="chosen = $event.code"
          />
        </section>
      </div>
      <ItemTiles v-else :rows="tiles" :selected="row?.code" :label="$t('games.homestead.tabWork')" @select="chosen = $event.code" />
    </template>
    <article v-if="row" class="hs-inspector">
      <header class="hs-card-head">
        <b class="hs-card-name">{{ row.name }}</b>
        <span class="hs-card-lv">{{ $t('games.homestead.level', { n: row.level }) }}</span>
      </header>
      <p v-if="row.state !== 'READY'" class="hs-card-tag" :class="'is-' + row.state.toLowerCase()">{{ row.tagText }}</p>
      <p class="hs-card-line">{{ $t('games.homestead.actionMeta', { s: row.per, xp: row.xp }) }}</p>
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
        <button v-for="need in row.inputs" :key="need.item" class="hs-mini" @click="$emit('inspect', need.item)">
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
          @click="row.current ? stopAction() : startAction(row.code, runTimesValue)"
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
        @click="row.current ? stopAction() : startAction(row.code)"
      >
        {{ row.current ? $t('games.homestead.stop') : $t('games.homestead.start') }}
      </button>
    </article>
    <section v-if="!picker" class="hs-queue">
      <div class="hs-queue-head">
        <strong>{{ $t('games.homestead.queue.title') }}</strong>
        <span class="hs-queue-slots">{{ $t('games.homestead.queue.slots', { n: queueRows.length, max: queueSlots }) }}</span>
        <button v-if="queueExpandCost > 0" type="button" class="hs-mini" :disabled="busy" @click="$emit('gotoShop')">
          {{ $t('games.homestead.queue.expandShop') }}
        </button>
        <em v-else class="hs-queue-cap">{{ $t('games.homestead.queue.expandMax', { n: queueMax }) }}</em>
      </div>
      <ol v-if="queueRows.length" class="hs-queue-list">
        <li v-for="(item, index) in queueRows" :key="index" :class="{ 'is-now': item.current }">
          <span class="hs-queue-name">{{ item.name }}</span>
          <em>{{
            item.times ? $t('games.homestead.queue.progress', { done: item.done, n: item.times }) : $t('games.homestead.queue.endless')
          }}</em>
          <span v-if="item.current" class="hs-queue-now">{{ $t('games.homestead.current') }}</span>
        </li>
      </ol>
      <p v-else class="hs-empty hs-queue-empty">{{ $t('games.homestead.queue.empty') }}</p>
    </section>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import ItemTiles from './ItemTiles.vue'
import ItemPicker from './ItemPicker.vue'
import { buildRegions } from './workRegions'
const { t } = useI18n()
const props = defineProps({
  actionRows: Array,
  busy: Boolean,
  startAction: Function,
  stopAction: Function,
  enqueueAction: Function,
  /** 队列扩容挪到集市,这里只留状态与入口 */
  queueRows: Array,
  queueSlots: Number,
  queueMax: Number,
  queueExpandCost: Number,
  queueFull: Boolean,
  /** 只有加工/精炼手艺分「初步加工 / 二次加工」;采集、战斗、服务仍是一张平铺网格 */
  stageSplit: Boolean,
  /** 采集技能:先挑地区,再摆这一带的单采工作,地区动作排在最后(扫一片随机出一件) */
  zoneSplit: Boolean,
  /** 拆解页:先选背包里有的稀有物,再展开该物品的拆解面板 */
  picker: Boolean,
})
defineEmits(['inspect', 'gotoShop'])
const chosen = ref('')
/** 开工/加入队列共用的「执行 x 次」:空或 0 = 不限(做到材料断掉) */
const runTimes = ref('')
const runTimesValue = computed(() => {
  const n = Math.floor(Number(runTimes.value))
  if (!Number.isFinite(n) || n <= 0) return 0
  return Math.min(n, 9999)
})
const row = computed(
  () =>
    props.actionRows.find((r) => r.code === chosen.value) ||
    (props.picker ? null : props.actionRows.find((r) => r.current) || props.actionRows[0]),
)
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
const runningRegion = computed(() => props.actionRows.find((r) => r.zone && r.current)?.code || '')
const region = computed(() => {
  if (!regions.value.length) return null
  const code = pickedRegion.value || runningRegion.value
  return regions.value.find((group) => group.key === code) || regions.value.find((group) => !group.locked) || regions.value[0]
})
const regionTiles = computed(() => {
  const group = region.value
  return group ? [...group.rows, group.zone].map(tile) : []
})
function pickRegion(group) {
  pickedRegion.value = group.key
  const first = group.rows.find((one) => one.state === 'READY') || group.rows[0]
  if (first) chosen.value = first.code
}
</script>

<style scoped>
/* 采集:上面一排地区(点一下就进这一带),下面摆这一带的活 */
.hs-regions {
  display: grid;
  gap: 8px;
  align-content: start;
}
.hs-region-pick {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.hs-region-chip {
  height: 26px;
  padding: 0 10px;
  font-size: 12px;
}
.hs-region-chip small {
  margin-left: 4px;
  font-size: 10px;
  color: var(--color-text-tertiary);
}
.hs-region-chip.is-locked {
  opacity: 0.55;
}
.hs-region-chip.is-locked:hover,
.hs-region-chip.is-locked.is-on {
  opacity: 1;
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
  align-items: center;
  gap: 6px;
  margin-top: 2px;
}
.hs-runs {
  display: flex;
  align-items: center;
  gap: 4px;
  flex: 0 0 auto;
  font-size: 11px;
  color: var(--color-text-secondary);
  white-space: nowrap;
}
.hs-runs-input {
  width: 52px;
  height: 26px;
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

/* 队列条:横跨工作台两栏,列全队与扩容入口 */
.hs-queue {
  grid-column: 1 / -1;
  display: grid;
  gap: 4px;
  padding: 8px 10px;
  border: 1px solid var(--color-border);
  border-radius: 14px;
  background: rgb(var(--color-brand-rgb) / 4%);
}
.hs-queue-head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
}
.hs-queue-head strong {
  font-size: 12.5px;
}
.hs-queue-slots,
.hs-queue-cap {
  font-style: normal;
  font-size: 11px;
  color: var(--color-text-tertiary);
}
.hs-queue-head .hs-mini {
  margin-left: auto;
}
.hs-queue-list {
  display: grid;
  gap: 2px;
  margin: 0;
  padding: 0;
  list-style: none;
  font-size: 12px;
}
.hs-queue-list li {
  display: flex;
  align-items: baseline;
  gap: 8px;
}
.hs-queue-list li.is-now .hs-queue-name {
  color: var(--gs-accent);
  font-weight: 600;
}
.hs-queue-list em {
  font-style: normal;
  font-size: 11px;
  color: var(--color-text-secondary);
}
.hs-queue-now {
  margin-left: auto;
  font-size: 10.5px;
  color: var(--gs-accent);
}
</style>
