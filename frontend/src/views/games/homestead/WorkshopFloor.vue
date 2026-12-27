<template>
  <div ref="floor" class="floor" :class="{ compact: scale < 800 }" @keydown.esc="closeBook">
    <template v-for="stop in stops.slice(0, 2)" :key="stop.role">
      <button
        v-show="!(chosen && stop.role === 'prep')"
        type="button"
        :data-station="stop.role"
        class="station"
        :class="stop.role"
        :style="{ left: stop.x + '%', top: stop.y + '%' }"
        @focus="reveal($event, stop)"
        @click="visit(stop)"
      >
        <span class="inscription">
          {{ t(stop.label) }}
          <small v-if="stop.role === 'work' && activity?.skill === skill">{{ t(activity.paused ? 'floorPaused' : 'floorHere') }}</small>
        </span>
      </button>
    </template>
    <div v-if="stops.length > 2" class="lintel">
      <button
        v-for="stop in stops.slice(2)"
        :key="stop.role"
        type="button"
        :data-station="stop.role"
        @focus="reveal($event, stop)"
        @click="visit(stop)"
      >
        <template v-if="stop.role === 'site'"
          >{{ t(stop.label) }} <small>{{ row.level }}/{{ row.maxLevel }}</small></template
        >
        <template v-else
          >{{ decor.name }} <small v-if="decor.phase">{{ t(stop.label) }}</small></template
        >
      </button>
    </div>
    <template v-if="portrait && !chosen">
      <div v-for="from in waypoints" :key="from.role" class="walk" :style="{ left: from.x + '%' }">
        <template v-for="to in waypoints" :key="to.role">
          <button
            v-if="from !== to"
            type="button"
            :aria-label="t('floorTurn', { place: t(to.label) })"
            @focus="reveal($event, from)"
            @click="walkTo(to)"
          >
            {{ to.x < from.x ? '‹ ' : '' }}{{ t(to.label) }}{{ to.x > from.x ? ' ›' : '' }}
          </button>
        </template>
      </div>
    </template>

    <section v-if="chosen" class="ledger" :style="{ left: stops[1].x + '%' }" :aria-label="t(stops[1].label)" @pointerdown.stop @wheel.stop>
      <div class="book-heading">
        <select ref="select" v-model="picked" :aria-label="t('floorRecipe')">
          <option v-for="{ recipe } in book" :key="recipe.code" :value="recipe.code">
            {{ pickName(recipe, locale) }} · {{ recipe.level }}
          </option>
        </select>
        <button type="button" :aria-label="t('floorClose')" @click="closeBook">×</button>
      </div>
      <div class="stock">
        <div class="hint">
          <span>{{ t('floorCheck') }}</span
          ><span>{{ t('floorStock') }}</span>
        </div>
        <button
          v-for="need in bill"
          :key="need.item"
          type="button"
          :title="t('floorSource', { item: itemName(need.item) })"
          @click="emit('visit', 'chain:' + need.item)"
        >
          <MaterialIcon :code="need.item" />
          <span class="material-name">{{ itemName(need.item) }} ›</span>
          <b :class="{ missing: (inventory[need.item] || 0) < need.qty }">{{ inventory[need.item] || 0 }} / {{ need.qty }}</b>
        </button>
      </div>
      <button type="button" class="open-order" @click="emit('visit', 'recipe:' + skill + ':' + chosen.code)">{{ t('floorWork') }} ›</button>
    </section>
  </div>
</template>

<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { ingredientBill, pickName } from '@/utils/games/homestead'
import { workshopMessages, preparationBook, workshopStops } from './workshopFloor'
import MaterialIcon from './MaterialIcon.vue'

const props = defineProps({
  skill: String,
  row: Object,
  decor: Object,
  portrait: Boolean,
  scale: Number,
  activity: Object,
  inventory: { type: Object, default: () => ({}) },
  recipes: { type: Array, default: () => [] },
  skills: { type: Array, default: () => [] },
  itemName: { type: Function, default: (code) => code },
})
const emit = defineEmits(['visit', 'focus'])
const { t, locale } = useI18n({ useScope: 'local', messages: workshopMessages })
const floor = ref()
const stops = computed(() => workshopStops(props.skill, props.row, props.decor))
const waypoints = computed(() => stops.value.filter((s) => s.role !== 'decor').sort((a, b) => a.x - b.x))
const book = computed(() => {
  const skill = props.skills.find((row) => row.code === props.skill)
  return preparationBook(props.skill, props.recipes, props.inventory, skill?.level || 1, props.row)
})
const picked = ref('')
const select = ref()
const chosen = computed(() => picked.value && book.value.find(({ recipe }) => recipe.code === picked.value)?.recipe)
const bill = computed(() => ingredientBill(chosen.value.inputs, props.inventory))
watch(
  () => props.skill,
  () => {
    picked.value = ''
  },
)

function reveal(event, stop) {
  if (event.currentTarget.matches(':focus-visible')) emit('focus', stop.x, 50)
}
function walkTo(stop) {
  emit('focus', stop.x, 50)
  floor.value.querySelector('[data-station="' + stop.role + '"]')?.focus({ preventScroll: true })
}
async function visit(stop) {
  if (stop.role !== 'prep' || !book.value.length) return emit('visit', stop.target)
  picked.value = book.value[0].recipe.code
  emit('focus', stop.x, 50)
  await nextTick()
  select.value?.focus({ preventScroll: true })
}
async function closeBook(event) {
  if (!picked.value) return
  event.preventDefault()
  event.stopPropagation()
  picked.value = ''
  await nextTick()
  floor.value?.querySelector('[data-station="prep"]')?.focus({ preventScroll: true })
}
</script>

<style scoped>
.floor {
  position: absolute;
  inset: 0;
  pointer-events: none;
  color: #fff6db;
  font: 600 clamp(16px, 1.5cqw, 23px) / 1.25 var(--hs-font);
}
.floor button {
  pointer-events: auto;
  background: none;
  color: inherit;
  font: inherit;
  border: 0;
  padding: 0;
  cursor: pointer;
  min-height: 44px;
  min-width: 44px;
}
.floor button:focus-visible,
.ledger select:focus-visible {
  outline: 3px solid #ffc964;
  outline-offset: 2px;
  box-shadow: 0 0 0 5px #273c33;
}
.station {
  position: absolute;
  transform: translate(-50%, -50%);
  display: grid;
  place-items: center;
  white-space: nowrap;
  width: 23%;
  height: 26%;
}
.station::before {
  content: '';
  position: absolute;
  inset: 0;
  background: radial-gradient(ellipse, #ffe9a84d, transparent 70%);
  transition: opacity 0.18s;
  opacity: 0;
}
.station:is(:hover, :focus-visible)::before {
  opacity: 1;
}
.inscription {
  position: absolute;
  bottom: calc(100% - 12px);
  padding: 10px 24px;
  background: var(--hs-ink-ribbon);
  text-shadow: 0 1px 3px #241709;
  letter-spacing: 0.04em;
  transition: transform 0.18s;
}
.work .inscription {
  isolation: isolate;
  background: none;
}
.work .inscription::before {
  content: '';
  position: absolute;
  z-index: -1;
  inset: 0;
  background: var(--vermilion);
  mask: var(--hs-ink-ribbon);
}
.inscription::after {
  content: '';
  position: absolute;
  top: calc(100% + 6px);
  left: 50%;
  width: 8px;
  height: 8px;
  transform: translateX(-50%) rotate(45deg);
  background: #ffe3a2;
  outline: 1px solid #4d301a;
  box-shadow: 0 0 0 4px #fff3cc80;
}
.station:is(:hover, :focus-visible) .inscription {
  transform: translateY(-3px);
  filter: brightness(1.2);
}
.floor small {
  color: #ffe395;
  margin-left: 4px;
  font-size: 0.78em;
}
.lintel {
  position: absolute;
  top: max(19%, calc(50% - 50cqh + 104px));
  left: 50%;
  transform: translate(-50%, -50%);
  background: var(--hs-ink-ribbon);
  display: flex;
  padding: 0 15px;
  font-size: clamp(14px, 1.3cqw, 20px);
  white-space: nowrap;
}
.lintel button {
  padding: 0 9px;
}
.lintel button + button {
  background: linear-gradient(#ebce8d80, #ebce8d80) left center / 1px 41% no-repeat;
}
.compact .station {
  font-size: 15px;
}
.walk {
  position: absolute;
  top: min(81%, calc(50% + 50cqh - 130px));
  transform: translate(-50%, -50%);
  display: flex;
  white-space: nowrap;
  font-size: 14px;
  background: var(--hs-ink-ribbon);
  padding: 0 12px;
}
.walk button {
  padding: 0 7px;
}
.walk button:hover,
.lintel button:hover {
  color: #ffe395;
}
.ledger {
  position: absolute;
  top: 50%;
  transform: translate(-50%, -50%);
  display: flex;
  flex-direction: column;
  width: min(320px, 33%, 82cqw);
  max-height: calc(100cqh - 190px);
  box-sizing: border-box;
  background: var(--color-bg-2);
  color: var(--color-text);
  border-block: 4px solid #734932;
  padding: 5px 12px;
  box-shadow: 0 5px 15px #27180866;
  font-size: 16px;
  pointer-events: auto;
  cursor: auto;
}
.book-heading,
.hint,
.stock button {
  display: flex;
  align-items: center;
  gap: 6px;
  justify-content: space-between;
}
.book-heading select {
  color: inherit;
  font: inherit;
  flex: 1;
  min-height: 44px;
  min-width: 0;
  background: transparent;
  border: none;
}
.book-heading button {
  font-size: 24px;
}
.stock {
  overflow: auto;
  overscroll-behavior: contain;
}
.hint {
  font-size: 13px;
  color: var(--color-text-secondary);
  padding-block: 6px;
}
.stock button {
  border-top: 1px solid var(--color-border);
  text-align: left;
  width: 100%;
}
.stock .material-name {
  flex: 1;
}
.stock button b {
  white-space: nowrap;
  font-size: 14px;
  font-variant-numeric: tabular-nums;
}
.stock button:hover,
.missing {
  color: var(--vermilion);
}
.ledger .open-order {
  background: var(--hs-ink-ribbon);
  color: #fff6db;
}
@container (max-height:500px) {
  .ledger {
    max-height: calc(100cqh - 126px);
    padding: 0 6px;
    font-size: 14px;
  }
}
@media (prefers-reduced-motion: reduce) {
  .station:is(:hover, :focus-visible) .inscription {
    transform: none;
  }
  .station::before,
  .inscription {
    transition: none;
  }
}
</style>
