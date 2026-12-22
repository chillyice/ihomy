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
              { linked: node?.challenge?.linked, rough: node?.challenge?.rush },
              { visited: node?.done, current: id === trip.position, chosen: id === selected, origin: id === 0, goal: id === 80 },
            ]"
            :style="{ '--x': (id % 9) + 0.5 * shifts[Math.floor(id / 9)], '--y': Math.floor(id / 9) }"
            :aria-label="cellLabel(node, id)"
            :title="cellLabel(node, id)"
            :aria-pressed="selected === id"
            :disabled="busy || !!live || !node || (node.done && node.kind !== 'INN')"
            @click="choose(id)"
          >
            <MaterialIcon v-if="!textMode && node?.challenge?.job" :code="node.challenge.job.item" />
            <BestiaryPortrait v-if="!textMode && node?.challenge?.battle" :code="node.challenge.code" />
            <svg viewBox="0 0 32 32" aria-hidden="true">
              <path :d="glyphs[icon(node, id)]" />
            </svg>
            <b v-if="node?.challenge" class="mark">{{ marker(node) }}</b>
          </button>
        </div>
        <div class="key">
          <span v-for="kind in ['WORK', 'PROCESS', 'CHEST', 'FIGHT', 'INN', 'END']" :key="kind" :class="kind">
            <svg viewBox="0 0 32 32" aria-hidden="true"><path :d="glyphs[kind]" /></svg>{{ t(kind) }}
          </span>
        </div>
        <div class="legend">{{ t('legend') }}</div>
      </div>
      <div class="aside">
        <div class="kit">
          <span>{{ t('blade') }} {{ gear(pack.blade) }}</span>
          <span>{{ t('coat') }} {{ gear(pack.coat) }}</span>
          <span>{{ t('bombs') }} ×{{ pack.bombs }}</span>
          <button class="hs-mini" type="button" :disabled="busy || !!live || !pack.tonics || !pack.heal" @click="act('VOY_DRINK')">
            {{ t('tonics') }} ×{{ pack.tonics }} <b v-if="pack.heal && pack.tonics">+{{ pack.heal }}</b>
          </button>
        </div>
        <div class="chain">
          <span v-for="k in ['WORK', 'PROCESS', 'FIGHT']" :key="k" :class="{ active: nextKind === k }">{{ t(k) }}</span>
          <small>{{ t(nextKind ? 'chain' + nextKind : 'chain') }}</small>
        </div>
        <div class="decide" ref="decision">
          <RiverChallenge
            v-if="live"
            :brief="grid[live.id].challenge"
            v-bind="{ live, skillName, itemName, textMode, busy }"
            :life="pack.life"
            @push="act('VOY_PUSH', String(live.id))"
          />
          <template v-else-if="showReport">
            <RiverChallenge
              @playing="playing = $event"
              :brief="report.brief"
              v-bind="{ report, skillName, itemName, battleTable, textMode }"
            />
            <button type="button" class="hs-mini" v-if="!playing && !report.won" :disabled="busy" @click="choose(report.id)">
              {{ t('retry') }}
            </button>
          </template>
          <template v-else-if="cell">
            <RiverChallenge v-if="cell.challenge" :brief="cell.challenge" v-bind="{ skillName, itemName, battleTable, textMode }" />
            <h4 v-else>{{ t(cell.kind) }}</h4>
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
              :class="{ warn: fatal(move), bypass: move.code === 'BOMB' }"
              :disabled="busy || move.coins + pack.coins < 0"
              @click="play(move)"
            >
              <strong>{{ moveLabel(move) }}</strong>
              <span>
                <b v-for="key in effects(move)" :key="key" :class="{ cost: move[key] < 0 }"
                  >{{ t(key) }} {{ move[key] > 0 ? '+' : '' }}{{ move[key] }}</b
                >
                <b v-if="fatal(move)" class="cost">{{ t(cell.challenge && move.code !== 'BOMB' ? 'possibleLoss' : 'fatal') }}</b>
              </span>
            </button>
            <div v-if="cell.challenge && !textMode" class="kit">
              <button type="button" class="hs-mini" :disabled="busy" @click="emit('prepare', { pane: 'GEAR', cell: cell.id })">
                {{ t('changeGear') }} ↗
              </button>
              <button
                v-if="cell.challenge.battle"
                type="button"
                class="hs-mini"
                :disabled="busy"
                @click="emit('prepare', { pane: 'SKILLS', cell: cell.id })"
              >
                {{ t('changeSkills') }} ↗
              </button>
            </div>
            <button v-if="confirm" type="button" class="hs-mini" @click="confirm = ''">{{ t('cancel') }}</button>
          </template>
          <template v-else>
            <h4>{{ t(trip.inns === route.inns ? 'goEnd' : 'goExplore') }}</h4>
            <p>{{ t(trip.step === 0 ? 'begin' : 'adjacent') }}</p>
          </template>
          <p class="feedback" v-if="feedback && !(showReport && playing)">{{ feedback }}</p>
        </div>
        <div v-if="trip.inns && !live" class="stops">
          <button v-if="!cell?.done" class="hs-mini" type="button" :disabled="busy" @click="choose(inn.id)">{{ t('returnInn') }}</button>
          <slot name="stop" />
        </div>
        <details v-if="route.commission" class="errand">
          <summary>{{ t('task') }} · {{ route.commission.progress }}/{{ route.commission.goal }}</summary>
          <RiverCommission :route="route" sailing />
        </details>
        <small v-if="route.order?.active">{{ t('carry') }} {{ route.order.progress }}/{{ route.order.quantity }}</small>
        <div v-if="!live" class="leave">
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
import { computed, ref, watch, nextTick, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import glyphs from './riverGlyphs'
import BestiaryPortrait from './BestiaryPortrait.vue'
import MaterialIcon from './MaterialIcon.vue'
import RiverChallenge from './RiverChallenge.vue'
import RiverCommission from './RiverCommission.vue'
import messages from './riverVoyageMessages'

const props = defineProps({
  trip: Object,
  resumeCell: Number,
  route: Object,
  report: Object,
  skillName: Function,
  battleTable: Object,
  textMode: Boolean,
  busy: Boolean,
  itemName: Function,
  pages: Array,
  extraPercent: Number,
})
const emit = defineEmits(['act', 'prepare'])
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
const nextKind = computed(() => props.trip.nextKind)
const live = computed(() => props.trip.work)
const showReport = ref(!!props.report && !live.value)
const playing = ref(!!props.report?.wave)
function marker(node) {
  if (node.challenge.linked) return '↑'
  if (node.challenge.rush) return '!'
  return node.challenge.battle?.enemies.length > 1 ? '×2' : ''
}
onMounted(() => {
  if (live.value) choose(live.value.id)
  else if (grid.value[props.resumeCell]?.challenge) choose(props.resumeCell)
})
watch(
  () => props.report,
  (value) => {
    showReport.value = !!value
    playing.value = !!value?.wave
    if (value) selected.value = null
  },
)
const feedback = ref('')
const confirm = ref('')
const leaving = ref(false)
const act = (action, target = props.route.code) => emit('act', { action, target, quantity: 1 })
async function choose(id) {
  showReport.value = false
  selected.value = id
  confirm.value = ''
  leaving.value = false
  feedback.value = ''
  await nextTick()
  decision.value?.scrollIntoView({ block: 'nearest' })
}
function moveLabel(move) {
  if (confirm.value === move.code) return t('confirm')
  if (cell.value.challenge && move.code !== 'BOMB') return t(cell.value.kind === 'FIGHT' ? 'engage' : 'startWork')
  return t(move.code)
}
const fatal = (move) => (move.code !== 'BOMB' && cell.value.challenge ? cell.value.challenge.risk : -move.life) >= pack.value.life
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
    if (now.work && !old.work) choose(now.work.id)
    if (!now.work && old.work && !props.report) selected.value = null
    const notes = []
    if (now.step > old.step) {
      const node = grid.value[now.position]
      if (!props.report) notes.push(now.bypassed > old.bypassed ? t('bypassed') : t('resolved', { kind: t(node.kind) }))
      if (node.kind !== 'INN') selected.value = null
    }
    if (now.shells > old.shells) notes.push(t('shellGain', { n: now.shells - old.shells }))
    if (now.found > old.found) notes.push(t('banked', { name: props.itemName(props.route.item), n: now.found - old.found }))
    if (now.pack.level > old.pack.level) notes.push(t('levelUp', { n: now.pack.level }))
    for (const key of ['life', 'coins', 'xp', 'blade', 'coat', 'tonics', 'bombs']) {
      const diff = now.pack[key] - old.pack[key]
      if (key === 'life' && props.report?.loss && now.pack.level === old.pack.level) continue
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
  (node?.challenge
    ? ' · ' +
      local(node.challenge, 'name') +
      ' · ' +
      t('level', { n: node.challenge.level }) +
      (node.challenge.linked ? ' · ' + t('boost') : '') +
      (node.challenge.rush ? ' · ' + t('rush') : '')
    : '') +
  (node?.challenge?.job ? ' · ' + t('successRate') + ' ' + node.challenge.job.successBp / 100 + '%' : '') +
  (node?.done ? ' · ' + t('done') : '')
function icon(node, id) {
  if (id === props.trip.position) return 'START'
  if (id === 0) return 'anchor'
  if (id === 80) return 'END'
  if (node?.done && node.kind !== 'INN') return 'done'
  return node?.kind || 'fog'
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
.hex :deep(.bestiary-portrait),
.hex :deep(.hs-material-icon) {
  position: absolute;
  width: 64%;
  height: 55%;
  filter: drop-shadow(0 1px 2px #071c25);
}
.hex:has(.hs-material-icon, .bestiary-portrait) > svg {
  display: none;
}
.hex .mark {
  position: absolute;
  bottom: 9%;
  right: 19%;
  font-size: clamp(11px, 1.8cqi, 16px);
  text-shadow:
    0 1px 3px #142c38,
    0 0 3px #142c38;
  color: #fff;
}
.hex.linked {
  --rim: #ffe275;
  box-shadow: inset 0 0 0 4px #ffe275;
}
.hex.linked::before {
  inset: 3px;
}
.hex.linked .mark {
  color: #ffe275;
}
.legend {
  text-align: center;
  font-size: 12px;
  color: #d5e6db;
  margin-top: 6px;
}
.chain {
  display: flex;
  align-items: center;
  gap: 4px 10px;
  flex-wrap: wrap;
  padding: 8px 12px;
  background: var(--hs-paper);
  border-radius: var(--hs-radius);
  box-shadow: var(--hs-inset);
  font-size: 13px;
}
.chain span + span::before {
  content: '→';
  padding-right: 10px;
  color: var(--color-text-secondary);
}
.chain span.active {
  color: var(--color-brand);
  font-weight: 800;
}
.chain small {
  flex-basis: 100%;
}
.move.bypass {
  background: transparent;
  color: var(--color-text-secondary);
  font-size: 13px;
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
.PROCESS {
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
  grid-template-columns: minmax(0, 1fr);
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
