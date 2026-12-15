<template>
  <section class="hs-inspector">
    <h3 class="hs-sub">{{ $t('games.homestead.remake.blueprints') }}</h3>
    <p v-if="error" role="alert">
      {{ $t('games.homestead.loadFailed') }}
      <button class="hs-mini" type="button" @click="refresh++">{{ $t('games.homestead.retry') }}</button>
    </p>
    <p v-else-if="!loaded" role="status">{{ $t('common.loading') }}</p>
    <template v-else>
      <div class="hs-recipe-line">
        <label>
          {{ $t('games.homestead.remake.gearUse') }}
          <select v-model="use">
            <option v-for="value in ['ALL', 'LIFE', 'COMBAT']" :key="value" :value="value">
              {{ $t('games.homestead.remake.gearUses.' + value) }}
            </option>
          </select>
        </label>
        <label
          >{{ $t('games.homestead.remake.recipeType') }}
          <select v-model="kind">
            <option value="craft">{{ $t('games.homestead.remake.manufacture') }}</option>
            <option value="merge">{{ $t('games.homestead.remake.merge') }}</option>
          </select>
        </label>
        <label
          >{{ $t('games.homestead.remake.blueprint') }}
          <select v-model="selected">
            <optgroup v-for="group in groups" :key="group.label" :label="$t('games.homestead.remake.' + group.label)">
              <option v-for="row in group.rows" :key="row.code" :value="row.code">{{ pickName(row, locale) }}</option>
            </optgroup>
          </select>
        </label>
      </div>
      <template v-if="entry">
        <p>
          {{ skillName(entry.workshop) }} · {{ $t('games.homestead.level', { n: entry.level }) }} ·
          {{ $t('games.homestead.remake.' + (entry.unlocked ? 'learned' : 'undiscovered')) }}
        </p>
        <p>{{ $t('games.homestead.remake.source') }} · {{ sourceLabel(entry.source) }}</p>
        <button v-if="entry.source === 'WILD'" type="button" class="hs-mini" @click="returnToWild">
          {{ $t('games.homestead.tabWild') }} ↗
        </button>
        <button v-if="entry.source === 'TRAIL'" type="button" class="hs-mini" @click="returnToTrail">
          {{ $t('games.homestead.tabTrail') }} ↗
        </button>
        <p v-if="entry.progress != null && !entry.unlocked">
          {{ $t('games.homestead.remake.tracked', { n: entry.progress, max: entry.threshold || 5 }) }}
        </p>
        <template v-if="kind === 'merge'">
          <label v-for="(code, index) in entry.inputs" :key="index" class="hs-recipe-line">
            {{ gearName(code) }}
            <select v-model="inputs[index]" :disabled="!entry.unlocked || busy">
              <option :value="null">{{ $t('games.homestead.remake.chooseGear') }}</option>
              <option v-for="row in candidates(code, index)" :key="row.id" :value="row.id">
                {{ row.name }} +{{ row.enhance }} · #{{ row.id }}
              </option>
            </select>
          </label>
          <p>
            <span :class="{ 'hs-short': coins != null && coins < entry.coins }">{{
              $t('games.homestead.costCoins', { coins: entry.coins })
            }}</span>
            <span v-for="mat in entry.materials" :key="mat.item" :class="{ 'hs-short': inventory && (inventory[mat.item] || 0) < mat.qty }">
              · {{ itemName(mat.item) }} ×{{ mat.qty }}
            </span>
          </p>
          <p>{{ $t('games.homestead.remake.mergeInheritance') }}</p>
          <div class="hs-recipe-line">
            <button type="button" class="hs-card-go" :disabled="busy || !canMerge" @click="submit(false)">
              {{ $t('games.homestead.remake.merge') }}
            </button>
            <button v-if="queueFull != null" type="button" class="hs-mini" :disabled="busy || queueFull || !canMerge" @click="submit(true)">
              {{ $t('games.homestead.queue.add') }}
            </button>
          </div>
        </template>
        <button v-else type="button" class="hs-card-go" :disabled="!entry.unlocked" @click="$emit('craft', entry)">
          {{ $t('games.homestead.gear.craft') }}
        </button>
      </template>
    </template>
  </section>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { homesteadApi } from '@/api'
import { pickName } from '@/utils/games/homestead'
const props = defineProps({
  gear: { type: Array, default: () => [] },
  gearMap: Object,
  busy: Boolean,
  queueFull: { type: Boolean, default: undefined },
  coins: Number,
  inventory: Object,
  skillName: Function,
  itemName: Function,
  merge: Function,
  snapshotTime: Number,
  initialBlueprint: String,
})
const emit = defineEmits(['craft', 'trail', 'wild'])
function returnToWild() {
  const id = Number(entry.value.output.split('_').at(-1))
  const map = Math.floor(id / 4)
  // 合并图样未学时优先补齐未通过的支路，学会后可直接找精英取材。
  if (id % 4 === 3 && !entry.value.unlocked) return emit('wild', map)
  emit('wild', map, id % 4 < 2 ? id : id % 4 === 2 ? id + 1 : id - 1)
}
function returnToTrail() {
  const [, skill, part] = entry.value.output.split('_')
  emit('trail', skill, ['A', 'B', 'PAIR'].indexOf(part) + 1)
}
const { locale, t, te } = useI18n()
const records = ref([])
const loaded = ref(false)
const error = ref(false)
const refresh = ref(0)
const kind = ref('craft')
const use = ref('ALL')
const selected = ref('')
const inputs = ref([null, null])
const filtered = computed(() =>
  records.value.filter(
    (row) =>
      (row.type === 'MERGE') === (kind.value === 'merge') &&
      (use.value === 'ALL' || row.use === use.value || ['TRAIL', 'WILD'].includes(row.source)),
  ),
)
const groups = computed(() =>
  [
    { label: 'learned', rows: filtered.value.filter((row) => row.unlocked) },
    { label: 'undiscovered', rows: filtered.value.filter((row) => !row.unlocked) },
  ].filter((group) => group.rows.length),
)
const entry = computed(() => filtered.value.find((row) => row.code === selected.value))
const canMerge = computed(() => {
  const row = entry.value
  return (
    row?.unlocked &&
    (props.coins == null || props.coins >= row.coins) &&
    (!props.inventory || row.materials.every((mat) => (props.inventory[mat.item] || 0) >= mat.qty)) &&
    row.inputs.every((code, index) => candidates(code, index).some((gear) => gear.id === inputs.value[index]))
  )
})
const gearName = (code) => pickName(props.gearMap?.[code], locale.value) || code
function sourceLabel(code) {
  const key = 'games.homestead.remake.sources.' + (code?.startsWith('REWARD:') ? 'REWARD' : code)
  return te(key) ? t(key) : code
}
function candidates(code, index) {
  return props.gear.filter(
    (row) =>
      row.code === code &&
      row.craftSpec &&
      row.id !== inputs.value[1 - index] &&
      !row.locked &&
      !row.wornSlot &&
      !row.pending &&
      !row.reservedForMerge &&
      !row.inSavedLoadout &&
      !row.affixText,
  )
}
async function submit(queued) {
  if (canMerge.value && (await props.merge(entry.value.code, ...inputs.value, queued))) inputs.value = [null, null]
}
watch(
  [() => props.snapshotTime, refresh],
  async (_, __, onCleanup) => {
    let active = true
    onCleanup(() => {
      active = false
    })
    try {
      const data = await homesteadApi.blueprints()
      if (active) {
        records.value = data.blueprints || []
        if (!loaded.value && props.initialBlueprint) {
          const target = records.value.find((row) => row.code === props.initialBlueprint)
          if (target) {
            kind.value = target.type === 'MERGE' ? 'merge' : 'craft'
            selected.value = target.code
          }
        }
        loaded.value = true
        error.value = false
      }
    } catch {
      if (active) error.value = true
    }
  },
  { immediate: true },
)
watch(
  filtered,
  (rows) => {
    if (!rows.some((row) => row.code === selected.value)) selected.value = rows[0]?.code || ''
  },
  { immediate: true },
)
watch(selected, () => {
  inputs.value = [null, null]
})
</script>
