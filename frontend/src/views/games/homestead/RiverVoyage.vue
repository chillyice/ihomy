<template>
  <section v-if="route" class="voyage" :aria-busy="busy">
    <header class="line heading">
      <strong>{{ t('remaining', { left: voyage.remaining, limit: voyage.limit }) }}</strong>
      <small>{{ t('reset') }}</small>
    </header>

    <template v-if="!trip">
      <div v-if="last" ref="scene" class="receipt" role="status" tabindex="-1">
        <div class="line">
          <strong>{{ nameOf(routeOf(last.route)) }} · {{ last.finished ? t('complete') : t('returned') }}</strong>
          <span v-if="newPage">{{ t('recorded', { name: nameOf(newPage) }) }}</span>
        </div>
        <strong v-if="routeOf(last.route)?.commission?.delivered">{{ t('deliveredTask') }}</strong>
        <small v-else-if="last.finished">{{ t('retryTask') }}</small>
        <strong v-if="routeOf(last.route)?.order?.active">{{
          t(routeOf(last.route).order.delivered ? 'delivered' : 'missedOrder', routeOf(last.route).order)
        }}</strong>
        <p v-if="newPage">{{ textOf(newPage, 'text') }}</p>
        <RiverCargo v-bind="manifest" :items="last.loot" :label="t('gained')" />
        <p v-if="last.history.length">{{ textOf(last.history.at(-1), 'text') }}</p>
        <details v-if="last.history.length > 1">
          <summary>{{ t('log') }} · {{ crewName(last.crew, last.crewLevel) }}</summary>
          <ol>
            <li v-for="(row, index) in last.history" :key="index">{{ textOf(row, 'text') }}</li>
          </ol>
        </details>
      </div>

      <p v-if="lockedTarget" class="warn">{{ t('previous', { name: nameOf(lockedTarget), route: nameOf(visibleRoutes.at(-1)) }) }}</p>
      <div class="routes" role="group" :aria-label="t('routes')">
        <button
          v-for="entry in visibleRoutes"
          :key="entry.code"
          type="button"
          :aria-pressed="route.code === entry.code"
          :disabled="busy"
          @click="selectedRoute = entry.code"
        >
          <PlaceArt :code="art[entry.code]" :size="56" />
          <span>
            <strong>{{ nameOf(entry) }}</strong>
            <small>{{ t('route', { n: entry.steps }) }} · {{ pageCount(entry.code) }}</small>
            <small v-if="entry.required > voyage.stages" class="warn">
              {{ t('progress', { done: voyage.stages, need: entry.required }) }}
            </small>
            <small v-else-if="entry.finished">{{ t('finished', { n: entry.finished }) }}</small>
          </span>
        </button>
      </div>

      <RiverCommission
        :route="route"
        v-bind="{ inventory, itemName, skillName, busy }"
        @study="act('FERRY_STUDY', $event)"
        @blueprint="$emit('blueprint', $event)"
        @inspect="$emit('inspect', $event)"
      />
      <section class="paper chart">
        <div class="bill">
          <p>{{ textOf(route, 'desc') }}</p>
          <strong v-if="!route.finished">{{ $t('games.homestead.firstLand') }}</strong>
          <div class="order" v-if="route.order">
            <label v-if="route.finished"
              ><input type="checkbox" v-model="takeOrder" :disabled="busy" /> {{ t('order', route.order) }}</label
            >
            <b v-else>{{ t('firstArrival') }}</b>
            <p v-if="ordered">{{ t('conditions', route.order) }}</p>
          </div>
          <div class="line">
            <span class="label">{{ t('cargo') }}</span>
            <button type="button" class="cargo-name" @click="$emit('inspect', route.item)">
              <MaterialIcon :code="route.item" /> {{ itemName(route.item) }}
            </button>
          </div>
          <RiverCargo v-bind="manifest" :label="t('bonus')" :items="route.reward" />
          <RiverCargo
            :item-name="itemName"
            @inspect="prepare($event, departureCost)"
            :label="t('cost')"
            :items="departureCost"
            :inventory="inventory"
          />
        </div>
        <div class="bill boarding">
          <label>
            <strong>{{ t('crew') }}</strong>
            <select v-model="crewCode" :disabled="busy">
              <option value="SOLO">{{ t('solo') }}</option>
              <option v-for="member in voyage.crew.filter((row) => row.level)" :key="member.code" :value="member.code">
                {{ crewName(member.code, member.level) }}
              </option>
            </select>
          </label>
          <p v-if="crew">{{ textOf(crew, 'desc') }}</p>
          <p v-else-if="!voyage.crew.some((row) => row.level)">{{ t('meet') }}</p>
          <p v-else>{{ t('invite') }}</p>
          <div class="line launch">
            <span v-if="blocked" class="warn" role="status">{{ blocked }}</span>
            <button type="button" v-if="route.required > voyage.stages" class="hs-mini" :disabled="busy" @click="$emit('quay')">
              {{ t('repair') }} →
            </button>
            <button
              class="hs-card-go"
              type="button"
              :disabled="busy || !!blocked"
              @click="act('VOY_SAIL', route.code + ':' + crewCode + (ordered ? ':ORDER' : ''))"
            >
              {{ t(ordered ? 'accept' : 'sail') }}
            </button>
          </div>
        </div>
      </section>
    </template>

    <template v-else>
      <section ref="scene" class="paper scene" tabindex="-1">
        <PlaceArt class="scene-art" :code="art[trip.route]" :size="80" />
        <div class="line">
          <strong>{{ nameOf(route) }}</strong>
          <span>{{ textOf(trip, 'weather') }}</span>
          <span>{{ crewName(trip.crew, trip.crewLevel) }}</span>
        </div>
        <div class="line">
          <small>{{ t('step', { step: trip.step, total: trip.steps }) }}</small>
          <div class="channel" aria-hidden="true">
            <i v-for="leg in trip.steps" :key="leg" :class="{ passed: leg < trip.step, current: leg === trip.step }" />
          </div>
        </div>
        <div aria-live="polite">
          <p v-if="trip.history.length" class="recent">{{ textOf(trip.history.at(-1), 'text') }}</p>
          <h3>{{ textOf(trip, 'title') }}</h3>
          <p>{{ textOf(trip, 'text') }}</p>
        </div>
      </section>

      <RiverCommission :route="route" sailing />
      <section v-if="voyage.stop && !landing" class="paper">
        <button type="button" class="hs-mini" :disabled="busy || voyage.rested" @click="act('VOY_REST', trip.route)">
          {{ $t(voyage.rested ? 'games.homestead.pilot' : 'games.homestead.stopOver') }}
        </button>
        <slot name="stop" />
      </section>
      <div v-if="!landing" class="choices" role="group" :aria-label="t('choices')">
        <article v-for="choice in trip.choices" :key="choice.code" :class="{ chosen: choice === decision }">
          <button type="button" :aria-pressed="choice === decision" :disabled="busy || !affords(choice.cost)" @click="chosen = choice.code">
            <strong>{{ nameOf(choice) }}</strong>
            <span>{{ textOf(choice, 'desc') }}</span>
            <span class="line outcomes">
              <b v-if="trip.cargo >= trip.capacity">{{ t('full') }}</b>
              <b v-else>{{ t('gain', { n: choice.gain }) }}</b>
              <span v-if="choice.risk" class="warn">{{ t('risk', { n: choice.risk }) }}</span>
              <span v-if="choice.loss">{{ t('lose', { n: choice.loss }) }}</span>
            </span>
            <span v-if="choice.page" class="page-hint">{{ pageHint(choice.page) }}</span>
          </button>
          <RiverCargo
            :item-name="itemName"
            @inspect="prepare($event, choice.cost)"
            :items="choice.cost"
            :label="!affords(choice.cost) ? t('source') : ''"
            :inventory="inventory"
          />
        </article>
      </div>
      <section class="hold">
        <div class="line">
          <div class="line">
            <button class="cargo-name" type="button" @click="$emit('inspect', trip.item)">
              <MaterialIcon :code="trip.item" />{{ itemName(trip.item) }}
            </button>
            <b>{{ trip.cargo }} / {{ trip.capacity }}</b>
          </div>
          <div v-if="!landing" class="line">
            <button class="hs-mini" type="button" :disabled="busy" @click="landing = true">{{ t('land') }}</button>
            <button class="hs-card-go" type="button" :disabled="busy || !decision" @click="act('VOY_CHOOSE', decision.code)">
              {{ trip.step === trip.steps ? t('arrive') : t('next') }}
            </button>
          </div>
        </div>
        <div class="order" v-if="route.order?.active">
          <strong>{{ t('quota', { n: trip.cargo, goal: route.order.quantity, tickets: route.order.tickets }) }}</strong>
          <p>{{ t(route.order.provisioned ? 'aided' : 'help') }}</p>
        </div>
        <RiverCargo v-bind="manifest" :label="t('bonus')" :items="route.reward" />
        <template v-if="landing">
          <p class="warn" role="alert">{{ t('confirm') }}</p>
          <RiverCargo v-if="Object.keys(trip.loot).length" v-bind="manifest" :label="t('ashore')" :items="trip.loot" />
          <p v-else>{{ t('empty') }}</p>
          <div class="line">
            <button class="hs-mini" type="button" :disabled="busy" @click="landing = false">{{ t('goBack') }}</button>
            <button class="hs-mini is-danger" type="button" :disabled="busy" @click="act('VOY_LAND', trip.route)">
              {{ t('landNow') }}
            </button>
          </div>
        </template>
      </section>
      <details v-if="trip.history.length > 1">
        <summary>{{ t('log') }}</summary>
        <ol>
          <li v-for="(row, index) in trip.history" :key="index">{{ textOf(row, 'text') }}</li>
        </ol>
      </details>
    </template>

    <details class="paper journal">
      <summary>{{ t('journal') }} · {{ voyage.pages.filter((row) => row.unlocked).length }} / {{ voyage.pages.length }}</summary>
      <section v-for="entry in visibleRoutes" :key="entry.code">
        <h4><PlaceArt :code="art[entry.code]" :size="28" />{{ nameOf(entry) }}</h4>
        <div class="pages">
          <article v-for="page in routePages(entry.code)" :key="page.code" :class="{ recorded: page.unlocked }">
            <strong>{{ nameOf(page) }}</strong>
            <p v-if="page.unlocked">{{ textOf(page, 'text') }}</p>
            <p v-else>{{ t('clue') }} · {{ textOf(page, 'hint') }}</p>
          </article>
        </div>
      </section>
    </details>
  </section>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { pickName } from '@/utils/games/homestead'
import PlaceArt from './PlaceArt.vue'
import MaterialIcon from './MaterialIcon.vue'
import RiverCommission from './RiverCommission.vue'
import RiverCargo from './RiverCargo.vue'
import { supplyGoal } from '@/utils/games/homesteadPlan'
import messages from './riverVoyageMessages'

const props = defineProps({
  voyage: { type: Object, required: true },
  inventory: { type: Object, default: () => ({}) },
  skillName: Function,
  itemName: { type: Function, required: true },
  busy: Boolean,
  initialRoute: String,
  initialCrew: String,
  initialOrder: Boolean,
})
const emit = defineEmits(['blueprint', 'act', 'inspect', 'supply', 'remember', 'quay'])
const { locale, t } = useI18n({ useScope: 'local', messages })
const visibleRoutes = computed(() =>
  props.voyage.routes.filter((entry, index) => !index || entry.finished || props.voyage.routes[index - 1].finished),
)
const art = {
  LOOM: 'ZONE_RANCH_T1',
  HERON: 'ZONE_FORAGE_T4',
  BELL: 'ZONE_FISHING_T7',
  REEDS: 'ZONE_FARM_T9',
  KILN: 'ZONE_FISHING_T6',
  STARS: 'ZONE_FISHING_T9',
}
function prepare(item, cost) {
  const focus = { tab: 'voyage', route: route.value.code, crew: crewCode.value, order: ordered.value }
  emit('supply', item, supplyGoal('RIVER', nameOf(route.value), cost, focus))
}
const manifest = computed(() => ({ itemName: props.itemName, onInspect: (code) => emit('inspect', code) }))
const nameOf = (entry) => pickName(entry, locale.value)
const textOf = (entry, field) => nameOf({ name: entry[field], nameEn: entry[field + 'En'] })
const routeOf = (code) => props.voyage.routes.find((entry) => entry.code === code)
const routePages = (code) => props.voyage.pages.filter((page) => page.route === code)
const pageOf = (code) => props.voyage.pages.find((page) => page.code === code)
const pageHint = (code) => {
  const page = pageOf(code)
  return t(page?.unlocked ? 'collected' : 'page', { name: nameOf(page) })
}
const pageCount = (code) => {
  const pages = routePages(code)
  return t('notes', { done: pages.filter((page) => page.unlocked).length, total: pages.length })
}
const crewName = (code, level) => {
  if (code === 'SOLO') return t('solo')
  const name = nameOf(props.voyage.crew.find((member) => member.code === code))
  return level ? t('level', { name, level }) : name
}

const lockedTarget = computed(() =>
  visibleRoutes.value.some((row) => row.code === props.initialRoute) ? null : routeOf(props.initialRoute),
)
const selectedRoute = ref(lockedTarget.value ? visibleRoutes.value.at(-1).code : routeOf(props.initialRoute)?.code || '')
function selectRoute(code) {
  if (!props.voyage.trip && visibleRoutes.value.some((row) => row.code === code)) selectedRoute.value = code
}
defineExpose({ selectRoute })
const scene = ref(null)
const crewCode = ref(
  props.voyage.crew.find((member) => member.code === props.initialCrew && member.level > 0)?.code ||
    (props.initialCrew === 'SOLO' ? 'SOLO' : props.voyage.crew.find((member) => member.level)?.code || 'SOLO'),
)
const chosen = ref('')
const landing = ref(false)
const trip = computed(() => props.voyage.trip)
const last = computed(() => props.voyage.last)
const newPage = computed(() => last.value?.page && pageOf(last.value.page))
const route = computed(() => routeOf(trip.value?.route || selectedRoute.value || last.value?.route) || props.voyage.routes[0])
const takeOrder = ref(props.initialOrder)
watch(
  () => route.value.code,
  () => {
    takeOrder.value = false
  },
)
const ordered = computed(() => !!(route.value.order && route.value.finished && takeOrder.value))
const departureCost = computed(() => (ordered.value ? route.value.order.cost : route.value.cost))
watch([route, crewCode, takeOrder], ([selected, partner, order]) => emit('remember', { route: selected.code, crew: partner, order }), {
  immediate: true,
})
const crew = computed(() => props.voyage.crew.find((member) => member.code === crewCode.value))
const affords = (cost) => Object.entries(cost).every(([item, qty]) => (props.inventory[item] || 0) >= qty)
const decision = computed(() => trip.value?.choices.find((choice) => choice.code === chosen.value && affords(choice.cost)))
const blocked = computed(() => {
  if (route.value.required > props.voyage.stages) return t('needsWork', { n: route.value.required - props.voyage.stages })
  if (props.voyage.remaining <= 0) return t('spent')
  if (!affords(departureCost.value)) return t('short')
  return ''
})

watch(
  [() => trip.value?.route, () => trip.value?.step, () => props.voyage.sailed],
  () => {
    chosen.value = ''
    landing.value = false
    scene.value?.focus({ preventScroll: true })
    scene.value?.scrollIntoView({ block: 'nearest' })
  },
  { flush: 'post' },
)
function act(action, target) {
  if (!props.busy) emit('act', { action, target, quantity: 1 })
}
</script>

<style scoped>
.order {
  padding: 9px 12px;
  border-left: 3px solid var(--gs-accent, #5c7552);
  background: var(--hs-paper);
  line-height: 1.6;
  overflow-wrap: anywhere;
}
.order label {
  cursor: pointer;
  font-weight: 600;
}
.order input {
  accent-color: var(--gs-accent, #5c7552);
}

.voyage {
  container-type: inline-size;
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 10px;
  min-width: 0;
  color: var(--color-text);
  font-size: 13px;
  line-height: 1.55;
  overflow-wrap: anywhere;
}
.voyage :is(.receipt, .scene):focus {
  outline: none;
}
.voyage :is(p, h3, h4, ol) {
  margin: 0;
}
.voyage :is(small, .label) {
  display: block;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.voyage button:not(:disabled),
summary {
  cursor: pointer;
}
.voyage :is(button, summary, select):focus-visible {
  outline: 2px solid var(--color-brand);
  outline-offset: 2px;
}
.voyage .warn {
  color: var(--color-expense);
}
.line,
.routes button,
.cargo-name,
.boarding label,
h4 {
  display: flex;
  align-items: center;
  gap: 8px;
}
.line {
  flex-wrap: wrap;
  row-gap: 4px;
}
.heading,
.hold > .line:first-child {
  justify-content: space-between;
}
.heading strong,
summary,
h3,
h4 {
  color: var(--hs-wood-ink);
}
.paper,
.routes button,
.choices article {
  border: 1px solid var(--hs-line);
  border-radius: var(--hs-radius);
  background: var(--hs-grain), var(--hs-paper);
  box-shadow: var(--hs-inset);
}
.routes,
.choices,
.pages {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}
.routes button,
.choices article > button,
.cargo-name {
  padding: 0;
  text-align: left;
  color: inherit;
  background: none;
  border: 0;
  font: inherit;
}
.routes button {
  padding: 10px;
  border: 1px solid var(--hs-line);
  background: var(--hs-paper);
}
.routes button[aria-pressed='true'],
.choices .chosen {
  border-color: var(--leaf-accent);
  background: linear-gradient(var(--leaf-wash), var(--leaf-wash)), var(--hs-paper);
  box-shadow: inset 0 0 0 1px var(--leaf-accent);
}
.routes button:hover:enabled,
.choices article:has(> button:hover:enabled) {
  border-color: var(--leaf-accent);
}
.chart {
  display: grid;
  grid-template-columns: minmax(0, 7fr) minmax(0, 5fr);
}
.bill,
.receipt,
.hold {
  display: grid;
  gap: 8px;
  padding: 14px;
  min-width: 0;
}
.cargo-name {
  color: var(--hs-wood-ink);
  border-bottom: 1px dotted currentColor;
  min-height: 30px;
}
.boarding {
  grid-template-rows: auto 1fr;
  border-left: 1px dashed var(--hs-line);
}
.boarding label {
  flex-wrap: wrap;
}
.boarding select {
  flex: 1;
  padding: 6px;
  min-width: 0;
  max-width: 100%;
  background: var(--color-card);
  border: 1px solid var(--hs-line);
  border-radius: 6px;
  color: inherit;
  font: inherit;
}
.boarding p {
  color: var(--color-text-secondary);
}
.launch {
  align-self: end;
}
.launch button {
  flex: auto;
}
.voyage .hs-card-go,
.voyage .hs-mini {
  min-height: 36px;
  padding-inline: 16px;
}
.voyage button:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}
.scene {
  padding: 14px;
  background: radial-gradient(ellipse at right, var(--leaf-wash), transparent 70%), var(--hs-paper);
}
.scene-art {
  float: right;
  margin: 0 0 6px 12px;
}
.scene::after {
  display: block;
  clear: both;
  content: '';
}
.scene h3 {
  margin: 10px 0 4px;
  font-size: 17px;
}
.channel {
  display: flex;
  flex: 1;
  min-width: 80px;
  max-width: 320px;
  margin: 30px 0 12px;
  gap: 5px;
}
.channel i {
  flex: 1;
  height: 3px;
  background: var(--color-border);
  border-radius: 4px;
}
.channel .passed {
  background: var(--tier-3);
}
.channel .current {
  position: relative;
  background: var(--tier-4);
}
.channel .current::before {
  content: '';
  position: absolute;
  bottom: 4px;
  left: 50%;
  margin-left: -13px;
  width: 26px;
  height: 23px;
  background: linear-gradient(var(--color-accent) 72%, var(--hs-wood-ink) 72%);
  clip-path: polygon(
    0 74%,
    44% 74%,
    44% 68%,
    9% 68%,
    44% 16%,
    44% 70%,
    51% 70%,
    51% 0,
    87% 68%,
    54% 68%,
    54% 74%,
    100% 74%,
    80% 100%,
    20% 100%
  );
}
.receipt,
.recent,
.hold {
  border-left: 3px solid var(--leaf-accent);
  background: color-mix(in srgb, var(--leaf-accent) 11%, var(--color-card));
  border-radius: 3px 8px 8px 3px;
}
.voyage .recent {
  padding: 6px 10px;
  margin-top: 6px;
  margin-right: 95px;
}
.choices article {
  display: flex;
  flex-direction: column;
}
.choices article > button {
  display: grid;
  align-content: start;
  flex: 1;
  gap: 5px;
  padding: 12px;
}
.choices .chosen > button strong::before {
  content: '✓ ';
  color: var(--leaf-ink);
}
.choices article > div {
  padding: 0 12px 10px;
}
.choices button:disabled {
  color: var(--color-text-secondary);
}
.choices strong,
.routes strong {
  font-size: 14px;
}
.outcomes,
.page-hint {
  font-size: 12px;
}
.outcomes b,
.receipt strong,
.recorded strong {
  color: var(--leaf-ink);
}
.page-hint {
  color: var(--hs-wood-ink);
}
.journal {
  padding: 10px 14px;
}
summary {
  padding-block: 4px;
  font-weight: 650;
}
.journal h4 {
  margin: 10px 0 6px;
}
.pages article {
  padding: 8px 10px;
  border-left: 2px dashed var(--hs-line);
  color: var(--color-text-secondary);
}
.pages .recorded {
  background: var(--leaf-wash);
  border-left: 2px solid var(--leaf-accent);
  color: var(--color-text);
}
@container (max-width: 660px) {
  .chart,
  .pages,
  .choices {
    grid-template-columns: minmax(0, 1fr);
  }
  .routes button {
    flex-direction: column;
    justify-content: start;
    text-align: center;
    gap: 3px;
    padding: 6px 3px;
  }
  .routes,
  .choices {
    gap: 5px;
  }
  .boarding {
    border-left: 0;
    border-top: 1px dashed var(--hs-line);
  }
  .scene,
  .receipt,
  .hold,
  .bill,
  .choices article > button {
    padding: 10px;
  }
  .scene-art {
    width: 64px;
    height: 64px;
  }
  .voyage .recent {
    margin-right: 0;
    clear: both;
  }
}
</style>
