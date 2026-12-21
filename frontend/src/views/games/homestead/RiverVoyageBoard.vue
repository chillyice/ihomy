<template>
  <section class="helm">
    <div class="top">
      <strong>{{ t('level', { n: pack.level }) }}</strong>
      <div class="health">
        <span :style="{ width: (100 * pack.life) / pack.maxLife + '%' }"></span><b>{{ t('life') }} {{ pack.life }} / {{ pack.maxLife }}</b>
      </div>
      <span>{{ t('xp') }} {{ pack.xp }}/{{ pack.next }}</span>
      <span class="coins">{{ t('coins') }} {{ pack.coins }}</span>
      <span v-if="trip.shells">{{ t('shellGain', { n: trip.shells }) }}</span>
      <span>{{ t('explored', { n: trip.step }) }} / {{ trip.steps }}</span>
      <strong>{{ t('INN') }} {{ trip.inns }}/{{ route.inns }}</strong>
    </div>
    <div class="play">
      <div class="map">
        <div class="grid" :style="{ '--span': 9 + Math.max(...shifts) / 2 }" role="group" :aria-label="t('map')">
          <button
            v-for="(node, id) in grid"
            :key="id"
            type="button"
            class="hex"
            :class="[
              node?.kind || 'fog',
              { visited: node?.done, current: id === trip.position, chosen: id === selected, origin: id === 0, goal: id === 80 },
            ]"
            :style="{ '--x': (id % 9) + 0.5 * shifts[Math.floor(id / 9)], '--y': Math.floor(id / 9) }"
            :aria-label="cellLabel(node, id)"
            :title="cellLabel(node, id)"
            :aria-pressed="selected === id"
            :disabled="busy || !node || (node.done && node.kind !== 'INN')"
            @click="choose(id)"
          >
            <svg viewBox="0 0 32 32" aria-hidden="true">
              <path :d="glyphs[icon(node, id)]" />
            </svg>
          </button>
        </div>
        <div class="key">
          <span v-for="kind in ['WORK', 'EVENT', 'CHEST', 'FIGHT', 'INN', 'END']" :key="kind" :class="kind">
            <svg viewBox="0 0 32 32" aria-hidden="true"><path :d="glyphs[kind]" /></svg>{{ t(kind) }}
          </span>
        </div>
      </div>
      <div class="aside">
        <div class="kit">
          <span>{{ t('blade') }} {{ gear(pack.blade) }}</span>
          <span>{{ t('coat') }} {{ gear(pack.coat) }}</span>
          <span>{{ t('bombs') }} ×{{ pack.bombs }}</span>
          <button class="hs-mini" type="button" :disabled="busy || !pack.tonics || !pack.heal" @click="act('VOY_DRINK')">
            {{ t('tonics') }} ×{{ pack.tonics }} <b v-if="pack.heal && pack.tonics">+{{ pack.heal }}</b>
          </button>
        </div>
        <div class="decide" ref="decision" aria-live="polite">
          <template v-if="cell">
            <h4>
              {{ cellName }} <small v-if="cell.kind === 'FIGHT'">{{ t('danger', { n: cell.danger }) }}</small>
            </h4>
            <p v-if="cell.text">{{ local(cell, 'text') }}</p>
            <p v-if="cell.kind === 'CHEST'" :data-hs-item="route.item">
              {{ t('box', { item: itemName(route.item), chance: extraPercent }) }}
            </p>
            <p v-if="cell.kind === 'END'">{{ t(cell.moves.length ? 'dock' : 'missing', { n: route.inns - trip.inns }) }}</p>
            <p v-if="cell.kind === 'INN'">{{ t(cell.done ? 'shop' : 'mooring') }}</p>
            <button
              v-for="move in cell.moves"
              :key="move.code"
              type="button"
              class="move"
              :class="{ warn: fatal(move) }"
              :disabled="busy || move.coins + pack.coins < 0"
              @click="play(move)"
            >
              <strong>{{ moveLabel(move) }}</strong>
              <span>
                <b v-for="key in effects(move)" :key="key" :class="{ cost: move[key] < 0 }"
                  >{{ t(key) }} {{ move[key] > 0 ? '+' : '' }}{{ move[key] }}</b
                >
                <b v-if="fatal(move)" class="cost">{{ t('fatal') }}</b>
              </span>
            </button>
            <button v-if="confirm" type="button" class="hs-mini" @click="confirm = ''">{{ t('cancel') }}</button>
          </template>
          <template v-else>
            <h4>{{ t(trip.inns === route.inns ? 'goEnd' : 'goExplore') }}</h4>
            <p>{{ t(trip.step === 0 ? 'begin' : 'adjacent') }}</p>
          </template>
          <p class="feedback" v-if="feedback">{{ feedback }}</p>
        </div>
        <div v-if="trip.inns" class="stops">
          <button v-if="!cell?.done" class="hs-mini" type="button" :disabled="busy" @click="choose(inn.id)">{{ t('returnInn') }}</button>
          <slot name="stop" />
        </div>
        <details v-if="route.commission" class="errand">
          <summary>{{ t('task') }} · {{ route.commission.progress }}/{{ route.commission.goal }}</summary>
          <RiverCommission :route="route" sailing />
        </details>
        <small v-if="route.order?.active">{{ t('carry') }} {{ route.order.progress }}/{{ route.order.quantity }}</small>
        <div class="leave">
          <template v-if="leaving">
            <span>{{ t('leaveWarn') }}</span>
            <button class="hs-mini is-danger" type="button" :disabled="busy" @click="act('VOY_LAND')">{{ t('leaveNow') }}</button>
            <button class="hs-mini" type="button" @click="leaving = false">{{ t('cancel') }}</button>
          </template>
          <button v-else type="button" class="hs-mini" :disabled="busy" @click="leaving = true">{{ t('leave') }}</button>
        </div>
      </div>
    </div>
  </section>
</template>

<script setup>
import { computed, ref, watch, nextTick } from 'vue'
import { useI18n } from 'vue-i18n'
import RiverCommission from './RiverCommission.vue'
import messages from './riverVoyageMessages'

const props = defineProps({ trip: Object, route: Object, busy: Boolean, itemName: Function, pages: Array, extraPercent: Number })
const emit = defineEmits(['act'])
const { t, locale } = useI18n({ useScope: 'local', messages })
const local = (row, key) => (locale.value.startsWith('en') && row[key + 'En']) || row[key]
const pack = computed(() => props.trip.pack)
const gear = (n) => (n ? t('level', { n }) : t('empty'))
const shifts = computed(() => props.trip.rowShifts || [0, 1, 2, 1, 2, 3, 2, 3, 4])
const grid = computed(() => {
  const slots = Array(81).fill(null)
  for (const node of props.trip.cells) slots[node.id] = node
  return slots
})
const inn = computed(() => props.trip.cells.find((n) => n.done && n.kind === 'INN'))
const decision = ref(null)
const selected = ref(null)
const cell = computed(() => grid.value[selected.value])
const cellName = computed(() => {
  const row = cell.value
  if (row.name) return local(row, 'name')
  if (row.kind === 'WORK') return t('jobs.' + props.route.code)
  if (row.kind === 'FIGHT') return t('foes.' + props.route.code)
  return t(row.kind)
})
const feedback = ref('')
const confirm = ref('')
const leaving = ref(false)
const act = (action, target = props.route.code) => emit('act', { action, target, quantity: 1 })
async function choose(id) {
  selected.value = id
  confirm.value = ''
  leaving.value = false
  feedback.value = ''
  await nextTick()
  decision.value?.scrollIntoView({ block: 'nearest' })
}
function moveLabel(move) {
  if (confirm.value === move.code) return t('confirm')
  const choice = move.code === 'SCOUT' ? cell.value.safe : move.code === 'HELP' ? cell.value.risky : null
  return choice ? choice[locale.value.startsWith('en') ? 'en' : 'zh'] : t(move.code)
}
const fatal = (move) => move.life + pack.value.life <= 0
const effects = (move) => ['life', 'coins', 'xp', 'blade', 'coat', 'tonics', 'bombs'].filter((key) => move[key])
function play(move) {
  if (fatal(move) && confirm.value !== move.code) {
    confirm.value = move.code
    return
  }
  act('VOY_CELL', cell.value.id + ':' + move.code)
}
watch(
  () => props.trip,
  (now, old) => {
    confirm.value = ''
    if (!now || !old) return
    const notes = []
    if (now.step > old.step) {
      const node = grid.value[now.position]
      notes.push(t('resolved', { kind: t(node.kind) }))
      if (node.kind !== 'INN') selected.value = null
    }
    if (now.shells > old.shells) notes.push(t('shellGain', { n: now.shells - old.shells }))
    if (now.found > old.found) notes.push(t('banked', { name: props.itemName(props.route.item), n: now.found - old.found }))
    if (now.pack.level > old.pack.level) notes.push(t('levelUp', { n: now.pack.level }))
    for (const key of ['life', 'coins', 'xp', 'blade', 'coat', 'tonics', 'bombs']) {
      const diff = now.pack[key] - old.pack[key]
      if (diff && !(key === 'xp' && now.pack.level !== old.pack.level)) notes.push(t(key) + (diff > 0 ? '+' : '') + diff)
    }
    if (notes.length) feedback.value = notes.join(' · ')
  },
)
watch(
  () => props.pages.filter((row) => row.unlocked).length,
  (now, old) => {
    if (now > old) feedback.value += ' · ' + t('newNote')
  },
)
const cellLabel = (node, id) =>
  t('location', { row: Math.floor(id / 9) + 1, col: (id % 9) + 1 }) +
  ' ' +
  t(node?.kind || (id === 80 ? 'END' : 'hidden')) +
  (node?.done ? ' · ' + t('done') : '')
function icon(node, id) {
  if (id === props.trip.position) return 'START'
  if (id === 0) return 'anchor'
  if (id === 80) return 'END'
  if (node?.done && node.kind !== 'INN') return 'done'
  return node?.kind || 'fog'
}
const glyphs = {
  anchor: 'M16 10v17 M8 13h16 M4 19q2 8 12 9 10-1 12-9 M3 22l1-5 5 3 M23 20l5-3 1 5 M16 4a3 3 0 1 0 .1 0Z',
  START: 'M3 19h26l-5 7H8z M15 18V4L5 16h10 M18 6l8 10h-8z M7 29q4-2 9 0t9 0',
  END: 'M8 28V4m1 2q5-4 10-1t9 0l-4 6 4 5q-5 3-10 0t-9 0 M4 28h10',
  WORK: 'M6 4h11l6 6-5 5-6-6H6z M20 13L7 28l-3-3 13-14 M23 10l4 4-5 5-4-4',
  FIGHT: 'M5 4l6 2 14 16-3 3L6 10z M19 26l7-7m-2 5 4 4 M20 10l3-4 5-1-1 5-4 4 M12 18l-6 6 3 3 6-6 M5 19l8 8m-6-2-3 3',
  EVENT: 'M16 3 29 16 16 29 3 16z M12 13a4 4 0 1 1 6 3.4q-2 1-2 3 M16 22v.4',
  INN: 'M3 13q6 0 13-9 7 9 13 9L25 16H7z M8 16v11m16-11v11M4 28h24 M13 27v-8h6v8 M16 4V2',
  CHEST: 'M4 14V9q1-3 4-3h16q3 0 4 3v17H4z M4 14h9m6 0h9M13 13h6v6h-6z M9 7v6m14-6v6M9 17v8m14-8v8',
  fog: 'M6 15q2-2 5 0t5 0 5 0 5 0 M11 20q2-2 5 0t5 0',
  done: 'M8 16l5 5L24 10',
}
</script>
<style scoped>
.helm {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 10px;
  container-type: inline-size;
}
.top,
.kit,
.leave,
.key,
.stops {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 14px;
}
.top {
  font-size: 13px;
  border-top: 1px solid var(--hs-line);
  padding-top: 10px;
}
.health {
  flex: 1 0 140px;
  max-width: 290px;
  position: relative;
  text-align: center;
  line-height: 24px;
  color: #fff4d8;
  background: #472b2a;
  border-radius: 20px;
  overflow: hidden;
}
.health span {
  position: absolute;
  inset: 0 auto 0 0;
  background: linear-gradient(#c76f50, #a93932);
}
.health b {
  position: relative;
}
.coins,
.top strong {
  color: var(--hs-wood-ink);
}
.play {
  display: grid;
  grid-template-columns: minmax(0, 1.35fr) minmax(290px, 1fr);
  gap: clamp(12px, 2cqi, 26px);
  align-items: start;
}
.map {
  background: radial-gradient(ellipse at 18% 0%, #407678, transparent 58%), linear-gradient(148deg, #244c50, #122e38);
  border: 1px solid #977545;
  box-shadow:
    inset 0 0 0 3px #162c317a,
    inset 0 0 0 4px #d9b36b70;
  border-radius: 12px;
  padding: clamp(8px, 1.15cqi, 18px);
  align-self: start;
}
.grid {
  margin: auto;
  position: relative;
  width: min(100%, max(465px, 68vh));
  --span: 11;
  aspect-ratio: var(--span) / 8.083;
}
.hex {
  --x: 0;
  --y: 0;
  position: absolute;
  left: calc(var(--x) * 100% / var(--span));
  top: calc(var(--y) * 100% * 3 / 28);
  width: calc(100% / var(--span));
  height: calc(100% / 7);
  border: 0;
  cursor: pointer;
  background: var(--rim, #719696);
  color: #fff3ca;
  display: grid;
  place-items: center;
  padding: 0;
  clip-path: polygon(50% 2%, 98% 26%, 98% 74%, 50% 98%, 2% 74%, 2% 26%);
}
.hex::before {
  content: '';
  position: absolute;
  inset: 1.75px;
  clip-path: inherit;
  background: linear-gradient(140deg, #ffffff21, transparent 60%, #09142436), var(--fill, #244c54);
}
.hex:disabled {
  cursor: default;
}
.helm svg {
  stroke: currentColor;
  fill: none;
  stroke-width: 2.1;
  stroke-linecap: round;
  stroke-linejoin: round;
  position: relative;
}
.hex svg {
  width: 63%;
  filter: drop-shadow(0 1px 1px #0005);
}
.fog {
  --rim: #7faca543;
  --fill: #173944;
  color: #528087;
}
.fog svg {
  width: 52%;
  stroke-width: 1.6;
}
.WORK {
  --fill: #3a8261;
  --rim: #b4edaf;
}
.EVENT {
  --fill: #456d99;
  --rim: #9dd6fb;
}
.FIGHT {
  --fill: #9d4537;
  --rim: #ffc0a5;
}
.CHEST {
  --fill: #996126;
  --rim: #ffdb75;
}
.INN {
  --fill: #267c81;
  --rim: #8df2ee;
}
.END,
.goal {
  --fill: #805376;
  --rim: #f5bffa;
  color: #ffe4fa;
}
.visited:not(.INN) {
  --fill: #457474;
  --rim: #628f8b;
  color: #a6cebe;
}
.hex.origin {
  --fill: #24584e;
  --rim: #f9d697;
  color: #f9d697;
}
.hex.current {
  --fill: #ebbf70;
  --rim: #fff1b1;
  color: #412d1c;
}
.hex.goal {
  --rim: #ffde9e;
  color: #fff5be;
  --fill: #a04e44;
}
.hex.current svg {
  filter: none;
}
.hex:is(:hover:enabled, :focus-visible, .chosen) {
  background: #fff8ce;
  color: white;
  filter: brightness(1.22);
}
.hex:is(:hover:enabled, :focus-visible, .chosen)::before {
  inset: 4px;
}
.key {
  justify-content: center;
  gap: 6px 12px;
  color: #f8ecd0;
  padding-top: 10px;
  font-size: 12px;
}
.key span {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}
.key svg {
  width: 17px;
  color: var(--rim);
}
.aside {
  display: grid;
  gap: 12px;
  min-width: 0;
}
.kit {
  font-size: 13px;
}
.decide {
  display: grid;
  gap: 9px;
  padding: 14px;
  background: var(--color-card);
  border-radius: var(--hs-radius);
  border: 1px solid var(--hs-line);
  scroll-margin-block: 12px;
}
.decide h4,
.decide p {
  margin: 0;
  line-height: 1.5;
}
.decide p,
small,
.leave,
.stops,
.errand {
  font-size: 13px;
  color: var(--color-text-secondary);
}
.decide .feedback {
  color: var(--hs-wood-ink);
}
.move {
  text-align: left;
  display: grid;
  gap: 4px;
  background: var(--hs-grain), var(--hs-wood);
  color: var(--hs-wood-ink);
  padding: 10px 12px;
  border: 1px solid var(--hs-line);
  border-radius: 8px;
  cursor: pointer;
  font: inherit;
}
.move:enabled:hover {
  border-color: var(--color-brand);
}
.move span {
  display: flex;
  flex-wrap: wrap;
  gap: 3px 9px;
  color: var(--color-brand);
  font-size: 12px;
}
.move .cost {
  color: var(--color-expense);
}
.move.warn {
  border-color: var(--color-expense);
}
.move:disabled {
  opacity: 0.6;
  cursor: default;
}
.leave {
  border-top: 1px solid var(--hs-line);
  padding-top: 10px;
}
summary,
.stops :deep(summary) {
  cursor: pointer;
  color: var(--hs-wood-ink);
  line-height: 2;
}
.stops :deep(details) {
  width: 100%;
}
@container (max-width:735px) {
  .play {
    grid-template-columns: minmax(0, 1fr);
    gap: 9px;
  }
  .aside {
    gap: 9px;
  }
  .top,
  .kit {
    font-size: 12px;
    gap: 5px 10px;
  }
  .key {
    gap: 4px 7px;
    font-size: 11px;
  }
  .key svg {
    width: 14px;
  }
  .decide {
    padding: 10px;
    gap: 7px;
  }
  .hex::before {
    inset: 1.2px;
  }
  .grid {
    max-width: 480px;
  }
}
</style>
