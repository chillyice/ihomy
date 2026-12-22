<template>
  <div ref="pane" class="hs-chain">
    <PageHead :art="yardPageArt.CHAIN" :title="$t('games.homestead.tabChain')" :desc="$t('games.homestead.pageDesc.CHAIN')">
      <span v-if="view" class="hs-page-chip">{{ $t('games.homestead.chain.numbers', { name: itemName(view.code) }) }}</span>
      <button v-if="view" type="button" class="hs-mini" @click="center('')">{{ $t('games.homestead.chain.switch') }}</button>
    </PageHead>

    <div v-if="!view" class="hs-chain-bar">
      <input
        v-model="keyword"
        class="hs-chain-search"
        type="search"
        :placeholder="$t('games.homestead.chain.search')"
        :aria-label="$t('games.homestead.chain.search')"
      />
      <button
        type="button"
        class="hs-filter-chip"
        :class="{ 'is-on': ownedOnly }"
        :aria-pressed="ownedOnly"
        @click="ownedOnly = !ownedOnly"
      >
        {{ $t('games.homestead.chain.ownedOnly') }}
      </button>
      <div class="hs-chain-cats">
        <button
          v-for="tab in tabs"
          :key="tab"
          type="button"
          class="hs-filter-chip"
          :class="{ 'is-on': tab === category }"
          :aria-pressed="tab === category"
          @click="category = tab"
        >
          {{ tabLabel(tab) }}
        </button>
      </div>
    </div>

    <!-- 还没选物品:先按图鉴瓦片挑一件 -->
    <div v-if="!view" class="hs-chain-picker">
      <p class="hs-chain-picker-hint">{{ $t('games.homestead.chain.pick') }}</p>
      <ItemTiles :rows="pickerRows" :selected="focus" :label="$t('games.homestead.chain.title')" @select="pick" />
      <p v-if="!pickerRows.length" class="hs-empty">{{ $t('games.homestead.chain.empty') }}</p>
      <p v-else-if="moreCount" class="hs-chain-more">{{ $t('games.homestead.chain.more', { n: moreCount }) }}</p>
    </div>

    <template v-else>
      <ChainDiagram :key="view.code" :groups="groups">
        <section class="hs-chain-self" :data-hs-item="view.code" aria-live="polite">
          <span class="hs-chain-self-art" aria-hidden="true">
            <GearIcon v-if="isTieredTool(view.code) || gearArtwork(view.code)" :code="view.code" />
            <MaterialIcon v-else-if="itemArt(view.code)" :code="view.code" />
            <span v-else class="hs-chain-glyph">{{ glyph(view.code) }}</span>
          </span>
          <h3 class="hs-chain-self-name">{{ itemName(view.code) }}</h3>
          <p v-if="material" class="hs-chain-line">{{ $t('games.homestead.remake.lines.' + material.line) }}</p>
          <div class="hs-chain-self-meta">
            <span v-if="view.tier" class="hs-chain-tier" :style="tierStyle">T{{ view.tier }}</span>
            <span>{{ $t('games.homestead.category.' + (view.item?.category || 'MATERIAL')) }}</span>
          </div>
          <dl v-if="ownedQty || sellPrice" class="hs-chain-self-facts">
            <div v-if="ownedQty">
              <dt>{{ $t('games.homestead.chain.ownedLabel') }}</dt>
              <dd>{{ ownedQty }}</dd>
            </div>
            <div v-if="sellPrice">
              <dt>{{ $t('games.homestead.guide.price') }}</dt>
              <dd>{{ $t('games.homestead.guide.priceValue', { n: sellPrice }) }}</dd>
            </div>
          </dl>
          <div class="hs-chain-actions">
            <button type="button" class="hs-mini" @click="$emit('inspect', view.code)">
              {{ $t('games.homestead.chain.detail') }}
            </button>
            <button v-if="workProcess" type="button" class="hs-mini" @click="jumpSkill(workProcess.skill, workProcess.code)">
              {{ $t('games.homestead.chain.work') }}
            </button>
          </div>
        </section>

        <template #group="{ group, side, limit }">
          <ChainGroup :group="group" :label="kindLabel(group.kind, side)" :limit="limit" :describe="describe">
            <div v-for="block in group.recipes" :key="block.process.code" class="hs-chain-recipe">
              <button type="button" class="hs-chain-step" @click="jumpSkill(block.process.skill, block.process.code)">
                <ReferenceIcon :code="block.process.skill" :size="20" />
                <b>{{ recipeName(block.process) }} ↗</b>
                <small>{{ $t('games.homestead.chain.' + (side === 'up' ? 'perRun' : 'consumes'), { n: block.related }) }}</small>
              </button>
              <div v-for="(row, i) in block.rows" :key="i" :style="{ '--depth': Math.min(row.depth, 5) }" class="hs-chain-row">
                <button
                  v-if="row.type === 'recipe'"
                  type="button"
                  class="hs-chain-step"
                  @click="jumpSkill(row.process.skill, row.process.code)"
                >
                  <ReferenceIcon :code="row.process.skill" :size="18" />
                  <span>{{ recipeName(row.process) }} ↗</span>
                  <small>{{ $t('games.homestead.chain.' + (side === 'up' ? 'perRun' : 'consumes'), { n: row.produceQty }) }}</small>
                </button>
                <button v-else type="button" class="hs-chain-step" :data-hs-item="row.code" @click="center(row.code)">
                  <ReferenceIcon :code="row.code" :size="20" />
                  <span>{{ itemName(row.code) }} ×{{ fmtQty(row.qty) }}</span>
                  <small v-if="row.cycle">{{ $t('games.homestead.chain.cycle') }}</small>
                  <small v-else-if="row.alt > 1">{{ $t('games.homestead.chain.alt', { n: row.alt }) }}</small>
                  <small v-else-if="row.raw && side === 'up'">{{ $t('games.homestead.chain.raw') }}</small>
                </button>
              </div>
            </div>
            <p v-if="view.truncated" class="hs-chain-warn">{{ $t('games.homestead.chain.truncated') }}</p>
          </ChainGroup>
        </template>
      </ChainDiagram>

      <section v-if="view.up.blocks.some((block) => block.process.inputs.length)" class="hs-chain-bom">
        <h3 class="hs-chain-bom-title">
          {{ $t('games.homestead.chain.base') }}
          <em v-if="view.base.length">{{ $t('games.homestead.chain.baseKinds', { n: view.base.length }) }}</em>
        </h3>
        <p class="hs-chain-bom-hint">{{ $t('games.homestead.chain.baseHint') }}</p>
        <div v-if="view.base.length" class="hs-chain-actions">
          <button v-for="row in view.base" :key="row.code" type="button" class="hs-mini" :data-hs-item="row.code" @click="center(row.code)">
            <ReferenceIcon :code="row.code" :size="18" />{{ itemName(row.code) }} ×{{ fmtQty(row.qty) }}
          </button>
        </div>
        <p v-else class="hs-empty">{{ $t('games.homestead.chain.baseEmpty') }}</p>
      </section>
    </template>
  </div>
</template>
<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import ChainDiagram from './ChainDiagram.vue'
import ChainGroup from './ChainGroup.vue'
import PageHead from './PageHead.vue'
import ReferenceIcon from './ReferenceIcon.vue'
import { yardPageArt } from './yardPageArt'
import { useI18n } from 'vue-i18n'
import { pickName } from '@/utils/games/homestead.js'
import { CODEX_ITEM_CATEGORIES, filterCodex } from '@/utils/games/homesteadCodex.js'
import { guideTarget } from '@/utils/games/homesteadItems.js'
import { chainGroups, chainIndex, chainView, roundQty } from '@/utils/games/homesteadChain.js'
import ItemTiles from './ItemTiles.vue'
import GearIcon from './GearIcon.vue'
import { isTieredTool } from './ToolArt'
import MaterialIcon from './MaterialIcon.vue'
import { gearArtwork } from './gearArt'
import { itemArt } from './productionArt'

const props = defineProps({
  content: { type: Object, default: null },
  entries: { type: Array, default: () => [] },
  focus: { type: String, default: '' },
})
const emit = defineEmits(['inspect', 'jump', 'craft-gear', 'update:focus'])
const { t, locale } = useI18n()

const PICK_LIMIT = 120
const tabs = ['ALL', ...CODEX_ITEM_CATEGORIES]
const GLYPHS = {
  MATERIAL: '🌿',
  RARE: '✨',
  PRODUCT: '📦',
  FOOD: '🥣',
  DRINK: '🍶',
  SUPPLY: '🎒',
  BOOSTER: '🧪',
  REPAIR: '🪨',
  BOOK: '📖',
}

const keyword = ref('')
const category = ref('ALL')
const ownedOnly = ref(false)
const selected = ref('')
const pane = ref(null)
const material = computed(() => props.content?.production?.materials?.find((row) => row.item === selected.value))
const crafts = computed(() => {
  const raw = material.value
  if (!raw || raw.line === 'MAIN') return []
  const tools = (props.content?.tools || []).map((row) => ({ ...row, isTool: true }))
  return [...(props.content?.equipment || []), ...tools].filter(
    (row) => row.materialTier >= raw.tier && Object.values(row.craftLines || {}).some((lines) => lines.includes(raw.line)),
  )
})
watch(
  () => props.focus,
  (code) => {
    selected.value = code || ''
  },
  { immediate: true },
)

const index = computed(() => (props.content ? chainIndex(props.content) : null))
const view = computed(() => (index.value && selected.value ? chainView(index.value, selected.value) : null))
const ownedByCode = computed(() => Object.fromEntries((props.entries || []).map((entry) => [entry.code, entry.qty || 0])))
const skillMap = computed(() => Object.fromEntries((props.content?.skills || []).map((def) => [def.code, def])))

const itemName = (code) => pickName(index.value?.items.get(code), locale.value) || code
const skillName = (code) => pickName(skillMap.value[code], locale.value)
const fmtQty = (qty) => String(roundQty(qty))
const glyph = (code) => GLYPHS[index.value?.items.get(code)?.category] || '❔'
const ownedQty = computed(() => ownedByCode.value[selected.value] || 0)
const tierStyle = computed(() => {
  const tier = view.value?.tier
  if (!tier) return {}
  return { color: 'var(--tier-' + tier + ')', borderColor: 'var(--tier-' + tier + ')' }
})
const sellPrice = computed(() => Number(view.value?.item?.sellPrice) || 0)
/** 「去工作」:优先落到产出它的那门手艺 */
const workProcess = computed(() => view.value?.up.blocks.find((block) => block.process.skill)?.process)

/** 挑物瓦片:图鉴条目里只取物品,按分类/关键词/持有筛 */
const pickerRows = computed(() => {
  const items = (props.entries || []).filter((entry) => entry.kind === 'ITEM')
  const filtered = filterCodex(items, category.value, keyword.value).filter((entry) => !ownedOnly.value || entry.owned)
  return filtered.slice(0, PICK_LIMIT).map((entry) => ({
    key: entry.code,
    code: entry.code,
    name: entry.name,
    tier: entry.tier,
    badge: entry.qty > 0 ? String(entry.qty) : null,
    muted: !entry.owned,
  }))
})
const moreCount = computed(() => {
  const items = (props.entries || []).filter((entry) => entry.kind === 'ITEM')
  const total = filterCodex(items, category.value, keyword.value).filter((entry) => !ownedOnly.value || entry.owned).length
  return Math.max(0, total - PICK_LIMIT)
})

function tabLabel(tab) {
  return tab === 'ALL' ? t('games.homestead.chain.all') : t('games.homestead.category.' + tab)
}
function pick(row) {
  center(row.code)
}
function center(code) {
  selected.value = code || ''
  emit('update:focus', selected.value)
  nextTick(() => pane.value?.closest('.hs-main')?.scrollTo({ top: 0 }))
}
function jumpSkill(code, action) {
  if (!code) return
  emit('jump', { type: 'skill', code, action })
}

const groups = computed(() => ({
  up: chainGroups(view.value, 'up', skillMap.value),
  down: chainGroups(view.value, 'down', skillMap.value, crafts.value),
}))

function kindLabel(kind, side) {
  if (kind === 'discovery') return t('games.homestead.remake.discoveries')
  const key = kind === 'region' ? (side === 'up' ? 'regionUp' : 'regionDown') : kind === 'ascendQuality' ? 'ascend' : kind
  return t('games.homestead.chain.kind.' + key)
}

function recipeName(process) {
  return [skillName(process.skill), pickName(process, locale.value), process.level ? t('games.homestead.level', { n: process.level }) : '']
    .filter(Boolean)
    .join(' · ')
}

const kindIcons = {
  building: 'YARD',
  region: 'EXPLORE',
  shop: 'SHOP',
  research: 'SKILLS',
  enhance: 'ENHANCE',
  ascendQuality: 'GEAR',
  dismantle: 'SALVAGE',
  consume: 'BAG',
  sell: 'TRADE',
  dungeon: 'DUNGEON',
}

function describe(link) {
  const { kind, def, process, offer } = link
  if (kind === 'item') {
    const name = itemName(link.code)
    const quote =
      offer &&
      t(offer.legacy ? 'games.homestead.remake.reclaimQuote' : 'games.homestead.remake.swapQuote', {
        source: offer.sourceQty,
        target: offer.targetQty,
        coins: offer.coins,
      })
    return {
      code: link.code,
      item: link.code,
      glyph: glyph(link.code),
      name,
      title: [name, link.qty && '×' + link.qty, process && recipeName(process), quote].filter(Boolean).join(' · '),
      note: link.qty ? '×' + link.qty : '',
      click: () => center(link.code),
    }
  }
  if (kind === 'process') {
    const max = process.outputs.find((row) => row.item === selected.value)?.qtyMax
    const n = max > link.related ? link.related + '–' + max : link.related
    const note = t('games.homestead.chain.perRun', { n })
    return {
      code: process.code,
      skill: process.skill,
      glyph: skillMap.value[process.skill]?.icon || '⚒️',
      name: pickName(process, locale.value),
      note,
      title: recipeName(process) + ' · ' + note,
      click: () => jumpSkill(process.skill, process.code),
    }
  }
  if (kind === 'compatible') {
    const slots = Object.entries(def.craftLines)
      .filter(([, lines]) => lines.includes(material.value.line))
      .map(([slot]) => t('games.homestead.remake.' + slot))
    const name = pickName(def, locale.value)
    const note = def.isTool ? t('games.homestead.remake.toolMaterialFrom', { n: material.value.tier }) : 'T' + def.materialTier
    return {
      name,
      code: def.code,
      skill: def.craftSkill,
      note,
      glyph: '⚒️',
      title: [name, note, ...slots, skillName(def.craftSkill)].join(' · '),
      click: () => emit('craft-gear', { workshop: def.craftSkill, output: def.code }),
    }
  }
  const target = guideTarget(link)
  const detail = linkDetail(link)
  const skill = link.skill || def?.skill || def?.serviceSkill || def?.craftSkill || kindIcons[kind]
  return {
    code: ['find', 'findUse', 'consume', 'sell', 'region'].includes(kind) ? kindIcons[kind] || skill : def?.code,
    skill,
    monster: def?.monster,
    glyph: '📦',
    name: ['tool', 'building', 'craft'].includes(kind) ? pickName(def, locale.value) : detail,
    badge: ['tool', 'building'].includes(kind) ? 'T' + link.level : '',
    title: detail,
    click: target ? () => emit('jump', target) : null,
  }
}

/** 一次材料/工序里某件物品的数量 */
function materialsQty(materials, code) {
  const row = (materials || []).find((one) => one.item === code)
  return row ? Number(row.qty) || 0 : 0
}

function linkDetail(link) {
  const def = link.def || {}
  const level = Number(link.level) || 0
  switch (link.kind) {
    case 'discovery':
    case 'rare':
      return [skillName(def.skill), pickName(def, locale.value), level ? t('games.homestead.level', { n: level }) : '']
        .filter(Boolean)
        .join(' · ')
    case 'dungeon':
    case 'region':
    case 'shop':
    case 'dismantle':
      return pickName(def, locale.value)
    case 'essence':
      return [skillName(link.skill), t('games.homestead.chain.essenceCount', { n: link.actions.length })].filter(Boolean).join(' · ')
    case 'find':
    case 'findUse':
      return skillName(def.serviceSkill)
    case 'craft': {
      const materials = [...(def.craft?.materials || []), ...(def.alternate?.materials || [])]
      return t('games.homestead.chain.gearNeed', { name: pickName(def, locale.value), n: fmtQty(materialsQty(materials, selected.value)) })
    }
    case 'tool':
    case 'building': {
      const step = (def.steps || [])[level - 1] || {}
      return t('games.homestead.chain.stepNeed', {
        name: pickName(def, locale.value),
        n: level,
        qty: fmtQty(materialsQty([...(step.materials || []), ...(step.alternate?.materials || [])], selected.value)),
      })
    }
    case 'research':
      return t('games.homestead.chain.researchNeed', { n: level })
    case 'ascendQuality': {
      const tiers = (link.tiers || []).map((tier) => 'T' + tier).join(' ')
      return t('games.homestead.chain.ascendNeed', { quality: pickName(def, locale.value), tiers })
    }
    case 'enhance':
      return t('games.homestead.chain.enhanceNeed', { n: level })
    case 'consume':
      return t('games.homestead.chain.consumeUse')
    case 'sell':
      return t('games.homestead.guide.priceValue', { n: Number(def.sellPrice) || 0 })
    default:
      return pickName(def, locale.value)
  }
}
</script>
<style scoped>
.hs-chain {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--gs-gap, 12px);
  container-type: inline-size;
  flex: none;
  min-width: 0;
}
.hs-chain-bar {
  display: grid;
  grid-template-columns: minmax(160px, 320px) auto minmax(0, 1fr);
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}
.hs-chain-search {
  width: 100%;
  padding: 7px 10px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  background: var(--color-card);
  color: var(--color-text);
  font: inherit;
}
.hs-chain-search:focus {
  outline: none;
  border-color: var(--gs-accent);
}
.hs-chain-cats {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  justify-content: flex-end;
}
.hs-chain-picker-hint {
  margin: 0 0 10px;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.hs-chain-more {
  margin: 8px 0 0;
  font-size: 12px;
  color: var(--color-text-tertiary);
}
.hs-chain-warn {
  font-size: 12px;
  color: var(--hs-rare-ink);
}
.hs-chain-recipe {
  padding: 6px 0;
  overflow-wrap: anywhere;
}
.hs-chain-row {
  --depth: 0;
  margin-inline-start: calc(var(--depth) * min(10px, 1cqi));
  border-inline-start: 1px solid var(--hs-line);
}
.hs-chain-step {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 3px;
  width: 100%;
  border: 0;
  background: none;
  color: var(--color-text);
  padding: 4px;
  text-align: start;
  font: inherit;
  font-size: 12px;
  cursor: pointer;
}
.hs-chain-step:hover,
.hs-chain-step:focus-visible {
  background: var(--color-card-2);
}
.hs-chain-step small {
  color: var(--color-text-secondary);
}
.hs-chain-self {
  display: grid;
  justify-items: center;
  gap: 8px;
  padding: 18px 12px;
  border: 2px solid var(--color-brand);
  border-radius: 16px;
  background: var(--hs-paper);
  box-shadow: var(--hs-lift);
  text-align: center;
  overflow-wrap: anywhere;
}
.hs-chain-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 5px;
}
.hs-chain-glyph {
  font-size: 40px;
  line-height: 1;
}
.hs-chain-self-art {
  display: grid;
  place-items: center;
  width: min(94px, 100%);
  aspect-ratio: 1;
  background: var(--hs-tone);
  border-radius: 50%;
  --hs-material-size: clamp(48px, 8cqi, 72px);
}
.hs-chain-self-name {
  margin: 0;
  font-size: 18px;
  font-weight: 800;
  line-height: 1.2;
  color: var(--color-text);
}
.hs-chain-line {
  margin: 0;
  font-size: 11px;
  color: var(--color-text-tertiary);
}
.hs-chain-self-meta {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 6px;
  font-size: 11px;
  color: var(--color-text-secondary);
}
.hs-chain-tier {
  padding: 0 6px;
  border: 1px solid currentcolor;
  border-radius: 999px;
  font-weight: 700;
}
.hs-chain-self-facts {
  display: grid;
  gap: 2px;
  margin: 0;
  width: 100%;
  font-size: 11px;
}
.hs-chain-self-facts > div {
  display: flex;
  justify-content: space-between;
  gap: 10px;
}
.hs-chain-self-facts dt {
  color: var(--color-text-secondary);
}
.hs-chain-self-facts dd {
  margin: 0;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}
.hs-chain-bom {
  margin-top: 14px;
  padding: 10px 12px;
  border: 1px solid var(--hs-line, var(--color-border));
  border-radius: 10px;
  background: var(--hs-grain, none), var(--color-card);
}
.hs-chain-bom-title {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin: 0 0 4px;
  font-size: 13px;
  font-weight: 800;
}
.hs-chain-bom-title em {
  font-size: 11px;
  font-style: normal;
  font-weight: 600;
  color: var(--color-text-tertiary);
}
.hs-chain-bom-hint {
  margin: 0 0 6px;
  font-size: 11px;
  color: var(--color-text-secondary);
}
@container (max-width: 900px) {
  .hs-chain-bar {
    grid-template-columns: minmax(0, 1fr);
  }
  .hs-chain-cats {
    justify-content: flex-start;
  }
}
@container (max-width: 620px) {
  .hs-chain .hs-page-chip {
    display: none;
  }
  .hs-chain-self {
    padding: 10px 4px;
    gap: 6px;
    border-radius: 12px;
  }
  .hs-chain-self-name {
    font-size: 14px;
  }
  .hs-chain-self-facts > div {
    flex-direction: column;
    gap: 1px;
  }
  .hs-chain-actions .hs-mini {
    white-space: normal;
    min-width: 0;
    padding-inline: 5px;
  }
}
</style>
