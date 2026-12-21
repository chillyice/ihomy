<template>
  <h2 class="hs-pane-title">
    <span>{{ $t('games.homestead.chain.title') }}</span>
    <em v-if="view">{{ $t('games.homestead.chain.numbers', { name: itemName(view.code) }) }}</em>
  </h2>
  <p class="hs-chain-hint">{{ $t('games.homestead.chain.hint') }}</p>

  <div class="hs-chain-bar">
    <input
      v-model="keyword"
      class="hs-chain-search"
      type="search"
      :placeholder="$t('games.homestead.chain.search')"
      :aria-label="$t('games.homestead.chain.search')"
    />
    <button type="button" class="hs-filter-chip" :class="{ 'is-on': ownedOnly }" :aria-pressed="ownedOnly" @click="ownedOnly = !ownedOnly">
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
    <div class="hs-chain-head">
      <button type="button" class="hs-mini" @click="center('')">{{ $t('games.homestead.chain.switch') }}</button>
      <span v-if="view.truncated" class="hs-chain-warn">{{ $t('games.homestead.chain.truncated') }}</span>
    </div>

    <div class="hs-chain-board">
      <section class="hs-chain-col is-up">
        <h3 class="hs-chain-col-title">
          {{ $t('games.homestead.chain.up') }}
          <em>{{ $t('games.homestead.chain.countUp', { n: view.up.blocks.length + upExtras.length }) }}</em>
        </h3>
        <article v-for="(block, index) in view.up.blocks" :key="'u' + index" class="hs-chain-card">
          <header class="hs-chain-card-head">
            <button type="button" class="hs-chain-recipe-head" @click="jumpSkill(block.process.skill, block.process.code)">
              <span class="hs-chain-skill">{{ skillName(block.process.skill) }}</span>
              <b>{{ pickName(block.process, locale) }}</b>
              <small v-if="block.process.level">{{ $t('games.homestead.level', { n: block.process.level }) }}</small>
            </button>
            <small class="hs-chain-out">{{ $t('games.homestead.chain.perRun', { n: block.related }) }}</small>
          </header>
          <p v-if="!block.rows.length" class="hs-chain-direct">{{ $t('games.homestead.chain.direct') }}</p>
          <ul v-else class="hs-chain-tree">
            <li
              v-for="(row, rowIndex) in block.rows"
              :key="rowIndex"
              class="hs-chain-row"
              :class="{ 'is-recipe': row.type === 'recipe', 'is-deep': row.depth > 5 }"
              :style="{ paddingInlineStart: indentOf(row) }"
            >
              <button
                v-if="row.type === 'recipe'"
                type="button"
                class="hs-chain-recipe"
                :title="$t('games.homestead.chain.jumpSkill')"
                @click="jumpSkill(row.process.skill, row.process.code)"
              >
                <span class="hs-chain-skill">{{ skillName(row.process.skill) }}</span>
                <span class="hs-chain-action">{{ pickName(row.process, locale) }}</span>
                <small>{{ $t('games.homestead.chain.perRun', { n: row.produceQty }) }}</small>
              </button>
              <button v-else type="button" class="hs-chain-item" :data-hs-item="row.code" @click="center(row.code)">
                <span class="hs-chain-art" aria-hidden="true">
                  <GearIcon v-if="isTieredTool(row.code) || gearArtwork(row.code)" :code="row.code" />
                  <MaterialIcon v-else-if="itemArt(row.code)" :code="row.code" />
                  <span v-else class="hs-chain-glyph">{{ glyph(row.code) }}</span>
                </span>
                <span class="hs-chain-name">{{ itemName(row.code) }}</span>
                <em class="hs-chain-qty">×{{ fmtQty(row.qty) }}</em>
                <small v-if="row.cycle" class="hs-chain-flag">{{ $t('games.homestead.chain.cycle') }}</small>
                <small v-else-if="row.alt > 1" class="hs-chain-flag">{{ $t('games.homestead.chain.alt', { n: row.alt }) }}</small>
                <small v-else-if="row.raw" class="hs-chain-flag">{{ $t('games.homestead.chain.raw') }}</small>
              </button>
            </li>
          </ul>
        </article>
        <ul v-if="upExtras.length" class="hs-chain-others">
          <li v-for="(link, index) in upExtras" :key="'ux' + index">
            <span class="hs-chain-tag">{{ kindLabel(link.kind, 'up') }}</span>
            <button v-if="guideTarget(link)" class="hs-chain-detail hs-chain-link" type="button" @click="emit('jump', guideTarget(link))">
              {{ linkDetail(link, 'up') }} <span aria-hidden="true">↗</span>
            </button>
            <span v-else class="hs-chain-detail">{{ linkDetail(link, 'up') }}</span>
            <div v-if="linkChips(link).length" class="hs-recipe-line">
              <button
                v-for="chip in linkChips(link)"
                :key="chip.code"
                type="button"
                class="hs-mini"
                :data-hs-item="chip.code"
                @click="center(chip.code)"
              >
                <ReferenceIcon :code="chip.code" :size="18" />{{ itemName(chip.code) }}
              </button>
            </div>
          </li>
        </ul>
        <p v-if="!view.up.blocks.length && !upExtras.length" class="hs-empty">{{ $t('games.homestead.chain.noneUp') }}</p>
      </section>

      <section class="hs-chain-self" :data-hs-item="view.code">
        <span class="hs-chain-self-art" aria-hidden="true">
          <GearIcon v-if="isTieredTool(view.code) || gearArtwork(view.code)" :code="view.code" />
          <MaterialIcon v-else-if="itemArt(view.code)" :code="view.code" />
          <span v-else class="hs-chain-glyph is-big">{{ glyph(view.code) }}</span>
        </span>
        <h3 class="hs-chain-self-name">{{ itemName(view.code) }}</h3>
        <p v-if="material">{{ $t('games.homestead.remake.lines.' + material.line) }}</p>
        <p v-if="view.item?.nameEn" class="hs-chain-self-en">{{ view.item.nameEn }}</p>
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
        <div class="hs-recipe-line">
          <button type="button" class="hs-mini" @click="$emit('inspect', view.code)">
            {{ $t('games.homestead.chain.detail') }}
          </button>
          <button v-if="workProcess" type="button" class="hs-mini" @click="jumpSkill(workProcess.skill, workProcess.code)">
            {{ $t('games.homestead.chain.work') }}
          </button>
        </div>
      </section>

      <section class="hs-chain-col is-down">
        <div v-if="material && crafts.length" class="hs-chain-card">
          <label
            >{{ $t('games.homestead.remake.compatibleCrafts') }}
            <select v-model="craftChoice">
              <option v-for="row in crafts" :key="row.code" :value="row.code">
                {{ pickName(row, locale) }} ·
                {{ row.isTool ? $t('games.homestead.remake.toolMaterialFrom', { n: material.tier }) : 'T' + row.materialTier }}
              </option>
            </select>
          </label>
          <div v-if="chosenCraft" class="hs-recipe-line">
            <span v-for="slot in materialSlots" :key="slot">{{ $t('games.homestead.remake.' + slot) }}</span>
            <button
              type="button"
              class="hs-mini"
              @click="$emit('craft-gear', { workshop: chosenCraft.craftSkill, output: chosenCraft.code })"
            >
              {{ skillName(chosenCraft.craftSkill) }}
            </button>
          </div>
        </div>
        <h3 class="hs-chain-col-title">
          {{ $t('games.homestead.chain.down') }}
          <em>{{ $t('games.homestead.chain.countDown', { n: view.down.blocks.length + downExtras.length }) }}</em>
        </h3>
        <article v-for="(block, index) in view.down.blocks" :key="'d' + index" class="hs-chain-card">
          <header class="hs-chain-card-head">
            <button type="button" class="hs-chain-recipe-head" @click="jumpSkill(block.process.skill, block.process.code)">
              <span class="hs-chain-skill">{{ skillName(block.process.skill) }}</span>
              <b>{{ pickName(block.process, locale) }}</b>
              <small v-if="block.process.level">{{ $t('games.homestead.level', { n: block.process.level }) }}</small>
            </button>
            <small class="hs-chain-out">{{ $t('games.homestead.chain.consumes', { n: block.related }) }}</small>
          </header>
          <ul class="hs-chain-tree">
            <li
              v-for="(row, rowIndex) in block.rows"
              :key="rowIndex"
              class="hs-chain-row"
              :class="{ 'is-recipe': row.type === 'recipe', 'is-deep': row.depth > 5 }"
              :style="{ paddingInlineStart: indentOf(row) }"
            >
              <button
                v-if="row.type === 'recipe'"
                type="button"
                class="hs-chain-recipe"
                @click="jumpSkill(row.process.skill, row.process.code)"
              >
                <span class="hs-chain-skill">{{ skillName(row.process.skill) }}</span>
                <span class="hs-chain-action">{{ pickName(row.process, locale) }}</span>
                <small>{{ $t('games.homestead.chain.perRun', { n: row.produceQty }) }}</small>
              </button>
              <button v-else type="button" class="hs-chain-item" :data-hs-item="row.code" @click="center(row.code)">
                <span class="hs-chain-art" aria-hidden="true">
                  <GearIcon v-if="isTieredTool(row.code) || gearArtwork(row.code)" :code="row.code" />
                  <MaterialIcon v-else-if="itemArt(row.code)" :code="row.code" />
                  <span v-else class="hs-chain-glyph">{{ glyph(row.code) }}</span>
                </span>
                <span class="hs-chain-name">{{ itemName(row.code) }}</span>
                <em class="hs-chain-qty">×{{ fmtQty(row.qty) }}</em>
                <small v-if="row.cycle" class="hs-chain-flag">{{ $t('games.homestead.chain.cycle') }}</small>
                <small v-else-if="row.alt > 1" class="hs-chain-flag">{{ $t('games.homestead.chain.alt', { n: row.alt }) }}</small>
              </button>
            </li>
          </ul>
        </article>
        <ul v-if="downExtras.length" class="hs-chain-others">
          <li v-for="(link, index) in downExtras" :key="'dx' + index">
            <span class="hs-chain-tag">{{ kindLabel(link.kind, 'down') }}</span>
            <button v-if="guideTarget(link)" class="hs-chain-detail hs-chain-link" type="button" @click="emit('jump', guideTarget(link))">
              {{ linkDetail(link, 'down') }} <span aria-hidden="true">↗</span>
            </button>
            <span v-else class="hs-chain-detail">{{ linkDetail(link, 'down') }}</span>
            <div v-if="linkChips(link).length" class="hs-recipe-line">
              <button
                v-for="chip in linkChips(link)"
                :key="chip.code"
                type="button"
                class="hs-mini"
                :data-hs-item="chip.code"
                @click="center(chip.code)"
              >
                <ReferenceIcon :code="chip.code" :size="18" />{{ itemName(chip.code) }}
              </button>
            </div>
          </li>
        </ul>
        <p v-if="!view.down.blocks.length && !downExtras.length" class="hs-empty">{{ $t('games.homestead.chain.noneDown') }}</p>
      </section>
    </div>

    <section v-if="view.up.blocks.some((block) => block.process.inputs.length)" class="hs-chain-bom">
      <h3 class="hs-chain-bom-title">
        {{ $t('games.homestead.chain.base') }}
        <em v-if="view.base.length">{{ $t('games.homestead.chain.baseKinds', { n: view.base.length }) }}</em>
      </h3>
      <p class="hs-chain-bom-hint">{{ $t('games.homestead.chain.baseHint') }}</p>
      <div v-if="view.base.length" class="hs-recipe-line">
        <button v-for="row in view.base" :key="row.code" type="button" class="hs-mini" :data-hs-item="row.code" @click="center(row.code)">
          <ReferenceIcon :code="row.code" :size="18" />{{ itemName(row.code) }} ×{{ fmtQty(row.qty) }}
        </button>
      </div>
      <p v-else class="hs-empty">{{ $t('games.homestead.chain.baseEmpty') }}</p>
    </section>
  </template>
</template>
<script setup>
import ReferenceIcon from './ReferenceIcon.vue'
// 工料谱:一件物品的上下游链路。上游看它从哪来(配方一路拆到基础原料),
// 下游看它能变成什么;菱形节点都是物品,点一下就把它换到中间当新的起点。
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { pickName } from '@/utils/games/homestead.js'
import { CODEX_ITEM_CATEGORIES, filterCodex } from '@/utils/games/homesteadCodex.js'
import { guideTarget } from '@/utils/games/homesteadItems.js'
import { chainIndex, chainView, roundQty } from '@/utils/games/homesteadChain.js'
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
const material = computed(() => props.content?.production?.materials?.find((row) => row.item === selected.value))
const crafts = computed(() => {
  const raw = material.value
  if (!raw || raw.line === 'MAIN') return []
  const tools = (props.content?.tools || []).map((row) => ({ ...row, isTool: true }))
  return [...(props.content?.equipment || []), ...tools].filter(
    (row) => row.materialTier >= raw.tier && Object.values(row.craftLines || {}).some((lines) => lines.includes(raw.line)),
  )
})
const craftChoice = ref('')
const chosenCraft = computed(() => crafts.value.find((row) => row.code === craftChoice.value))
const materialSlots = computed(() =>
  Object.keys(chosenCraft.value?.craftLines || {}).filter((slot) => chosenCraft.value.craftLines[slot].includes(material.value.line)),
)
watch(
  crafts,
  (rows) => {
    craftChoice.value = rows[0]?.code || ''
  },
  { immediate: true },
)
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
/** 层级缩进:每级 12px,五级封顶,再深也不往右挤 */
const indentOf = (row) => Math.min(row.depth, 5) * 12 + 'px'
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
}
function jumpSkill(code, action) {
  if (!code) return
  emit('jump', { type: 'skill', code, action })
}

/** 终点链接:itemRoutes 的其余几类 + 服务寻物/兑换/食用/收购 */
const upExtras = computed(() => {
  const rows = [...(view.value?.up.others || [])]
  if (view.value?.item?.serviceSkill) rows.push({ kind: 'find', def: view.value.item })
  return rows
})
const downExtras = computed(() => {
  const item = view.value?.item
  const rows = [...(view.value?.down.others || [])]
  if (!item) return rows
  if (item.serviceSkill) rows.push({ kind: 'findUse', def: item })
  if (item.buff) rows.push({ kind: 'consume', def: item })
  if (Number(item.sellPrice) > 0) rows.push({ kind: 'sell', def: item })
  return rows
})

const KINDS = {
  up: {
    rare: 'rare',
    dungeon: 'dungeon',
    region: 'regionUp',
    shop: 'shop',
    dismantle: 'dismantle',
    essence: 'essence',
    redeem: 'redeem',
    swap: 'swap',
    find: 'find',
  },
  down: {
    craft: 'craft',
    tool: 'tool',
    building: 'building',
    research: 'research',
    ascendQuality: 'ascend',
    enhance: 'enhance',
    region: 'regionDown',
    redeem: 'redeem',
    swap: 'swap',
    findUse: 'findUse',
    consume: 'consume',
    sell: 'sell',
  },
}
function kindLabel(kind, side) {
  if (kind === 'discovery') return t('games.homestead.remake.discoveries')
  const key = KINDS[side]?.[kind]
  return key ? t('games.homestead.chain.kind.' + key) : kind
}

/** 一次材料/工序里某件物品的数量 */
function materialsQty(materials, code) {
  const row = (materials || []).find((one) => one.item === code)
  return row ? Number(row.qty) || 0 : 0
}

function linkDetail(link, side) {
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
    case 'redeem':
      return side === 'up' ? itemName(def.code) : itemName(link.target)
    case 'swap':
      return t('games.homestead.chain.swapPool', { n: (def.swapPool || []).length })
    case 'find':
    case 'findUse':
      return skillName(def.serviceSkill)
    case 'craft': {
      const materials = def.craft?.materials || def.alternate?.materials || []
      return t('games.homestead.chain.gearNeed', { name: pickName(def, locale.value), n: fmtQty(materialsQty(materials, selected.value)) })
    }
    case 'tool':
    case 'building': {
      const step = (def.steps || [])[level - 1] || {}
      return t('games.homestead.chain.stepNeed', {
        name: pickName(def, locale.value),
        n: level,
        qty: fmtQty(materialsQty(step.materials, selected.value)),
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

/** 终点链接上可点的物品:兑换目标与换物池 */
function linkChips(link) {
  if (link.kind === 'redeem' && link.target) return [{ code: link.target }]
  if (link.kind === 'swap') {
    return (link.def?.swapPool || [])
      .filter((code) => code !== selected.value)
      .slice(0, 6)
      .map((code) => ({ code }))
  }
  return []
}
</script>
<style scoped>
.hs-chain-hint {
  margin: 0 0 10px;
  font-size: 12px;
  color: var(--color-text-secondary);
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
.hs-chain-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
}
.hs-chain-warn {
  font-size: 12px;
  color: var(--color-warning, #b8860b);
}
/* 三栏:上游 | 本物 | 下游;窄屏叠成单列,本物排最前 */
.hs-chain-board {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(170px, 220px) minmax(0, 1fr);
  align-items: start;
  gap: 12px;
}
.hs-chain-col {
  min-width: 0;
  display: grid;
  gap: 8px;
  align-content: start;
}
.hs-chain-col-title {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin: 0 0 2px;
  font-size: 13px;
  font-weight: 800;
  color: var(--color-text);
}
.hs-chain-col-title em {
  font-size: 11px;
  font-style: normal;
  font-weight: 600;
  color: var(--color-text-tertiary);
}
.hs-chain-card {
  border: 1px solid var(--hs-line, var(--color-border));
  border-radius: 10px;
  background: var(--color-card);
  overflow: hidden;
}
.hs-chain-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 6px 8px;
  background: color-mix(in srgb, var(--gs-accent) 8%, var(--color-card));
  border-bottom: 1px solid var(--hs-line-soft, var(--color-border));
}
.hs-chain-recipe-head {
  display: flex;
  align-items: baseline;
  gap: 6px;
  min-width: 0;
  padding: 0;
  border: 0;
  background: none;
  color: var(--color-text);
  font: inherit;
  font-size: 12px;
  text-align: start;
  cursor: pointer;
}
.hs-chain-recipe-head b {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-chain-out {
  flex: 0 0 auto;
  font-size: 11px;
  color: var(--color-text-secondary);
}
.hs-chain-direct {
  margin: 0;
  padding: 8px 10px;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.hs-chain-tree {
  list-style: none;
  margin: 0;
  padding: 4px 6px 6px;
  display: grid;
  gap: 2px;
}
/* 每级缩进 12px 由行的内联 style 给出,超过 5 级不再往右挤 */
.hs-chain-row {
  position: relative;
}
.hs-chain-recipe {
  display: flex;
  align-items: baseline;
  gap: 6px;
  width: 100%;
  padding: 1px 4px;
  border: 0;
  background: none;
  color: var(--color-text-secondary);
  font: inherit;
  font-size: 11px;
  text-align: start;
  cursor: pointer;
}
.hs-chain-recipe:hover {
  color: var(--color-text);
}
.hs-chain-skill {
  flex: 0 0 auto;
  padding: 0 5px;
  border-radius: 999px;
  background: color-mix(in srgb, var(--gs-accent) 14%, transparent);
  color: color-mix(in srgb, var(--gs-accent) 65%, var(--color-text));
  font-size: 10px;
  font-weight: 700;
}
.hs-chain-action {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-chain-item {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  min-height: 26px;
  padding: 2px 6px;
  border: 1px solid transparent;
  border-radius: 7px;
  background: none;
  color: var(--color-text);
  font: inherit;
  font-size: 12px;
  text-align: start;
  cursor: pointer;
}
.hs-chain-item:hover {
  border-color: var(--hs-line, var(--color-border));
  background: var(--color-card-2);
}
.hs-chain-art {
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  width: 22px;
  height: 22px;
  --hs-material-size: 20px;
}
.hs-chain-glyph {
  font-size: 15px;
  line-height: 1;
}
.hs-chain-glyph.is-big {
  font-size: 40px;
}
.hs-chain-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hs-chain-qty {
  flex: 0 0 auto;
  margin-inline-start: auto;
  font-style: normal;
  font-size: 11px;
  font-variant-numeric: tabular-nums;
  color: var(--color-text-secondary);
}
.hs-chain-flag {
  flex: 0 0 auto;
  padding: 0 4px;
  border-radius: 999px;
  background: rgba(var(--color-brand-rgb), 0.1);
  color: var(--color-text-tertiary);
  font-size: 9px;
  white-space: nowrap;
}
/* 终点链接:采集/掉落/商店/装备制造…… */
.hs-chain-others {
  list-style: none;
  margin: 2px 0 0;
  padding: 0;
  display: grid;
  gap: 6px;
}
.hs-chain-others > li {
  display: grid;
  gap: 3px;
  padding: 6px 8px;
  border: 1px dashed var(--hs-line-soft, var(--color-border));
  border-radius: 9px;
  background: rgba(var(--color-card-rgb), 0.5);
}
.hs-chain-tag {
  justify-self: start;
  padding: 0 6px;
  border-radius: 999px;
  background: rgba(var(--color-brand-rgb), 0.12);
  color: var(--color-text-secondary);
  font-size: 10px;
  font-weight: 700;
}
.hs-chain-detail {
  font-size: 12px;
  color: var(--color-text);
}
.hs-chain-link {
  display: inline-block;
  max-width: 100%;
  min-height: 32px;
  padding: 3px 4px;
  text-align: start;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--color-brand);
  cursor: pointer;
}
.hs-chain-link:hover,
.hs-chain-link:focus-visible {
  background: rgba(var(--color-brand-rgb), 0.1);
  text-decoration: underline;
}
/* 本物:中间一块贴纸,阶位色描边 */
.hs-chain-self {
  position: sticky;
  top: 4px;
  display: grid;
  justify-items: center;
  gap: 6px;
  padding: 14px 10px;
  border: 1px solid var(--hs-line, var(--color-border));
  border-radius: 12px;
  background: var(--hs-grain, none), var(--color-card);
  box-shadow: var(--hs-inset, none);
  text-align: center;
}
.hs-chain-self-art {
  display: grid;
  place-items: center;
  width: 64px;
  height: 64px;
  --hs-material-size: 56px;
}
.hs-chain-self-name {
  margin: 0;
  font-size: 18px;
  font-weight: 800;
  line-height: 1.2;
  color: var(--color-text);
}
.hs-chain-self-en {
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
@media (hover: hover) {
  .hs-chain-self:hover {
    box-shadow: var(--hs-lift, none);
  }
}
@container (max-width: 900px) {
  .hs-chain-bar {
    grid-template-columns: minmax(0, 1fr);
  }
  .hs-chain-cats {
    justify-content: flex-start;
  }
  .hs-chain-board {
    grid-template-columns: minmax(0, 1fr);
  }
  .hs-chain-self {
    position: static;
    order: -1;
  }
}
</style>
