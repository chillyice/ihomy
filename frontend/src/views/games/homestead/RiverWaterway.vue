<template>
  <div class="water">
    <div class="instructions">
      <strong
        >{{ label('days', { n: board.clears })
        }}<template v-if="board.best >= 0"> · {{ label('best', { n: board.best }) }}</template></strong
      >
      <p>{{ label('rules') }}</p>
      <p>{{ label('prize') }}</p>
    </div>
    <div class="course">
      <div class="counts" aria-live="polite">
        <b>{{ label('steps', { n: path.length - 1, max: board.maxSteps }) }}</b>
        <span>{{ label('lights', { n: lights }) }}</span>
      </div>
      <div class="grid" role="group" tabindex="0" :aria-label="label('water')" @keydown="onKey">
        <button
          v-for="cell in cells"
          :key="cell.index"
          type="button"
          :class="[cell.kind, { reached: cell.reached, here: cell.here }]"
          :aria-label="cell.title"
          :title="cell.title"
          :disabled="busy || !cell.open"
          @click="move(cell.index)"
        >
          <span v-if="cell.kind === 'light'" class="lantern" aria-hidden="true"></span>
          <span v-else-if="cell.kind === 'rock'" aria-hidden="true">▲</span>
          <span v-else-if="cell.kind !== 'path'">{{ label(cell.kind) }}</span>
          <b v-if="cell.here" aria-hidden="true">◆</b>
          <span v-else-if="cell.arrow" aria-hidden="true">{{ cell.arrow }}</span>
          <span v-else-if="cell.open" aria-hidden="true">·</span>
        </button>
      </div>
      <div class="buttons">
        <button type="button" class="hs-mini" :disabled="busy || path.length === 1" @click="path.pop()">{{ label('undo') }}</button>
        <button type="button" class="hs-mini" :disabled="busy || path.length === 1" @click="path = [board.start]">
          {{ label('reset') }}
        </button>
        <button
          v-if="docked && (payout > 0 || (challenge && lights >= 2))"
          type="button"
          class="hs-mini is-main"
          :disabled="busy"
          @click="submit"
        >
          {{ payout ? label('settle', { n: payout }) : $t('games.homestead.river.water') }}
        </button>
      </div>
      <p role="status" v-if="docked && !payout">{{ label(board.best === 3 ? 'perfect' : 'improve') }}</p>
      <p role="status" v-else-if="!docked && !cells.some((cell) => cell.open)">{{ label('exhausted') }}</p>
    </div>
  </div>
</template>
<script setup>
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
const props = defineProps({ challenge: Boolean, board: { type: Object, required: true }, busy: Boolean })
const emit = defineEmits(['act'])
const { t } = useI18n()
const label = (key, params) => t('games.homestead.river.' + key, params || {})
const path = ref([props.board.start])
const current = computed(() => path.value.at(-1))
const docked = computed(() => current.value === props.board.end)
const lights = computed(() => props.board.lights.filter((index) => path.value.includes(index)).length)
const payout = computed(() => (props.board.best < 0 ? 3 + 2 * lights.value : Math.max(0, lights.value - props.board.best) * 2))
const directions = { 1: '→', '-1': '←', 5: '↓', '-5': '↑' }
const keys = { ArrowUp: -5, ArrowDown: 5, ArrowLeft: -1, ArrowRight: 1 }
function tile(index) {
  const board = props.board
  if (index === board.start) return 'start'
  if (index === board.end) return 'end'
  if (board.stops.includes(index)) return 'stop' + (board.stops.indexOf(index) + 1)
  if (board.lights.includes(index)) return 'light'
  return board.rocks.includes(index) ? 'rock' : 'path'
}
function allowed(index) {
  if (docked.value || path.value.length > props.board.maxSteps || path.value.includes(index) || props.board.rocks.includes(index))
    return false
  if (index === props.board.end && !path.value.includes(props.board.stops[1])) return false
  if (index === props.board.stops[1] && !path.value.includes(props.board.stops[0])) return false
  const dx = Math.abs((index % 5) - (current.value % 5))
  const dy = Math.abs(Math.floor(index / 5) - Math.floor(current.value / 5))
  return dx + dy === 1
}
const cells = computed(() =>
  Array.from({ length: 25 }, (_, index) => {
    const kind = tile(index)
    const step = path.value.indexOf(index)
    const here = index === current.value
    const title = label('cell', { r: Math.floor(index / 5) + 1, c: (index % 5) + 1, name: label(kind) })
    return {
      index,
      kind,
      open: allowed(index),
      here,
      reached: step >= 0,
      title: step < 0 ? title : title + ' · ' + label(here ? 'here' : 'traveled'),
      arrow: step < 0 ? '' : directions[path.value[step + 1] - index],
    }
  }),
)
function move(index) {
  if (!props.busy && cells.value[index]?.open) path.value.push(index)
}
function onKey(event) {
  const shift = keys[event.key]
  if (!shift) return
  event.preventDefault()
  event.currentTarget.focus({ preventScroll: true })
  move(current.value + shift)
}
function submit() {
  if (!docked.value || (!payout.value && !(props.challenge && lights.value >= 2))) return
  emit('act', { action: 'WATER_SOLVE', target: path.value.map((index) => String.fromCharCode(65 + index)).join(''), quantity: 1 })
}
</script>

<style scoped>
.water {
  display: grid;
  grid-template-columns: minmax(0, 390px) minmax(160px, 1fr);
  align-items: start;
  gap: 20px;
}
.instructions {
  line-height: 1.55;
  grid-column: 2;
  grid-row: 1;
  padding: 12px 14px;
  background: var(--hs-paper);
  border-left: 3px solid var(--hs-line);
}
.instructions p:last-child {
  font-size: 13px;
  color: var(--color-text-secondary);
  margin: 0;
}
.course {
  display: grid;
  gap: 10px;
  width: 100%;
  max-width: 390px;
  justify-self: center;
}
.counts,
.buttons {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}
.counts {
  justify-content: space-between;
}
.grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 4px;
  padding: 8px;
  background: #224e50;
  border-radius: 12px;
  box-shadow: var(--hs-lift);
}
.grid button {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-direction: column;
  aspect-ratio: 1;
  border: 1px solid transparent;
  border-radius: 6px;
  opacity: 1;
  color: #e3fcfb;
  background: #33686b;
  font-size: clamp(11px, 3.8cqi, 14px);
  padding: 0;
}
.grid button:enabled {
  cursor: pointer;
  background: #438485;
  border: 2px solid #fff4bf;
  font-size: clamp(13px, 4cqi, 17px);
}
.grid button:enabled:hover,
.grid button:focus-visible {
  background: #48714c;
  outline: 2px solid #fff;
}
.grid .rock {
  background: #404d50;
  color: #9daaa5;
}
.grid :is(.start, .end, .stop1, .stop2) {
  background: #884125;
  color: #fff4d2;
}
.grid .reached {
  background: #95c9b5;
  color: #12383a;
}
.grid .here {
  background: #ffdf92;
  color: #573617;
}
.grid button span:last-child:not(:first-child) {
  line-height: 1;
}
.lantern {
  width: 37%;
  height: 42%;
  border-radius: 46%;
  background: radial-gradient(#ffe49c, #f6a845 55%, #c65328 64%);
  border-block: 3px solid #6c381e;
  box-shadow: 0 0 12px #fff3a788;
}
@container (max-width:580px) {
  .water {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 12px;
  }
  .instructions {
    font-size: 13px;
    padding: 8px;
  }
  .instructions p {
    margin: 4px 0;
  }
}
</style>
