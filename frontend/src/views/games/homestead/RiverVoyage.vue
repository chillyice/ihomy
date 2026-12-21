<template>
  <section class="voyage" :aria-busy="busy">
    <div class="line heading">
      <strong>{{ t('routes') }}</strong>
      <small>{{ t('remaining', { n: voyage.remaining }) }}</small>
    </div>
    <div class="routes" role="group" :aria-label="t('routes')">
      <button
        v-for="(row, i) in voyage.routes"
        :key="row.code"
        type="button"
        :disabled="busy || !!lock(row, i)"
        :aria-pressed="row.code === route?.code"
        @click="selectRoute(row.code, true)"
      >
        <PlaceArt :code="art[row.code]" :size="57" />
        <span class="label">
          <strong
            ><small>{{ String(i + 1).padStart(2, '0') }}</small> {{ name(row) }} <em v-if="row.code === trip?.route">{{ t('active') }}</em
            ><em v-else-if="row.finished">✓</em>
          </strong>
          <span class="counts"
            ><span>{{ t('notes') }} {{ pages(row).filter((p) => p.unlocked).length }}/{{ pages(row).length }}</span>
            <span>{{ t('items') }} {{ itemCount(row) }}/{{ Object.keys(row.reward).length + 2 }}</span>
            <span>{{ t('pattern') }} {{ row.commission?.pattern ? 1 : 0 }}/1</span>
            <span>{{ t('tech') }} {{ row.commission?.completed ? 1 : 0 }}/1</span></span
          >
          <small v-if="lock(row, i)" class="lock">{{ lock(row, i) }}</small>
        </span>
      </button>
    </div>
    <section v-if="route" ref="detail" class="detail" tabindex="-1">
      <div class="line">
        <h3>{{ name(route) }}</h3>
        <span class="objective">{{ t('objective', { n: route.inns }) }}</span>
        <button v-if="trip && !playing" type="button" class="hs-mini is-main" @click="selectRoute(trip.route, true)">
          {{ t('back') }}
        </button>
      </div>
      <p v-if="!playing">{{ name(route, 'desc') }}</p>
      <div class="line tools">
        <button
          v-for="tab in ['rewards', 'notes', 'rules']"
          :key="tab"
          type="button"
          :aria-expanded="panel === tab"
          @click="panel = panel === tab ? '' : tab"
        >
          {{ t(tab) }} {{ panel === tab ? '−' : '＋' }}
        </button>
      </div>
      <section v-if="panel === 'rewards'" class="prizes">
        <div class="reward-list">
          <section class="reward-group">
            <strong>{{ t('chestRewards') }}</strong>
            <p>{{ t('treasure', { item: itemName(route.item), chance: voyage.extraPercent }) }}</p>
            <p v-if="offer">{{ t('chestShellOdds', offer) }}</p>
          </section>
          <section class="reward-group">
            <strong>{{ t('exploreRewards') }}</strong>
            <p>{{ t('journal', { nums: voyage.thresholds.join(' / ') }) }}</p>
          </section>
          <section class="reward-group">
            <strong>{{ t('finishRewards') }}</strong>
            <p>{{ t('arrival') }}</p>
            <RiverCargo v-bind="manifest" :items="offer?.reward || route.reward" />
            <p v-if="offer">{{ t('clearShellOdds', offer) }}</p>
            <p>{{ t('first') }} <span v-if="route.finished">✓</span></p>
          </section>
          <section class="reward-group">
            <strong>{{ t('extraRewards') }}</strong>
            <p>{{ t('lightsReward') }}</p>
            <p v-if="route.order">{{ t('orderReward', route.order) }}</p>
          </section>
        </div>
        <RiverCommission
          :offer="offer"
          :route="route"
          v-bind="{ inventory, itemName, skillName, busy }"
          @study="act('FERRY_STUDY', $event)"
          @blueprint="$emit('blueprint', $event)"
          @inspect="$emit('inspect', $event)"
        />
      </section>
      <section v-if="panel === 'notes'" class="journal">
        <article v-for="p in pages(route)" :key="p.code">
          <strong>{{ p.unlocked ? '✓ ' : '' }}{{ name(p) }}</strong>
          <p>{{ name(p, p.unlocked ? 'text' : 'hint') }}</p>
        </article>
      </section>
      <div v-if="panel === 'rules'" class="rules">
        <p v-if="playing">{{ name(route, 'desc') }}</p>
        <p>{{ t('fog') }}</p>
        <p>{{ t('survive') }}</p>
        <p>{{ t('gear') }}</p>
        <p>{{ t('earn') }}</p>
        <p v-for="key in ['jobsPay', 'eventsPay', 'fightPay', 'visitPay']" :key="key">{{ t(key) }}</p>
        <p>{{ t('lightsRule') }}</p>
        <p v-if="route.order">{{ t('orderRule', route.order) }}</p>
        <p v-if="next">{{ t('opens', { name: name(next), n: next.required }) }}</p>
        <p v-if="route === voyage.routes[0]">{{ t('stamp') }}</p>
        <p>{{ t('shellRule') }}</p>
        <p>{{ t('end') }}</p>
      </div>
      <template v-if="playing">
        <RiverVoyageBoard
          :key="voyage.sailed"
          :trip="trip"
          :route="route"
          :busy="busy"
          :pages="pages(route)"
          :item-name="itemName"
          :extra-percent="voyage.extraPercent"
          @act="$emit('act', $event)"
        >
          <template #stop v-if="voyage.stop"><slot name="stop" /></template>
        </RiverVoyageBoard>
      </template>
      <template v-else-if="!trip">
        <div v-if="last?.route === route.code" class="summary" role="status">
          <strong>{{ t(last.finished ? 'complete' : last.lost ? 'lost' : 'returned') }}</strong>
          <span>{{ t('explored', { n: last.explored }) }}</span>
          <span v-if="last.found">{{ itemName(route.item) }} ×{{ last.found }}</span>
          <span v-if="last.tickets">{{ t('tickets', { n: last.tickets }) }}</span>
          <button v-if="last.shells" type="button" class="hs-mini" @click="$emit('shop')">
            {{ t('shellGain', { n: last.shells }) }} · {{ t('visitShop') }} ↗
          </button>
          <span v-else-if="last.finished">{{ t('noShell') }}</span>
          <strong v-if="last.pattern">{{ t('patternWin', { gear: name(route.commission, 'gearName') }) }}</strong>
          <span v-else-if="last.patternChance">{{ t('patternMiss', { chance: last.patternChance }) }}</span>
          <RiverCargo v-bind="manifest" :items="last.loot" />
          <span v-if="route.commission?.delivered">✓ {{ t('delivered') }}</span>
          <span v-if="route.order?.active">{{ t(route.order.delivered ? 'fulfilled' : 'missed') }}</span>
        </div>
        <div v-if="voyage.remaining" class="prepare">
          <div class="line">
            <label
              >{{ t('crew') }}
              <select v-model="crewCode" :disabled="busy">
                <option value="SOLO">{{ t('solo') }}</option>
                <option v-for="friend in companions" :key="friend.code" :value="friend.code">{{ name(friend) }}</option>
              </select></label
            >
            <small v-if="companion">{{ name(companion, 'desc') }}</small>
            <label v-if="route.finished && route.order"
              ><input v-model="order" type="checkbox" :disabled="busy" /> {{ t('order', route.order) }}</label
            >
          </div>
          <div class="line">
            <div class="supplies" v-if="offer">
              <label
                >{{ t('loads') }}
                <select v-model="loads" :disabled="busy">
                  <option v-for="pack in route.supplies" :key="pack.loads" :value="pack.loads">{{ t('batch', { n: pack.loads }) }}</option>
                </select>
              </label>
              <small>{{ t('profit', { mult: offer.loads, n: offer.material }) }}</small>
              <small v-if="!route.commission?.pattern">{{ t('patternOdds', { chance: offer.patternPercent }) }}</small>
              <small>{{ t('clearOdds', offer) }}</small>
            </div>
            <RiverCargo :label="t('cost')" :items="cost" :item-name="itemName" :inventory="inventory" @inspect="prepare" />
            <button
              type="button"
              class="hs-mini is-main depart"
              :disabled="busy || !ready"
              @click="act('VOY_SAIL', route.code + ':' + crewCode + (ordered ? ':ORDER' : ''), loads)"
            >
              {{ t('sail') }}
            </button>
          </div>
        </div>
        <p v-else class="quiet">{{ t('tomorrow') }}</p>
      </template>
    </section>
  </section>
</template>
<script setup>
import { computed, ref, watch, nextTick } from 'vue'
import { useI18n } from 'vue-i18n'
import PlaceArt from './PlaceArt.vue'
import RiverCommission from './RiverCommission.vue'
import RiverCargo from './RiverCargo.vue'
import RiverVoyageBoard from './RiverVoyageBoard.vue'
import { supplyGoal } from '@/utils/games/homesteadPlan'
import messages from './riverVoyageMessages'

const props = defineProps({
  voyage: Object,
  inventory: Object,
  skillName: Function,
  itemName: Function,
  busy: Boolean,
  initialRoute: String,
  initialCrew: String,
  initialOrder: Boolean,
  initialLoads: Number,
})
const emit = defineEmits(['blueprint', 'act', 'inspect', 'supply', 'remember', 'shop'])
const { t, locale } = useI18n({ useScope: 'local', messages })
const name = (row, key = 'name') => (locale.value.startsWith('en') && row[key + 'En']) || row[key]
const art = {
  LOOM: 'ZONE_RANCH_T1',
  HERON: 'ZONE_FORAGE_T4',
  BELL: 'ZONE_FISHING_T7',
  REEDS: 'ZONE_FARM_T9',
  KILN: 'ZONE_FISHING_T6',
  STARS: 'ZONE_FISHING_T9',
}
const act = (action, target, quantity = 1) => emit('act', { action, target, quantity })
const manifest = computed(() => ({ itemName: props.itemName, onInspect: (item) => emit('inspect', item) }))
const pages = (row) => props.voyage.pages.filter((p) => p.route === row.code)
const itemCount = (row) => Number(!!row.found) + Number(!!row.commission?.completed) + (row.finished ? Object.keys(row.reward).length : 0)
function lock(row, i) {
  if (i && !row.finished && !props.voyage.routes[i - 1].finished) return t('previous', { name: name(props.voyage.routes[i - 1]) })
  if (row.required > props.voyage.stages) return t('build', { n: props.voyage.stages, total: row.required })
  return ''
}
const trip = computed(() => props.voyage.trip)
const last = computed(() => props.voyage.last)
const selected = ref(trip.value?.route || props.initialRoute || last.value?.route || '')
const route = computed(() => props.voyage.routes.find((r, i) => r.code === selected.value && !lock(r, i)) || props.voyage.routes[0])
const next = computed(() => props.voyage.routes[props.voyage.routes.indexOf(route.value) + 1])
const playing = computed(() => trip.value?.route === route.value.code)
const panel = ref('')
const detail = ref(null)
const companions = computed(() => props.voyage.crew.filter((c) => c.level))
const crewCode = ref(
  companions.value.some((c) => c.code === props.initialCrew) || props.initialCrew === 'SOLO'
    ? props.initialCrew
    : companions.value[0]?.code || 'SOLO',
)
const companion = computed(() => companions.value.find((c) => c.code === crewCode.value))
const order = ref(props.initialOrder)
const ordered = computed(() => !!(order.value && route.value.order && route.value.finished))
const loads = ref(props.initialLoads || 1)
const offer = computed(() => route.value.supplies?.find((pack) => pack.loads === (playing.value ? trip.value.loads : loads.value)))
const cost = computed(() => (ordered.value ? offer.value?.orderCost || route.value.order.cost : offer.value?.cost || route.value.cost))
const ready = computed(() => Object.entries(cost.value).every(([key, n]) => (props.inventory[key] || 0) >= n))
function focus() {
  detail.value?.focus({ preventScroll: true })
  detail.value?.scrollIntoView({ block: 'nearest' })
}
function selectRoute(code, scroll = false) {
  const index = props.voyage.routes.findIndex((row) => row.code === code)
  if (index < 0 || lock(props.voyage.routes[index], index)) return
  if (code !== selected.value) {
    panel.value = ''
    loads.value = 1
    order.value = false
  }
  selected.value = code
  if (scroll) nextTick(focus)
}
defineExpose({ selectRoute })
watch(
  () => trip.value?.route,
  async (code) => {
    if (code) {
      selectRoute(code)
      panel.value = ''
      await nextTick()
      detail.value?.scrollIntoView({ block: 'start' })
    } else {
      order.value = false
      loads.value = 1
      await nextTick()
      focus()
    }
  },
)
const selection = computed(() => ({ route: route.value.code, crew: crewCode.value, order: ordered.value, loads: loads.value }))
watch(selection, (value) => emit('remember', value))
function prepare(item) {
  if ((props.inventory[item] || 0) >= cost.value[item]) emit('inspect', item)
  else emit('supply', item, supplyGoal('RIVER', name(route.value), cost.value, { tab: 'voyage', ...selection.value }))
}
</script>
<style scoped>
.voyage {
  container-type: inline-size;
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 12px;
  outline: none;
  color: var(--color-text);
  font-size: 14px;
}
.line,
.summary,
.counts,
.tools {
  display: flex;
  align-items: center;
  gap: 7px 14px;
  flex-wrap: wrap;
}
.heading {
  justify-content: space-between;
}
.heading strong,
h3 {
  font-size: 18px;
  color: var(--hs-wood-ink);
  margin: 0;
}
small,
.counts,
.quiet,
.objective {
  color: var(--color-text-secondary);
  font-size: 13px;
}
.routes {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 9px;
}
.routes button {
  display: flex;
  align-items: center;
  gap: 12px;
  text-align: left;
  background: var(--hs-grain), var(--hs-wood);
  padding: 12px;
  border: 1px solid var(--hs-line);
  color: inherit;
  border-radius: var(--hs-radius);
  font: inherit;
  cursor: pointer;
  min-width: 0;
}
.label {
  display: grid;
  gap: 5px;
  line-height: 1.45;
  overflow-wrap: anywhere;
}
.label strong {
  font-size: 16px;
}
.label small:first-child {
  margin-inline-end: 4px;
  color: var(--hs-wood-ink);
}
.label em {
  color: var(--color-brand);
  font-size: 12px;
  font-style: normal;
}
.counts {
  font-size: 12px;
  gap: 2px 9px;
}
.routes button:enabled:hover,
.routes button[aria-pressed='true'] {
  border-color: var(--color-brand);
  box-shadow: inset 0 0 0 1px var(--color-brand);
  background: color-mix(in srgb, var(--color-brand) 11%, var(--color-card));
}
.routes button:disabled {
  cursor: default;
}
.routes button:has(.lock) {
  background: var(--hs-paper);
}
.routes button:has(.lock) :deep(.hs-place-icon) {
  filter: grayscale(0.8);
  opacity: 0.65;
}
.lock {
  font-size: 12px;
  color: var(--hs-wood-ink);
}
.detail {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 12px;
  padding: clamp(12px, 1.35cqi, 20px);
  background: var(--hs-paper);
  border: 1px solid var(--hs-line);
  border-radius: var(--hs-radius);
  outline: none;
  scroll-margin-block: 12px;
}
.detail p {
  margin: 0;
  line-height: 1.6;
}
.tools {
  gap: 6px 12px;
}
.tools button {
  color: var(--hs-wood-ink);
  padding: 5px 8px;
  cursor: pointer;
  background: var(--color-card);
  border: 1px solid var(--hs-line);
  border-radius: 6px;
  font: inherit;
  font-size: 13px;
}
.tools button[aria-expanded='true'] {
  border-color: var(--color-brand);
  color: var(--color-brand);
}
.prizes,
.journal {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px 20px;
}
.journal {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}
.prizes > div,
.rules,
.prepare {
  display: grid;
  align-content: start;
  gap: 6px;
}
.reward-list {
  gap: 12px;
}
.reward-group {
  display: grid;
  align-content: start;
  gap: 5px;
  border-top: 1px solid var(--hs-line);
  padding-top: 8px;
}
.reward-group:first-child {
  border-top: 0;
  padding-top: 0;
}
.reward-group strong {
  color: var(--hs-wood-ink);
}
.prizes p,
.journal p,
.rules p {
  font-size: 13px;
  color: var(--color-text-secondary);
}
.prepare,
.summary {
  padding-top: 12px;
  border-top: 1px solid var(--hs-line);
}
.supplies {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 4px 14px;
  flex-wrap: wrap;
}
.prepare select {
  font: inherit;
  background: var(--color-card);
  color: inherit;
  border: 1px solid var(--hs-line);
  border-radius: 6px;
  padding: 6px 8px;
}
.depart {
  margin-inline-start: auto;
  min-width: 110px;
}
@container (max-width:1020px) {
  .routes {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@container (max-width:650px) {
  .prizes,
  .journal {
    grid-template-columns: 1fr;
  }
  .routes button {
    padding: 9px;
    gap: 6px;
  }
  .label strong {
    font-size: 14px;
  }
  .routes :deep(.hs-place-icon) {
    display: none;
  }
  .counts {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 1px 5px;
  }
  .label {
    width: 100%;
  }
  .depart {
    width: 100%;
  }
  .objective {
    font-size: 12px;
  }
  .tools {
    gap: 5px;
  }
}
@container (max-width:340px) {
  .routes {
    gap: 5px;
  }
  .routes button {
    padding: 6px;
  }
  .counts {
    gap: 2px;
    font-size: 11px;
  }
}
</style>
