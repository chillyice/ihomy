<template>
  <div class="equipment-actions">
    <p v-if="inspected.pending" role="status">{{ upgradeTime }}</p>
    <p v-if="!inspected.wornSlot && requirement" class="hs-short" role="status">{{ requirement }}</p>
    <div v-if="wornTrail" class="hs-recipe-line">
      <button type="button" class="hs-mini" @click="$emit('trail', wornTrail)">
        {{ $t('games.homestead.trailLink.tacticNames.' + wornTrail) }} ↗
      </button>
    </div>
    <div v-if="inspected.craftSpec?.stance" class="hs-recipe-line">
      <span>{{ $t('games.homestead.remake.stance') }}</span>
      <button
        v-for="(values, stance) in inspected.craftSpec.stances"
        :key="stance"
        type="button"
        class="hs-mini"
        :class="{ 'is-main': inspected.craftSpec.stance === stance }"
        :title="craftEffectLines(values, t, te).join(' · ')"
        :aria-pressed="inspected.craftSpec.stance === stance"
        :disabled="busy || inspected.craftSpec.stance === stance"
        @click="changeStance(inspected.id, stance)"
      >
        {{ $t('games.homestead.remake.stances.' + stance) }}
      </button>
    </div>
    <!-- 宝石槽:四阶起开口,空槽点开挑宝石(超阶不列),已镶的点一下取下 -->
    <div v-if="inspected.gemSlots" class="hs-gems">
      <span class="hs-gems-label">{{ $t('games.homestead.gem.slotTitle', { n: inspected.gemMaxTier }) }}</span>
      <button
        v-for="slot in inspected.gems"
        :key="slot.slot"
        type="button"
        class="hs-gem"
        :data-hs-item="slot.code || undefined"
        :class="{ 'is-filled': !!slot.code, 'is-open': gemPick.id === inspected.id && gemPick.slot === slot.slot }"
        :disabled="busy"
        :title="slot.code ? slot.effectText : $t('games.homestead.gem.emptyHint', { n: inspected.gemMaxTier })"
        @click="slot.code ? removeGem && removeGem(inspected, slot.slot) : toggleGemPick(inspected, slot.slot)"
      >
        <template v-if="slot.code">
          <MaterialIcon :code="slot.code" />
          <i>{{ slot.name }}</i>
          <small>T{{ slot.tier }}</small>
        </template>
        <template v-else>＋</template>
      </button>
    </div>
    <div v-if="gemPick.id === inspected.id" class="hs-gem-picks">
      <p v-if="!gemOptions.length" class="hs-inst-cost">{{ $t('games.homestead.gem.noGem') }}</p>
      <button
        v-for="gem in gemOptions"
        :key="gem.code"
        type="button"
        class="hs-mini"
        :data-hs-item="gem.code"
        :disabled="busy"
        :title="gem.effectText"
        @click="pickGem(gem)"
      >
        <MaterialIcon :code="gem.code" /> {{ gem.name }} ×{{ gem.have }}
      </button>
    </div>
    <p v-if="inspected.ascendTier && inspected.wornSlot">{{ $t('games.homestead.carry.removeForUpgrade') }}</p>
    <div class="hs-inst-acts">
      <button
        type="button"
        class="hs-mini is-main"
        :disabled="busy || inspected.reservedForMerge || (!inspected.wornSlot && (!inspected.canWear || inspected.mainBlocked))"
        @click="inspected.wornSlot ? unwearInstance(inspected) : wearGear(inspected, inspected.weapon ? 'WEAPON' : preferredSlot)"
      >
        {{
          $t(
            inspected.wornSlot
              ? 'games.homestead.guide.unequip'
              : inspected.weapon && !inspected.twoHanded
                ? 'games.homestead.hands.wearMain'
                : 'games.homestead.guide.equip',
          )
        }}
      </button>
      <button
        v-if="inspected.weapon && !inspected.twoHanded && inspected.wornSlot !== 'OFF_HAND'"
        type="button"
        class="hs-mini"
        :disabled="busy || !inspected.canWear || inspected.offBlocked"
        @click="wearGear(inspected, 'OFF_HAND')"
      >
        {{ $t('games.homestead.hands.wearOff') }}
      </button>
      <button
        v-if="inspected.weapon && inspected.wornSlot && !activeHand"
        type="button"
        class="hs-mini"
        :disabled="busy"
        @click="selectHand(inspected.wornSlot)"
      >
        {{ $t('games.homestead.hands.select') }}
      </button>
      <button
        v-if="inspected.max > inspected.enhance || inspected.wornDown"
        class="hs-mini"
        type="button"
        :disabled="busy || !!inspected.pending"
        @click="$emit('enhance', inspected.id)"
      >
        {{ $t('games.homestead.gear.enhance') }}
      </button>
      <button
        v-if="inspected.bagTiers && inspected.wornSlot"
        class="hs-mini"
        type="button"
        @click="$emit('carry', inspected.family === 'BOX' ? 'FOOD' : 'DRINK')"
      >
        {{ $t('games.homestead.carry.title') }}
      </button>
      <button v-if="canTry" type="button" class="hs-mini" @click="$emit('trial', inspected, preferredSlot)">
        {{ $t('games.homestead.gear.tryOn') }}
      </button>
      <button
        v-if="inspected.wornSlot && !inspected.unique && !inspected.bagTiers"
        type="button"
        class="hs-mini"
        @click="$emit('replace', inspected.wornSlot)"
      >
        {{ $t('games.homestead.guide.replace') }}
      </button>
      <button
        v-if="!inspected.wornSlot && inspected.bandOk === false"
        type="button"
        class="hs-mini"
        @click="$emit('study', inspected, preferredSlot)"
      >
        {{ $t('games.homestead.compareGear.study', { tier: inspected.band }) }} ↗
      </button>
      <button
        v-if="!inspected.ascendTop && !inspected.wornSlot && inspected.ascendCost"
        type="button"
        class="hs-mini"
        :disabled="busy || !inspected.ascendBase"
        :title="inspected.ascendMaterials ? $t('games.homestead.enhance.ascendHint') : $t('games.homestead.enhance.ascendTaskHint')"
        @click="openAscend(inspected)"
      >
        {{
          inspected.ascendTier
            ? $t('games.homestead.carry.upgradeTo', { n: inspected.ascendTier })
            : inspected.ascendMaterials
              ? $t('games.homestead.enhance.ascend')
              : $t('games.homestead.enhance.ascendTask')
        }}
      </button>
      <button
        v-if="inspected.mergeRecipe && !inspected.bagTiers"
        type="button"
        class="hs-mini"
        :disabled="busy || !inspected.canMerge || inspected.reservedForMerge"
        :title="$t('games.homestead.merge.hint')"
        @click="openMerge && openMerge(inspected)"
      >
        {{ $t('games.homestead.merge.action') }}
      </button>
    </div>
    <!-- 升品:挑两件同部位同品质的垫子,花费由内容表下发 -->
    <div v-if="ascendPanel === inspected.id" class="hs-ascend">
      <p class="hs-ascend-cost">{{ ascendCostText }}</p>
      <div class="hs-recipe-line">
        <button
          type="button"
          class="hs-mini"
          v-for="m in inspected.ascendCost?.materials || []"
          :key="m.item"
          :data-hs-item="m.item"
          :class="{ 'hs-short': (inventory[m.item] || 0) < m.qty }"
          @click="$emit('supply', m.item, upgradeGoal('ascend'))"
        >
          {{ itemName(m.item) }} {{ inventory[m.item] || 0 }}/{{ m.qty }} ↗
        </button>
      </div>
      <p v-if="inspected.ascendLack" class="hs-short">{{ $t('games.homestead.costLack', { list: inspected.ascendLack }) }}</p>
      <p v-if="inspected.ascendMaterials === 0">{{ $t('games.homestead.enhance.ascendTaskHint') }}</p>
      <template v-else>
        <p>
          {{
            $t('games.homestead.compareGear.chosenPads', {
              n: ascendPick.length,
              need: inspected.ascendMaterials,
              have: ascendPads.length,
            })
          }}
        </p>
        <p v-if="padsShort" class="hs-empty">
          {{ $t('games.homestead.compareGear.padCriteria', { slot: inspected.slotName, quality: inspected.qualityText }) }}
        </p>
        <button type="button" class="hs-mini" v-if="pendingPads" @click="$emit('scheduled')">
          {{ $t('games.homestead.compareGear.pendingPads', { n: pendingPads }) }} ↗
        </button>
        <button
          type="button"
          class="hs-mini"
          v-if="padsToMake && inspected.canCraftPad"
          @click="$emit('craft-pad', inspected, padsToMake, upgradeGoal('ascend'))"
        >
          {{ $t('games.homestead.compareGear.craftPads', { n: padsToMake, name: inspected.name }) }} ↗
        </button>
        <div v-if="ascendPads.length" class="hs-ascend-list">
          <button
            v-for="(pad, i) in ascendPads"
            :key="pad.id"
            type="button"
            class="hs-filter-chip"
            :data-hs-item="pad.code"
            :class="{ 'is-on': ascendPick.includes(pad.id) }"
            :aria-pressed="ascendPick.includes(pad.id)"
            @click="togglePad(pad.id)"
          >
            {{ i + 1 }}. {{ upgradeLabel(pad) }}
          </button>
        </div>
      </template>
      <div class="hs-ascend-acts">
        <button
          type="button"
          class="hs-mini is-main"
          :disabled="busy || !inspected.ascendBase || !inspected.ascendReady || ascendPick.length !== inspected.ascendMaterials"
          @click="confirmAscend(inspected)"
        >
          {{ inspected.ascendMaterials ? $t('games.homestead.enhance.ascend') : $t('games.homestead.enhance.ascendTask') }}
        </button>
        <button type="button" class="hs-mini" @click="$emit('update:ascendPanel', 0)">
          {{ $t('common.cancel') }}
        </button>
      </div>
    </div>
    <!-- 合并:同格主材版 + 特产版 → 第三件蓝本,属性取两版并集;产物不再参与合并 -->
    <div v-if="mergePanel === inspected.id" class="hs-ascend">
      <p class="hs-ascend-cost">
        {{ $t('games.homestead.merge.product', { name: inspected.mergeProductName }) }}
      </p>
      <p class="hs-ascend-cost">
        {{ $t('games.homestead.costCoins', { coins: compact(inspected.mergeCost?.coins || 0) }) }}
      </p>
      <div class="hs-recipe-line">
        <button
          type="button"
          class="hs-mini"
          v-for="m in inspected.mergeCost?.materials || []"
          :key="m.item"
          :data-hs-item="m.item"
          :class="{ 'hs-short': (inventory[m.item] || 0) < m.qty }"
          @click="$emit('supply', m.item, upgradeGoal('merge'))"
        >
          {{ itemName(m.item) }} {{ inventory[m.item] || 0 }}/{{ m.qty }} ↗
        </button>
      </div>
      <p v-if="inspected.mergeLack" class="hs-short">{{ $t('games.homestead.costLack', { list: inspected.mergeLack }) }}</p>
      <p>{{ $t('games.homestead.merge.hint') }}</p>
      <p v-if="!mergePartners.length" class="hs-empty">{{ $t('games.homestead.merge.none') }}</p>
      <div v-else class="hs-ascend-list">
        <button
          v-for="(partner, i) in mergePartners"
          :key="partner.id"
          type="button"
          class="hs-filter-chip"
          :data-hs-item="partner.code"
          :class="{ 'is-on': mergePick === partner.id }"
          :aria-pressed="mergePick === partner.id"
          @click="toggleMergePartner && toggleMergePartner(partner.id)"
        >
          {{ i + 1 }}. {{ upgradeLabel(partner) }}
        </button>
      </div>
      <div class="hs-ascend-acts">
        <button
          type="button"
          class="hs-mini is-main"
          :disabled="busy || !inspected.canMerge || !inspected.mergeReady || !mergePick"
          @click="confirmMerge && confirmMerge(inspected)"
        >
          {{ $t('games.homestead.merge.confirm') }}
        </button>
        <button type="button" class="hs-mini" @click="$emit('update:mergePanel', 0)">
          {{ $t('common.cancel') }}
        </button>
      </div>
    </div>
    <details v-if="!inspected.pending && !inspected.reservedForMerge" class="other-actions">
      <summary>{{ $t('games.homestead.guide.moreActions') }}</summary>
      <p v-if="inspected.canReroll" class="hs-inst-cost">{{ rerollCostText }}</p>
      <p v-if="inspected.canRefine" class="hs-inst-cost">{{ inspected.refineCostText }}</p>

      <div class="hs-inst-acts">
        <button
          type="button"
          class="hs-mini"
          :disabled="busy || !!inspected.pending || inspected.reservedForMerge"
          @click="toggleLock(inspected)"
        >
          {{ inspected.locked ? $t('games.homestead.gear.unlock') : $t('games.homestead.gear.lock') }}
        </button>
        <button
          v-if="inspected.rerollable"
          type="button"
          class="hs-mini"
          :disabled="busy || !inspected.canReroll"
          :title="rerollCostText"
          @click="rerollGear(inspected)"
        >
          {{ $t('games.homestead.gear.reroll') }}
        </button>
        <button
          v-if="!inspected.bagTiers && (inspected.unique || inspected.power)"
          type="button"
          class="hs-mini"
          :disabled="busy || !inspected.canRefine"
          :title="inspected.refineCostText"
          @click="refineGear(inspected)"
        >
          {{ $t('games.homestead.gear.refine') }}
        </button>

        <template v-if="disposable">
          <button
            type="button"
            class="hs-mini is-danger"
            :disabled="busy"
            :title="
              inspected.sellPrice > 0
                ? $t(inspected.sellRollBp ? 'games.homestead.gear.sellRoll' : 'games.homestead.gear.sellPreview', {
                    n: inspected.sellPrice.toLocaleString(),
                    p: inspected.sellRollBp / 100,
                  })
                : ''
            "
            @click="sellGear(inspected)"
          >
            {{ $t('games.homestead.gear.sell') }}
          </button>
          <button
            type="button"
            class="hs-mini is-danger"
            :disabled="busy"
            :title="inspected.dismantleText ? $t('games.homestead.gear.dismantlePreview', { list: inspected.dismantleText }) : ''"
            @click="dismantleGear(inspected)"
          >
            {{ $t('games.homestead.gear.dismantle') }}
          </button>
          <button type="button" class="hs-mini" :disabled="busy || queueFull" @click="dismantleGear(inspected, true)">
            {{ $t('games.homestead.gear.queueSalvage') }}
          </button>
        </template>
      </div>
    </details>
  </div>
</template>
<script setup>
import { computed, ref, toRef } from 'vue'
import { useI18n } from 'vue-i18n'
import MaterialIcon from './MaterialIcon.vue'
import { supplyGoal } from '@/utils/games/homesteadPlan'
import { craftEffectLines } from './craftMaterials'
import { trialSlotsFor, wearRequirement } from './itemDetail'

const { t, te, locale } = useI18n()
const props = defineProps({
  inspected: { type: Object, required: true },
  preferredSlot: { type: String, default: '' },
  itemName: { type: Function, required: true },
  inventory: { type: Object, default: () => ({}) },
  upgradeLabel: { type: Function, required: true },
  nowMs: Number,
  durationText: Function,
  ascendCostText: String,
  ascendPads: { type: Array, default: () => [] },
  ascendPanel: Number,
  ascendPick: { type: Array, default: () => [] },
  busy: Boolean,
  changeStance: Function,
  compact: { type: Function, required: true },
  confirmAscend: Function,
  confirmMerge: Function,
  dismantleGear: Function,
  queueFull: Boolean,
  queueRows: { type: Array, default: () => [] },
  gemRows: { type: Array, default: () => [] },
  socketGem: Function,
  removeGem: Function,
  mergePanel: Number,
  mergePick: { type: Number, default: 0 },
  mergePartners: { type: Array, default: () => [] },
  openAscend: Function,
  openMerge: Function,
  refineGear: Function,
  rerollCostText: String,
  rerollGear: Function,
  selectHand: Function,
  sellGear: Function,
  slotRows: { type: Array, default: () => [] },
  toggleLock: Function,
  toggleMergePartner: Function,
  togglePad: Function,
  unwearInstance: Function,
  wearGear: Function,
})
defineEmits([
  'carry',
  'supply',
  'craft-pad',
  'scheduled',
  'update:ascendPanel',
  'update:mergePanel',
  'enhance',
  'trail',
  'study',
  'replace',
  'trial',
])
const inspected = toRef(props, 'inspected')
const canTry = computed(() => trialSlotsFor(inspected.value, props.slotRows).length > 0)
const activeHand = computed(() => props.slotRows.find((row) => row.code === inspected.value.wornSlot)?.active)
const requirement = computed(() => wearRequirement(inspected.value, t, te))
const disposable = computed(
  () => !inspected.value.locked && !inspected.value.wornSlot && !inspected.value.pending && !inspected.value.reservedForMerge,
)
const wornTrail = computed(() => inspected.value.wornSlot && /^TRAIL_([A-Z]+)_(?:A|B|PAIR)$/.exec(inspected.value.code)?.[1])
const upgradeTime = computed(() => {
  const row = inspected.value
  if (!row?.ascendFinish || !props.nowMs || !props.durationText) return row?.pending
  const remaining = row.ascendFinish - props.nowMs
  return [
    remaining > 0
      ? t('games.homestead.compareGear.upgradeTime', { time: props.durationText(remaining) })
      : t('games.homestead.compareGear.finishing'),
    t('games.homestead.yard.finishAt', { date: new Date(row.ascendFinish).toLocaleString(locale.value) }),
  ].join(' · ')
})
const padsShort = computed(() => Math.max(0, (inspected.value?.ascendMaterials || 0) - props.ascendPads.length))
const pendingPads = computed(() =>
  inspected.value?.canCraftPad && padsShort.value
    ? props.queueRows
        .filter((row) => row.serviceKind === 'GEAR' && row.serviceTarget === inspected.value.code && row.batchLimit)
        .reduce((n, row) => n + Math.max(0, row.times - row.done), 0)
    : 0,
)
const padsToMake = computed(() => Math.max(0, padsShort.value - pendingPads.value))
function upgradeGoal(upgrade) {
  const piece = inspected.value
  const cost = upgrade === 'ascend' ? piece.ascendCost : piece.mergeCost
  return supplyGoal(
    'GEAR',
    t('games.homestead.compareGear.' + (upgrade === 'ascend' ? 'backUpgrade' : 'backMerge'), { name: piece.name }),
    cost?.materials || [],
    {
      id: piece.id,
      upgrade,
      pads: [...props.ascendPick],
      partner: props.mergePick,
    },
  )
}
// 宝石挑选项:记录「哪件装备的第几个槽」正开着,再点一次或换装备即收
const gemPick = ref({ id: 0, slot: -1 })

const gemPickRow = computed(() => (gemPick.value.id === inspected.value.id ? inspected.value : null))
const gemOptions = computed(() => {
  const row = gemPickRow.value
  if (!row) return []
  return props.gemRows
    .filter((gem) => Number(gem.have) > 0 && Number(gem.tier) <= Number(row.gemMaxTier))
    .sort((a, b) => a.tier - b.tier || String(a.code).localeCompare(String(b.code)))
})
function toggleGemPick(row, slot) {
  const open = gemPick.value.id === row.id && gemPick.value.slot === slot
  gemPick.value = open ? { id: 0, slot: -1 } : { id: row.id, slot }
}
async function pickGem(gem) {
  const row = gemPickRow.value
  const slot = gemPick.value.slot
  if (!row || !props.socketGem) return
  gemPick.value = { id: 0, slot: -1 }
  await props.socketGem(row, slot, gem.code)
}
</script>
<style scoped>
.equipment-actions {
  display: grid;
  gap: 10px;
  min-width: 0;
}
.equipment-actions p {
  margin: 0;
}
.other-actions summary {
  cursor: pointer;
  font-size: 12px;
  color: var(--color-text-secondary);
  padding: 4px 0;
}
.other-actions[open] summary {
  margin-bottom: 6px;
}
.hs-ascend-list .hs-filter-chip,
.hs-ascend .hs-mini {
  white-space: normal;
  height: auto;
  max-width: 100%;
  line-height: 1.55;
  text-align: start;
  overflow-wrap: anywhere;
}
.hs-ascend-list {
  max-height: min(250px, 32vh);
  overflow-y: auto;
}
</style>
