<template>
  <section ref="book" class="hs-inspector book">
    <header class="book-head">
      <h3 class="hs-sub">{{ $t('games.homestead.remake.blueprints') }}</h3>
      <div class="book-filters">
        <select v-model="use" :aria-label="$t('games.homestead.remake.gearUse')">
          <option v-for="value in ['ALL', 'LIFE', 'COMBAT', 'BOTH']" :key="value" :value="value">
            {{ $t('games.homestead.remake.gearUses.' + value) }}
          </option>
        </select>
        <select v-model="kind" :aria-label="$t('games.homestead.remake.recipeType')">
          <option value="craft">{{ $t('games.homestead.remake.manufacture') }}</option>
          <option value="merge">{{ $t('games.homestead.remake.merge') }}</option>
        </select>
        <input
          v-model="keyword"
          class="book-search"
          type="search"
          :aria-label="$t('games.homestead.remake.findBlueprint')"
          :placeholder="$t('games.homestead.remake.findBlueprint')"
        />
      </div>
    </header>
    <p v-if="error" role="alert">
      {{ $t('games.homestead.loadFailed') }}
      <button class="hs-mini" type="button" @click="refresh++">{{ $t('games.homestead.retry') }}</button>
    </p>
    <p v-else-if="!loaded" role="status">{{ $t('common.loading') }}</p>
    <template v-else>
      <p v-if="!filtered.length" class="hs-empty">{{ $t('games.homestead.compareGear.empty') }}</p>
      <template v-else>
        <section v-for="group in groups" :key="group.label" class="book-group">
          <h4 class="hs-sub book-group-title">
            {{ $t('games.homestead.remake.' + group.label) }}
            <em>{{ group.rows.length }}</em>
          </h4>
          <ItemTiles
            :rows="group.rows.slice(0, limit(group)).map(toTile)"
            :selected="selected"
            :label="$t('games.homestead.remake.' + group.label)"
            @select="pickTile"
          >
            <template #marker="{ row }">
              <span v-if="!row.unlocked" class="book-lock" aria-hidden="true">🔒</span>
            </template>
          </ItemTiles>
          <div v-if="group.rows.length > step" class="book-more">
            <button
              v-if="limit(group) < group.rows.length"
              type="button"
              class="hs-mini"
              @click="limits[group.label] = limit(group) + step"
            >
              {{ $t('games.homestead.codex.more', { n: Math.min(group.rows.length - limit(group), step) }) }}
            </button>
            <button v-if="limit(group) > step" type="button" class="hs-mini" @click="limits[group.label] = step">
              {{ $t('games.homestead.codex.less') }}
            </button>
          </div>
        </section>
        <div v-if="entry" ref="entryCard" class="book-entry" :class="kind === 'merge' ? 'is-merge' : 'is-single'">
          <div class="book-info">
            <div class="book-name" :data-hs-item="entry.output">
              <GearIcon :code="entry.output" fallback="⚒" />
              <div>
                <strong>{{ gearName(entry.output) }}</strong>
                <p :class="{ 'hs-short': recipe && !recipe.levelOk }">
                  {{ skillName(entry.workshop) }} · {{ $t('games.homestead.workCard.level', { n: entry.level }) }}
                </p>
              </div>
              <b :class="{ learned: entry.unlocked }">{{
                $t('games.homestead.remake.' + (entry.unlocked ? 'learned' : 'undiscovered'))
              }}</b>
            </div>
            <div class="book-details">
              <p v-if="recipe?.gate" class="hs-short">{{ recipe.gate }}</p>
              <p v-if="recipe?.effectText || recipe?.attrsText" class="book-attributes">
                {{ recipe.effectText }}<template v-if="recipe.effectText && recipe.attrsText"> · </template>
                <GearStatLine v-if="recipe.attrsText" :stats="recipe.stats" :fallback="recipe.attrsText" />
              </p>
              <p class="book-source">
                {{ sourceLabel(entry) }}
                <template v-if="!entry.unlocked && entry.chancePpm">
                  · {{ $t('games.homestead.remake.poolChance', { n: entry.chancePpm / 10000 }) }}</template
                >
              </p>
            </div>
            <div class="book-actions">
              <button
                v-for="target in patternRoutes(entry, content)"
                :key="target.focus || target.label"
                type="button"
                class="hs-mini"
                @click="$emit('locate', target, origin())"
              >
                {{
                  target.region
                    ? pickName(target.region, locale)
                    : target.box
                      ? pickName(target.box, locale)
                      : $t('games.homestead.' + target.label)
                }}
                <template v-if="target.box">
                  · {{ target.box.patternPpm / 10000 }}%<template v-if="target.box.gearRolls > 1">
                    ×{{ target.box.gearRolls }}</template
                  ></template
                >
                ↗
              </button>
              <p v-if="entry.progress != null && !entry.unlocked">
                {{
                  entry.progress >= entry.threshold
                    ? $t('games.homestead.remake.retry')
                    : $t('games.homestead.remake.tracked', { n: entry.progress, max: entry.threshold })
                }}
              </p>
              <button v-if="kind !== 'merge' && entry.unlocked" type="button" class="hs-card-go" @click="$emit('craft', entry, origin())">
                {{ $t('games.homestead.gear.craft') }}
              </button>
            </div>
          </div>
          <template v-if="kind === 'merge'">
            <div class="book-gear">
              <div v-for="(code, index) in entry.inputs" :key="index" class="book-part">
                <button
                  type="button"
                  class="hs-mini"
                  :aria-label="$t('games.homestead.remake.partRecipe', { name: gearName(code) })"
                  :data-hs-item="code"
                  @click="inspect(code)"
                >
                  <GearIcon :code="code" /> {{ gearName(code) }} ↗
                </button>
                <select
                  v-model="inputs[index]"
                  :aria-label="gearName(code)"
                  :disabled="!entry.unlocked || busy || !available[index]?.length"
                >
                  <option :value="null">
                    {{ available[index]?.length ? $t('games.homestead.remake.chooseGear') : partReason(code) }}
                  </option>
                  <option v-for="row in available[index]" :key="row.id" :value="row.id">
                    {{ [row.qualityText, row.auxName, row.enhance > 0 && '+' + row.enhance, '#' + row.id].filter(Boolean).join(' · ') }}
                  </option>
                </select>
              </div>
            </div>
            <div class="book-cost">
              <CraftCosts
                :coins="entry.coins"
                :wallet="coins"
                :inventory="inventory"
                :materials="entry.materials"
                :item-name="itemName"
                @inspect="inspect"
              />
              <p v-if="entry.unlocked" class="inherit">{{ $t('games.homestead.remake.mergeInheritance') }}</p>
              <div v-if="entry.unlocked" class="hs-recipe-line">
                <button type="button" class="hs-card-go" :disabled="busy || !canMerge" @click="submit(false)">
                  {{ $t('games.homestead.remake.merge') }}
                </button>
                <button
                  v-if="queueFull != null"
                  type="button"
                  class="hs-mini"
                  :disabled="busy || queueFull || !canMerge"
                  @click="submit(true)"
                >
                  {{ $t('games.homestead.queue.add') }}
                </button>
              </div>
            </div>
          </template>
        </div>
      </template>
    </template>
  </section>
</template>
<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { patternRoutes } from '@/utils/games/homesteadItems'
import { useI18n } from 'vue-i18n'
import { homesteadApi } from '@/api'
import { pickName } from '@/utils/games/homestead'
import { matchesGearUse } from '@/utils/games/homesteadComparison'
import { gearTier } from '@/utils/games/homesteadTier.js'
import CraftCosts from './CraftCosts.vue'
import GearIcon from './GearIcon.vue'
import GearStatLine from './GearStatLine.vue'
import ItemTiles from './ItemTiles.vue'
const props = defineProps({
  gear: { type: Array, default: () => [] },
  gearMap: Object,
  content: Object,
  recipes: Array,
  busy: Boolean,
  queueFull: { type: Boolean, default: undefined },
  coins: Number,
  inventory: Object,
  skillName: Function,
  itemName: Function,
  merge: Function,
  snapshotTime: Number,
  initialBlueprint: String,
  initialParts: Array,
  initialUse: String,
})
const emit = defineEmits(['craft', 'locate', 'inspect'])
const book = ref(null)
const entryCard = ref(null)
function origin() {
  const pattern = entry.value
  return {
    pane: 'CODEX',
    focus: { code: pattern.code, parts: [...inputs.value], use: use.value },
    name: pickName(pattern, locale.value),
    inputs: pattern.materials || [],
    runs: 1,
  }
}
function inspect(code) {
  emit('inspect', code, origin())
}
const { locale, t, te } = useI18n()
const records = ref([])
const apiGear = ref([])
const loaded = ref(false)
const error = ref(false)
const refresh = ref(0)
const kind = ref('craft')
const use = ref(props.initialUse || 'ALL')
const keyword = ref('')
const selected = ref('')
const inputs = ref([null, null])
const step = 18
const limits = ref({})
function limit(group) {
  const base = limits.value[group.label] || step
  const index = group.rows.findIndex((row) => row.code === selected.value)
  return index >= 0 ? Math.max(base, index + 1) : base
}
watch([keyword, kind, use], () => {
  limits.value = {}
})
const apiGearMap = computed(() =>
  Object.fromEntries(
    apiGear.value.map((row) => [
      row.code,
      {
        ...row,
        nameEn: row.nameEn || row.name_en,
        requireLevel: row.requireLevel ?? row.require_level,
      },
    ]),
  ),
)
const resolveGear = (code) => props.gearMap?.[code] || apiGearMap.value[code]
const SLOT_GLYPHS = {
  HEAD: '👒',
  NECK: '📿',
  SHOULDER: '🛡️',
  BODY: '🥋',
  CLOAK: '🧥',
  WRIST: '📿',
  HANDS: '🧤',
  WAIST: '🪢',
  FEET: '🥾',
  RING: '💍',
  CHARM: '🧿',
  WEAPON: '⚔️',
  OFF_HAND: '🗡️',
  BOX: '📦',
  SKIN: '🧴',
}
const filtered = computed(() => {
  const needle = keyword.value.trim().toLowerCase()
  return records.value.filter((row) => {
    if ((row.type === 'MERGE') !== (kind.value === 'merge')) return false
    const piece = resolveGear(row.output)
    if (!(piece ? matchesGearUse(piece, use.value) : use.value === 'ALL' || row.use === use.value)) return false
    if (!needle) return true
    const name = piece ? pickName(piece, locale.value) : pickName(row, locale.value)
    return [row.code, row.output, name, piece?.name, piece?.nameEn, row.name, row.nameEn].some((value) =>
      String(value || '')
        .toLowerCase()
        .includes(needle),
    )
  })
})
const groups = computed(() =>
  [
    { label: 'learned', rows: filtered.value.filter((row) => row.unlocked) },
    { label: 'undiscovered', rows: filtered.value.filter((row) => !row.unlocked) },
  ].filter((group) => group.rows.length),
)
const entry = computed(() => filtered.value.find((row) => row.code === selected.value))
const recipe = computed(() => kind.value === 'craft' && props.recipes?.find((r) => r.code === entry.value?.output))
const available = computed(() => (entry.value?.inputs || []).map((code, index) => candidates(code, index)))
const canMerge = computed(() => {
  const row = entry.value
  return (
    row?.unlocked &&
    (props.coins == null || props.coins >= row.coins) &&
    (!props.inventory || row.materials.every((mat) => (props.inventory[mat.item] || 0) >= mat.qty)) &&
    row.inputs.every((_, index) => available.value[index].some((gear) => gear.id === inputs.value[index]))
  )
})
const gearName = (code) => pickName(resolveGear(code), locale.value) || code
function toTile(row) {
  const piece = resolveGear(row.output)
  const name = piece ? pickName(piece, locale.value) : pickName(row, locale.value)
  return {
    key: row.code,
    code: row.output,
    name,
    icon: SLOT_GLYPHS[piece?.slot] || '⚒',
    tier: gearTier(piece || { requireLevel: row.level }),
    muted: !row.unlocked,
    dashed: !row.unlocked,
    unlocked: row.unlocked,
    badge: !row.unlocked && row.progress != null ? `${row.progress}/${row.threshold}` : '',
    tileTitle: [name, t('games.homestead.remake.' + (row.unlocked ? 'learned' : 'undiscovered'))].join(' · '),
  }
}
function pickTile(row) {
  selected.value = row.key
  nextTick(() => {
    const card = entryCard.value
    const scroller = book.value?.closest('.hs-main')
    if (card && scroller && card.getBoundingClientRect().top > scroller.getBoundingClientRect().bottom - 80) {
      card.scrollIntoView({ block: 'start' })
    }
  })
}
function sourceLabel(entry) {
  const code = entry.source
  if (code === 'RIVER') {
    const route = props.content?.riverSources?.find((row) => 'RIVER_' + row.code === entry.output)
    return t('games.homestead.tabRiver') + ' · ' + (route ? pickName(route, locale.value) : t('games.homestead.river.voyage'))
  }
  const key = 'games.homestead.remake.sources.' + (code?.startsWith('REWARD:') ? 'REWARD' : code)
  return te(key) ? t(key) : code
}
function partReason(code) {
  const owned = props.gear.filter((row) => row.code === code)
  if (!owned.length) return t('games.homestead.remake.noPiece')
  const reasons = owned.map((row) => {
    if (row.wornSlot) return 'worn'
    if (row.locked) return 'locked'
    if (row.reservedForMerge) return 'reserved'
    if (row.pending) return 'upgrading'
    if (row.inSavedLoadout) return 'savedPiece'
    if (row.affixText) return 'withAffix'
    if (!row.craftSpec) return 'requireCrafted'
    return 'selectedPart'
  })
  return [...new Set(reasons)].map((reason) => t('games.homestead.compareGear.' + reason)).join(' · ')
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
        apiGear.value = data.gear || []
        if (!loaded.value && props.initialBlueprint) {
          const target = records.value.find((row) => row.code === props.initialBlueprint)
          if (target) {
            kind.value = target.type === 'MERGE' ? 'merge' : 'craft'
            selected.value = target.code
            nextTick(() => {
              if (book.value?.getBoundingClientRect().top < 0) book.value.scrollIntoView({ block: 'start' })
            })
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
watch(selected, (code, previous) => {
  inputs.value = !previous && code === props.initialBlueprint && props.initialParts ? [...props.initialParts] : [null, null]
})
</script>
<style scoped>
.hs-inspector.book {
  container-type: inline-size;
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  align-items: start;
  justify-items: stretch;
  gap: 10px;
}
.book-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 12px;
}
.book-head > h3.hs-sub {
  margin: 0;
  margin-inline-end: auto;
}
.book-filters {
  display: grid;
  width: min(100%, 560px);
  grid-template-columns: minmax(105px, 1fr) minmax(95px, 1fr) minmax(128px, 1.5fr);
  gap: 8px;
}
.book select,
.book-search {
  min-width: 0;
  width: 100%;
  height: 32px;
  padding-inline: 8px;
  border-radius: 8px;
  background: var(--color-card);
  color: var(--color-text);
  border: 1px solid var(--hs-line);
  font: inherit;
  text-overflow: ellipsis;
}
.book select:disabled {
  color: var(--color-text-secondary);
  background: var(--hs-tone);
}
.book-group {
  display: grid;
  gap: 6px;
  min-width: 0;
}
.book-group-title {
  display: flex;
  align-items: baseline;
  gap: 6px;
  margin: 2px 0 0;
}
.book-group-title em {
  font-style: normal;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-text-secondary);
}
.book-lock {
  position: absolute;
  inset: 0;
  z-index: 1;
  display: grid;
  place-items: center;
  font-size: 20px;
  opacity: 0.8;
  pointer-events: none;
}
.book-more {
  display: flex;
  gap: 8px;
  justify-content: center;
}
.book-entry {
  width: 100%;
  display: grid;
  align-items: start;
  grid-template-columns: minmax(0, 1fr);
  gap: 16px;
  border-top: 1px solid var(--hs-line);
  padding-block-start: 14px;
}
.book-info,
.book-gear,
.book-cost {
  min-width: 0;
  display: grid;
  gap: 9px;
  line-height: 1.55;
}
.book-info button {
  justify-self: start;
}
.book-name {
  display: flex;
  align-items: center;
  gap: 10px;
}
.book-name .gear-icon {
  display: grid;
  place-items: center;
  width: 44px;
  height: 44px;
  background: var(--hs-tone);
  font-size: 27px;
  border-radius: 12px;
  flex: none;
}
.book-name strong {
  font-size: 16px;
}
.book .book-name p,
.book-source,
.inherit {
  color: var(--color-text-secondary);
  font-size: 12px;
}
.book-name b {
  align-self: flex-start;
  margin-left: auto;
  padding: 3px 7px;
  background: var(--hs-tone);
  color: var(--color-text-secondary);
  border-radius: 7px;
  font-size: 12px;
}
.book-name b.learned,
.book-attributes {
  color: var(--gs-accent);
}
.book-part {
  display: grid;
  grid-template-columns: minmax(104px, 0.87fr) minmax(0, 1.13fr);
  gap: 8px;
  align-items: center;
}
.book-part button {
  display: inline-flex;
  align-items: center;
  justify-content: flex-start;
  gap: 4px;
  min-height: 32px;
}
.book-part .gear-icon {
  font-size: 18px;
}
.book-cost {
  grid-template-columns: minmax(0, 1fr);
}
@container (min-width: 655px) {
  .is-merge {
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
    gap: 12px 26px;
  }
  .book-cost {
    grid-column: 2;
    grid-row: 1/3;
  }
  .is-single .book-info {
    grid-template-columns: minmax(215px, 0.8fr) minmax(0, 1.1fr) auto;
    align-items: center;
    gap: 8px 22px;
  }
}
.book-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}
.book-details {
  display: grid;
  gap: 4px;
}
@container (max-width: 560px) {
  .book-filters {
    width: 100%;
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .book-search {
    grid-column: 1/-1;
  }
}
</style>
