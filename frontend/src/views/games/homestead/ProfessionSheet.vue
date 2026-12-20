<template>
  <div class="prof-sheet">
    <button type="button" class="hs-filter-chip prof-trigger" @click="showSheet()">
      <strong
        >{{ $t('games.homestead.professions.title')
        }}<template v-if="focusProfession && current"> · {{ $t('games.homestead.professions.' + current.code) }}</template></strong
      >
      <span>{{ $t('games.homestead.professions.combatLevel', { n: professions.combatLevel }) }}</span>
    </button>
    <ActionDialog v-model="open" :title="$t('games.homestead.professions.combatLevel', { n: professions.combatLevel })">
      <nav class="action-tabs" :aria-label="$t('games.homestead.professions.title')">
        <button v-for="key in views" :key="key" type="button" :aria-pressed="view === key" @click="selectView(key)">
          {{ $t('games.homestead.professions.' + key) }}
        </button>
      </nav>
      <template v-if="view === 'title' && current">
        <label class="prof-picker">
          <span>{{ $t('games.homestead.professions.title') }}</span>
          <PlaceArt :code="current.code" :size="24" />
          <select :value="current.code" @change="chosen = $event.target.value">
            <option v-for="row in professions.rows" :key="row.code" :value="row.code">
              {{ $t('games.homestead.professions.' + row.code) }}
            </option>
          </select>
        </label>
        <div class="prof-progress">
          <b>{{ $t('games.homestead.level', { n: current.level }) }}</b>
          <span v-if="current.nextXp != null">{{
            current.nextXp > 0
              ? $t('games.homestead.professions.progress', { xp: current.xp, next: current.nextXp })
              : $t('games.homestead.professions.mastered')
          }}</span>
        </div>
        <p class="prof-description">{{ $t('games.homestead.professions.desc.' + current.code) }}</p>
      </template>
      <template v-else-if="view !== 'title'">
        <dl class="prof-stats">
          <div v-for="row in stats.slice((page - 1) * pageSize, page * pageSize)" :key="row.code">
            <dt><StatIcon :code="statCodes[row.code] || row.code" /> {{ row.label }}</dt>
            <dd>{{ row.value }}</dd>
          </div>
        </dl>
        <el-pagination
          v-if="stats.length > pageSize"
          v-model:current-page="page"
          :page-size="pageSize"
          :total="stats.length"
          size="small"
          layout="prev, slot, next"
          class="prof-pages"
        >
          <span>{{ page }} / {{ Math.ceil(stats.length / pageSize) }}</span>
        </el-pagination>
      </template>
    </ActionDialog>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import ActionDialog from './ActionDialog.vue'
import PlaceArt from './PlaceArt.vue'
import StatIcon from './StatIcon.vue'

const props = defineProps({ professions: Object, focusProfession: String })
const { t } = useI18n()
const open = ref(false)
const view = ref('title')
const traits = computed(() => props.professions.combatStats || props.professions.traits)
const views = computed(() => (traits.value ? ['title', 'group', 'traits'] : ['title', 'group']))
const chosen = ref('')
watch(
  () => props.focusProfession,
  (code) => {
    chosen.value = code || ''
  },
  { immediate: true },
)
const current = computed(() => props.professions.rows.find((row) => row.code === chosen.value) || props.professions.rows[0])
const page = ref(1)
const pageSize = 4
function selectView(key) {
  view.value = key
  page.value = 1
}
function showSheet() {
  selectView('title')
  open.value = true
}
const statCodes = {
  maxHp: 'HP',
  maxMp: 'MP',
  hitBp: 'ACCURACY',
  critBp: 'CRIT',
  damage: 'ATK',
  lifeStealBp: 'LIFESTEAL',
  blockBp: 'BLOCK',
  pierceBp: 'PIERCE',
  mpRegenTenths: 'MP_REGEN',
  hitBonusBp: 'ACCURACY',
  reflectBp: 'REFLECT',
}
const derivedKeys = ['maxHp', 'maxMp', 'armor', 'elementResist', 'hitBp', 'intervalMs', 'critBp', 'damage']
const secondary = [
  ['lifeStealBp', 'LIFESTEAL'],
  ['blockBp', 'block'],
  ['controlResistBp', 'resist'],
  ['pierceBp', 'PIERCE'],
  ['hasteBp', 'haste'],
  ['mpRegenTenths', 'regen'],
  ['hitBonusBp', 'HIT'],
  ['critBp', 'CRIT'],
  ['evadeBp', 'EVADE'],
  ['reflectBp', 'REFLECT'],
]
function secondaryValue(key) {
  const value = Number(traits.value[key]) || 0
  if (key === 'mpRegenTenths') return t('games.homestead.combatTime.perSecond', { n: value / 10 })
  const raw = props.professions.weaponTraits?.[key === 'hitBonusBp' ? 'hitBp' : key] || 0
  return raw ? t('games.homestead.combatTime.fromWeapon', { total: value / 100, weapon: raw / 100 }) : value / 100 + '%'
}
function displayStat(key) {
  const value = props.professions.derived?.[key]
  if (value == null) return '—'
  if (key === 'intervalMs') return t('games.homestead.professions.seconds', { n: Number((value / 1000).toFixed(3)) })
  if (key === 'hitBp' || key === 'critBp') return value / 100 + '%'
  return value
}

const stats = computed(() =>
  view.value === 'traits'
    ? secondary
        .filter(([key]) => traits.value[key] != null)
        .map(([code, label]) => ({ code, label: t('games.homestead.combatTime.' + label), value: secondaryValue(code) }))
    : derivedKeys.map((code) => ({ code, label: t('games.homestead.professions.stats.' + code), value: displayStat(code) })),
)
</script>

<style scoped>
.prof-trigger,
.prof-picker,
.prof-progress {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}
.prof-trigger span,
.prof-description,
.prof-progress span,
.prof-stats dt {
  color: var(--color-text-secondary);
}
.prof-picker {
  margin: 12px 0;
}
.prof-picker select {
  min-width: 0;
  flex: 1;
  padding: 5px 8px;
  border: 1px solid var(--hs-line);
  border-radius: 7px;
  background: var(--color-card);
  color: var(--color-text);
  font: inherit;
}
.prof-description {
  margin: 8px 0 0;
  font-size: 13px;
}
.prof-stats {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px 12px;
  margin: 10px 0;
}
.prof-stats dt {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
}
.prof-stats dd {
  margin: 1px 0 0;
  font-weight: 650;
  font-variant-numeric: tabular-nums;
}
.prof-pages {
  justify-content: center;
  gap: 8px;
  font-variant-numeric: tabular-nums;
}
</style>
