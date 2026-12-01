<template>
  <header class="hs-now hs-gear-head">
    <div class="hs-now-top">
      <span class="hs-now-icon" aria-hidden="true">🛡️</span>
      <div class="hs-now-text">
        <b class="hs-now-title">{{ $t('games.homestead.gear.powerNow', { n: power }) }}</b>
        <span v-if="attributeSummary" class="hs-now-sub">{{ attributeSummary }}</span>
        <!-- 一键估价:只统计能卖的(没穿、没锁、没有进行中的升品),不提供批量卖出 -->
        <span v-if="sellTotal?.count" class="hs-now-sub" :title="$t('games.homestead.gear.sellTotalHint')">
          {{ $t('games.homestead.gear.sellTotal', { n: sellTotal.count, coins: compact(sellTotal.coins) }) }}
        </span>
        <div class="hs-now-acts">
          <button type="button" class="hs-mini is-main" @click="openSheet()">
            {{ $t('games.homestead.gear.statsOpen') }}
          </button>
        </div>
      </div>
    </div>
    <div class="hs-auto">
      <span class="hs-auto-label">{{ $t('games.homestead.gear.autoLabel') }}</span>
      <button
        v-for="focus in AUTO_FOCUS"
        :key="focus"
        type="button"
        class="hs-mini"
        :disabled="busy"
        :title="$t('games.homestead.gear.autoHint.' + focus)"
        @click="autoWear(focus)"
      >
        {{ $t('games.homestead.gear.auto.' + focus) }}
      </button>
    </div>
  </header>

  <!-- 纸娃娃:人形居中,左右两列各六格,底行主手/副手;工作视图把两只手换成工具 -->
  <section class="hs-doll">
    <div class="hs-doll-views">
      <button
        v-for="mode in ['work', 'combat']"
        :key="mode"
        type="button"
        class="hs-filter-chip"
        :class="{ 'is-on': view === mode }"
        :aria-pressed="view === mode"
        @click="view = mode"
      >
        {{ $t('games.homestead.hands.' + mode) }}
      </button>
      <span class="hs-doll-hint">{{ $t('games.homestead.gear.dollHint') }}</span>
    </div>
    <div class="hs-doll-body">
      <div class="hs-doll-col">
        <button
          v-for="slot in leftSlots"
          :key="slot.code"
          type="button"
          class="hs-doll-slot"
          :class="{ 'is-filled': !!slot.gear, 'is-on': selectedSlot === slot.code, 'is-reserved': slot.reserved }"
          @click="selectedSlot = slot.code"
        >
          <span class="hs-doll-name">{{ slot.name }}</span>
          <b v-if="slot.gear" class="hs-doll-gear" :class="'is-' + slot.gear.quality.toLowerCase()">{{ slot.gear.name }}</b>
          <span v-else class="hs-doll-empty">{{
            slot.reserved ? $t('games.homestead.hands.occupied') : $t('games.homestead.slotEmpty')
          }}</span>
        </button>
      </div>
      <div class="hs-doll-figure" aria-hidden="true">
        <svg viewBox="0 0 120 260" preserveAspectRatio="xMidYMid meet">
          <circle cx="60" cy="34" r="18" />
          <path d="M42 54h36l10 24-8 8 4 96h-14l-6-58-6 58H38l4-96-8-8z" />
          <path d="M42 62l-16 44 10 6 12-34zM78 62l16 44-10 6-12-34z" />
          <path d="M48 182h10l2 66H46zM62 182h10l4 66H66z" />
        </svg>
      </div>
      <div class="hs-doll-col">
        <button
          v-for="slot in rightSlots"
          :key="slot.code"
          type="button"
          class="hs-doll-slot"
          :class="{ 'is-filled': !!slot.gear, 'is-on': selectedSlot === slot.code, 'is-reserved': slot.reserved }"
          @click="selectedSlot = slot.code"
        >
          <span class="hs-doll-name">{{ slot.name }}</span>
          <b v-if="slot.gear" class="hs-doll-gear" :class="'is-' + slot.gear.quality.toLowerCase()">{{ slot.gear.name }}</b>
          <span v-else class="hs-doll-empty">{{
            slot.reserved ? $t('games.homestead.hands.occupied') : $t('games.homestead.slotEmpty')
          }}</span>
        </button>
      </div>
    </div>
    <div class="hs-doll-row">
      <template v-if="view === 'combat'">
        <button
          v-for="slot in bottomSlots"
          :key="slot.code"
          type="button"
          class="hs-doll-slot"
          :class="{ 'is-filled': !!slot.gear, 'is-on': selectedSlot === slot.code, 'is-reserved': slot.reserved }"
          @click="selectedSlot = slot.code"
        >
          <span class="hs-doll-name">{{ slot.name }}</span>
          <b v-if="slot.gear" class="hs-doll-gear" :class="'is-' + slot.gear.quality.toLowerCase()">{{ slot.gear.name }}</b>
          <span v-else class="hs-doll-empty">{{
            slot.reserved ? $t('games.homestead.hands.occupied') : $t('games.homestead.slotEmpty')
          }}</span>
          <span v-if="slot.attackType" class="hs-doll-meta">{{ $t('games.homestead.attackTypes.' + slot.attackType) }}</span>
          <span v-if="slot.active" class="hs-doll-meta">{{ $t('games.homestead.hands.selected') }}</span>
        </button>
      </template>
      <template v-else>
        <article class="hs-doll-slot is-filled">
          <span class="hs-doll-name">{{ $t('games.homestead.hands.main') }}</span>
          <b class="hs-doll-gear">{{ workHands.primary || $t('games.homestead.slotEmpty') }}</b>
        </article>
        <button type="button" class="hs-doll-slot" :class="{ 'is-filled': !!workHands.secondary?.rank }" @click="handOpen = !handOpen">
          <span class="hs-doll-name">{{ $t('games.homestead.slot.OFF_HAND') }}</span>
          <b v-if="workHands.secondary?.rank" class="hs-doll-gear">{{ workHands.secondary.name }}</b>
          <span v-else class="hs-doll-empty">{{ $t('games.homestead.slotEmpty') }}</span>
          <span v-if="workHands.secondary?.rank" class="hs-doll-meta">{{ workHands.secondary.bonusText }}</span>
        </button>
      </template>
    </div>

    <!-- 工作视图的副手工具:打造/升阶入口留在这,不再单开工具列表 -->
    <div v-if="view === 'work' && handOpen" class="hs-hand-recipes">
      <details v-for="row in offhandRows" :key="row.code" class="hs-hand-recipe">
        <summary>{{ row.name }} · {{ $t('games.homestead.toolTier', { n: row.rank, max: 3 }) }}</summary>
        <p>{{ row.recipeEffect }}</p>
        <p v-if="row.pending" role="status">{{ row.pending }}</p>
        <template v-else-if="row.level">
          <p>{{ row.gate }}</p>
          <p>{{ row.cost }}</p>
          <button class="hs-mini" type="button" :disabled="busy || !row.ready" @click="craftWorkHand(row)">
            {{ $t('games.homestead.hands.build') }}
          </button>
        </template>
      </details>
    </div>
  </section>

  <!-- 选中格详情:脱下 / 同部位候选换一件(不再点一下直接脱) -->
  <section v-if="selectedSlot" class="hs-doll-detail">
    <header class="hs-doll-detail-head">
      <b>{{ slotLabel(selectedSlot) }}</b>
      <button type="button" class="hs-mini" @click="selectedSlot = ''">{{ $t('common.close') }}</button>
    </header>
    <template v-if="selectedWorn">
      <p>
        <b :class="'is-' + selectedWorn.quality.toLowerCase()">{{ selectedWorn.name }}</b>
        · {{ $t('games.homestead.gear.powerShort', { n: selectedWorn.power }) }}
        <template v-if="selectedWorn.max">
          · {{ $t('games.homestead.gear.enhanceLevel', { n: selectedWorn.enhance, max: selectedWorn.max }) }}</template
        >
      </p>
      <p v-if="selectedWorn.affixText" class="hs-inst-affix">{{ selectedWorn.affixText }}</p>
      <p v-if="selectedWorn.attrsText" class="hs-inst-attrs">{{ selectedWorn.attrsText }}</p>
      <p v-if="selectedWorn.setName" class="hs-inst-set">{{ $t('games.homestead.gear.setOf', { name: selectedWorn.setName }) }}</p>
      <div class="hs-recipe-line">
        <button type="button" class="hs-mini is-danger" :disabled="busy" @click="takeOff">
          {{ $t('games.homestead.gear.takeOff') }}
        </button>
        <!-- 两只手都有武器时,选哪只当主攻手 -->
        <button v-if="isHandSlot && !handActive" type="button" class="hs-mini" :disabled="busy" @click="makeActiveHand">
          {{ $t('games.homestead.hands.select') }}
        </button>
      </div>
    </template>
    <p v-else class="hs-empty">{{ $t('games.homestead.slotEmpty') }}</p>
    <template v-if="candidates.length">
      <h4 class="hs-doll-detail-title">{{ $t('games.homestead.gear.mine') }}</h4>
      <div class="hs-filter">
        <button
          v-for="row in candidates"
          :key="row.id"
          type="button"
          class="hs-filter-chip"
          :disabled="busy || !row.canWear"
          @click="wearCandidate(row)"
        >
          {{ row.name }} · +{{ row.enhance }} · {{ $t('games.homestead.gear.powerShort', { n: row.power }) }}
        </button>
      </div>
    </template>
    <p v-else class="hs-empty">{{ $t('games.homestead.gear.mineEmpty') }}</p>
  </section>

  <!-- 随身行囊:食盒/水囊只放随身食水,不参与换装预设 -->
  <CarryDock
    v-if="carryBags.length"
    :bags="carryBags"
    :carryables="carryables"
    :auto-used-text="carryAutoText"
    :busy="busy"
    @pack="packCarry"
    @unpack="unpackCarry"
    @use="useCarry"
  />

  <details class="hs-loadouts" open>
    <summary>{{ $t('games.homestead.gear.loadouts') }}</summary>
    <h2 class="hs-pane-title">
      <em>
        {{
          loadoutRows.length >= loadoutMax
            ? $t('games.homestead.gear.loadoutCap', { n: loadoutMax })
            : $t('games.homestead.gear.loadoutUsed', { n: ownedLoadouts.length, max: loadoutMax })
        }}
      </em>
    </h2>
    <p class="hs-loadout-hint">{{ $t('games.homestead.gear.bindHint') }}</p>
    <div class="hs-loadout-list">
      <article
        v-for="row in visibleLoadouts"
        :key="row.index"
        class="hs-loadout"
        :class="{ 'is-locked': !row.owned, 'is-active': row.active }"
      >
        <header class="hs-loadout-head">
          <b>{{ $t('games.homestead.gear.loadoutN', { n: row.index }) }}</b>
          <span v-if="row.owned">{{ $t('games.homestead.gear.loadoutPieces', { n: row.pieces }) }}</span>
          <span v-if="row.active" class="hs-loadout-on">{{ $t('games.homestead.gear.activeNow') }}</span>
        </header>
        <template v-if="row.owned">
          <input
            :value="loadoutNames[row.index]"
            @input="setLoadoutName(row.index, $event.target.value)"
            class="hs-loadout-name"
            type="text"
            maxlength="24"
            :placeholder="$t('games.homestead.gear.loadoutName')"
          />
          <div class="hs-loadout-acts">
            <button type="button" class="hs-mini" :disabled="busy" @click="saveLoadout(row.index)">
              {{ $t('games.homestead.gear.loadoutSave') }}
            </button>
            <button type="button" class="hs-mini is-main" :disabled="busy || !row.pieces" @click="applyLoadout(row.index)">
              {{ $t('games.homestead.gear.loadoutApply') }}
            </button>
          </div>
          <label class="hs-loadout-bind">
            <span>{{ $t('games.homestead.gear.bind') }}</span>
            <select :value="row.boundSkill || ''" :disabled="busy" @change="bindLoadout(row.index, $event.target.value)">
              <option value="">{{ $t('games.homestead.gear.bindNone') }}</option>
              <option
                v-for="skill in skills"
                :key="skill.code"
                :value="skill.code"
                :disabled="boundBy(skill.code) && boundBy(skill.code) !== row.index"
              >
                {{ skill.name
                }}{{
                  boundBy(skill.code) && boundBy(skill.code) !== row.index
                    ? ' · ' + $t('games.homestead.gear.bindTaken', { n: boundBy(skill.code) })
                    : ''
                }}
              </option>
            </select>
          </label>
        </template>
        <template v-else>
          <p class="hs-empty">
            {{ $t('games.homestead.gear.loadoutLocked') }} · {{ $t('games.homestead.gear.loadoutBuy', { n: compact(row.price) }) }}
          </p>
          <button type="button" class="hs-mini is-main" :disabled="busy" @click="$emit('gotoShop')">
            {{ $t('games.homestead.gear.loadoutShop') }}
          </button>
          <p class="hs-loadout-hint">{{ $t('games.homestead.gear.loadoutStep') }}</p>
        </template>
      </article>
    </div>
  </details>

  <details class="hs-sets">
    <summary>{{ $t('games.homestead.gear.sets') }}</summary>
    <h2 class="hs-pane-title">
      <em>{{ $t('games.homestead.gear.setsHint') }}</em>
    </h2>
    <div class="hs-set-grid">
      <article v-for="row in setRows" :key="row.code" class="hs-set" :class="{ 'is-on': row.pieces > 0 }">
        <header class="hs-set-head">
          <b>{{ row.name }}</b>
          <span>{{ $t('games.homestead.gear.setPieces', { n: row.pieces }) }}</span>
        </header>
        <!-- 加冕:穿够九件后一次性投入,该套档位换成 3/6/9、效果 ×1.5、磨损阈值 ×2 -->
        <p v-if="row.crowned" class="hs-set-crown">{{ $t('games.homestead.gear.crowned') }}</p>
        <div v-else-if="row.canCrown" class="hs-set-crown-act">
          <p class="hs-set-crown-cost">{{ crownSetCostText }}</p>
          <button type="button" class="hs-mini is-main" :disabled="busy || !row.crownOk" @click="crownSet(row)">
            {{ $t('games.homestead.gear.crownSet') }}
          </button>
        </div>
        <p v-else-if="row.pieces > 0" class="hs-set-crown-cost">
          {{ $t('games.homestead.gear.crownNeed', { n: crownMeta.setPieces, have: row.pieces }) }}
        </p>
        <p v-for="step in row.steps" :key="step.pieces" class="hs-set-step" :class="{ 'is-on': step.active }">
          <i>{{ step.pieces }}</i>
          <span>{{ step.text }}</span>
        </p>
      </article>
    </div>
  </details>

  <div class="hs-filter">
    <button type="button" class="hs-filter-chip" :class="{ 'is-on': filterFamily === 'ALL' }" @click="$emit('update:filterFamily', 'ALL')">
      {{ $t('games.homestead.gear.all') }}
    </button>
    <button
      v-for="family in gearFamilies"
      :key="family"
      type="button"
      class="hs-filter-chip"
      :class="{ 'is-on': filterFamily === family }"
      @click="$emit('update:filterFamily', family)"
    >
      {{ slotName(family) }}
    </button>
  </div>

  <div class="hs-gear">
    <h2 class="hs-pane-title">
      <span>{{ $t('games.homestead.gear.mine') }}</span>
      <em>{{ $t('games.homestead.gear.mineHint', { n: gearRows.length }) }}</em>
    </h2>
    <p v-if="!gearRows.length" class="hs-empty">{{ $t('games.homestead.gear.mineEmpty') }}</p>
    <div v-else class="hs-inst-grid">
      <article
        v-for="row in gearRows"
        :key="row.id"
        class="hs-inst"
        :class="['is-' + row.quality.toLowerCase(), { 'is-worn': !!row.wornSlot, 'is-locked': row.locked }]"
      >
        <header class="hs-inst-head">
          <b class="hs-inst-name">{{ row.name }}</b>
          <span class="hs-q" :class="'is-' + row.quality.toLowerCase()">{{ row.qualityText }}</span>
          <b class="hs-inst-power">{{ $t('games.homestead.gear.powerShort', { n: row.power }) }}</b>
        </header>
        <p class="hs-inst-meta">
          {{ row.slotName }} ·
          {{ row.max ? $t('games.homestead.gear.enhanceLevel', { n: row.enhance, max: row.max }) : $t('games.homestead.gear.noEnhance') }}
          <template v-if="row.wornText"> · {{ row.wornText }}</template>
          <template v-if="row.wornSlot"> · {{ $t('games.homestead.gear.wornIn', { slot: slotName(row.wornSlot) }) }}</template>
        </p>
        <p v-if="row.pending" role="status">{{ row.pending }}</p>
        <p v-if="row.bandOk === false">
          {{ $t('games.homestead.workshop.bandGate', { n: row.band, name: bandName(row.band) }) }}
        </p>
        <p v-if="row.affixText" class="hs-inst-affix">{{ row.affixText }}</p>
        <p v-if="row.attrsText" class="hs-inst-attrs">{{ row.attrsText }}</p>
        <p v-if="row.setName" class="hs-inst-set">{{ $t('games.homestead.gear.setOf', { name: row.setName }) }}</p>
        <p v-if="row.canReroll" class="hs-inst-cost">{{ rerollCostText }}</p>
        <p v-else-if="row.rerollHint" class="hs-inst-cost">{{ row.rerollHint }}</p>
        <p v-if="row.canRefine" class="hs-inst-cost">{{ refineCostText }}</p>
        <div class="hs-inst-acts">
          <button
            v-if="!row.ascendTop"
            type="button"
            class="hs-mini"
            :disabled="busy || !row.ascendBase"
            :title="row.ascendMaterials ? $t('games.homestead.enhance.ascendHint') : $t('games.homestead.enhance.ascendTaskHint')"
            @click="openAscend(row)"
          >
            {{ row.ascendMaterials ? $t('games.homestead.enhance.ascend') : $t('games.homestead.enhance.ascendTask') }}
          </button>
          <button
            type="button"
            class="hs-mini"
            :disabled="busy || (!row.wornSlot && (!row.canWear || row.mainBlocked))"
            @click="row.wornSlot ? unwearInstance(row) : wearGear(row)"
          >
            {{
              row.wornSlot
                ? $t('games.homestead.gear.takeOff')
                : row.weapon
                  ? $t('games.homestead.hands.wearMain')
                  : $t('games.homestead.gear.wear')
            }}
          </button>
          <button
            v-if="row.weapon && !row.twoHanded && row.wornSlot !== 'OFF_HAND'"
            type="button"
            class="hs-mini"
            :disabled="busy || !row.canWear || row.offBlocked"
            @click="wearGear(row, 'OFF_HAND')"
          >
            {{ $t('games.homestead.hands.wearOff') }}
          </button>
          <span v-if="row.twoHanded">{{ $t('games.homestead.hands.two') }}</span>
          <button type="button" class="hs-mini" :disabled="busy || !row.canReroll" @click="rerollGear(row)">
            {{ $t('games.homestead.gear.reroll') }}
          </button>
          <button type="button" class="hs-mini" :disabled="busy || !row.canRefine" :title="refineCostText" @click="refineGear(row)">
            {{ $t('games.homestead.gear.refine') }}
          </button>
          <button type="button" class="hs-mini" :disabled="busy || !!row.pending" @click="toggleLock(row)">
            {{ row.locked ? $t('games.homestead.gear.unlock') : $t('games.homestead.gear.lock') }}
          </button>
          <button
            type="button"
            class="hs-mini is-danger"
            :disabled="busy || !!row.wornSlot || row.locked || !!row.pending"
            :title="row.sellPrice > 0 ? $t('games.homestead.gear.sellPreview', { n: compact(row.sellPrice) }) : ''"
            @click="sellGear(row)"
          >
            {{ $t('games.homestead.gear.sell') }}
          </button>
          <button
            type="button"
            class="hs-mini is-danger"
            :disabled="busy || !!row.wornSlot || row.locked || !!row.pending"
            :title="row.dismantleText ? $t('games.homestead.gear.dismantlePreview', { list: row.dismantleText }) : ''"
            @click="dismantleGear(row)"
          >
            {{ $t('games.homestead.gear.dismantle') }}
          </button>
        </div>
        <!-- 升品:挑两件同部位同品质的垫子,花费由内容表下发 -->
        <div v-if="ascendPanel === row.id" class="hs-ascend">
          <p class="hs-ascend-cost">{{ ascendCostText }}</p>
          <button
            v-for="m in row.ascendCost?.materials || []"
            :key="m.item"
            type="button"
            class="hs-mini"
            @click="$emit('inspect', m.item)"
          >
            {{ itemName(m.item) }} ×{{ m.qty }}
          </button>
          <p v-if="row.ascendLack" class="hs-short">{{ $t('games.homestead.costLack', { list: row.ascendLack }) }}</p>
          <p v-if="row.ascendMaterials === 0">{{ $t('games.homestead.enhance.ascendTaskHint') }}</p>
          <template v-else>
            <p>{{ $t('games.homestead.enhance.ascendHint') }}</p>
            <p v-if="!ascendPads.length" class="hs-empty">{{ $t('games.homestead.enhance.ascendNone') }}</p>
            <div v-else class="hs-ascend-list">
              <button
                v-for="pad in ascendPads"
                :key="pad.id"
                type="button"
                class="hs-filter-chip"
                :class="{ 'is-on': ascendPick.includes(pad.id) }"
                :aria-pressed="ascendPick.includes(pad.id)"
                @click="togglePad(pad.id)"
              >
                {{ pad.name }} · +{{ pad.enhance }}
              </button>
            </div>
          </template>
          <div class="hs-ascend-acts">
            <button
              type="button"
              class="hs-mini is-main"
              :disabled="busy || !row.ascendReady || ascendPick.length !== row.ascendMaterials"
              @click="confirmAscend(row)"
            >
              {{ row.ascendMaterials ? $t('games.homestead.enhance.ascend') : $t('games.homestead.enhance.ascendTask') }}
            </button>
            <button type="button" class="hs-mini" @click="$emit('update:ascendPanel', 0)">
              {{ $t('common.cancel') }}
            </button>
          </div>
        </div>
      </article>
    </div>
  </div>

  <GearStatSheet
    v-model:open="statsOpen"
    v-model:skill="statsSkill"
    :loading="statsLoading"
    :sheet="statSheet"
    :skills="skills"
    :buff-rows="buffRows"
    :set-rows="setRows"
    :carry-bags="carryBags"
    :buildings="buildingRows"
  />
</template>

<script setup>
// 装备页:纸娃娃 14 格(工作视图把两只手换成工具)、选中格详情、随身行囊、
// 1–50 套换装预设(可绑技能自动换装)、套装(含加冕)、筛选与实例强化/洗练/分解。
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import CarryDock from '@/components/games/CarryDock.vue'
import GearStatSheet from './GearStatSheet.vue'
import { DOLL_SIDES, dollSlots } from '@/utils/games/homesteadDoll'
import { slotFamily } from '@/utils/games/homestead'

const { t, te } = useI18n()
/** 装备工艺档位名(T1 学徒…T9 宗师),档位只可能是 1/3/5/7/9 */
const bandName = (tier) => {
  const key = 'games.homestead.workshop.gearBand.T' + tier
  return te(key) ? t(key) : ''
}

const props = defineProps({
  itemName: { type: Function, required: true },
  attributeSummary: String,
  AUTO_FOCUS: { type: Array, default: () => [] },
  applyLoadout: Function,
  ascendCostText: String,
  ascendPads: { type: Array, default: () => [] },
  ascendPanel: Number,
  ascendPick: { type: Array, default: () => [] },
  autoWear: Function,
  bindLoadout: Function,
  buffRows: { type: Array, default: () => [] },
  buildingRows: { type: Array, default: () => [] },
  busy: Boolean,
  carryAutoText: String,
  carryBags: { type: Array, default: () => [] },
  carryables: { type: Array, default: () => [] },
  compact: { type: Function, required: true },
  confirmAscend: Function,
  craftWorkHand: Function,
  crownMeta: { type: Object, default: () => ({}) },
  crownSet: Function,
  crownSetCostText: String,
  dismantleGear: Function,
  filterFamily: { type: String, default: 'ALL' },
  gearFamilies: { type: Array, default: () => [] },
  gearInstRows: { type: Array, default: () => [] },
  gearRows: { type: Array, default: () => [] },
  loadoutMax: { type: Number, default: 50 },
  loadoutNames: { type: Object, default: () => ({}) },
  loadoutRows: { type: Array, default: () => [] },
  offhandRows: { type: Array, default: () => [] },
  openAscend: Function,
  openGearStats: Function,
  packCarry: Function,
  power: Number,
  refineCostText: String,
  refineGear: Function,
  rerollCostText: String,
  rerollGear: Function,
  saveLoadout: Function,
  selectHand: Function,
  sellGear: Function,
  sellTotal: Object,
  setLoadoutName: Function,
  setRows: { type: Array, default: () => [] },
  skills: { type: Array, default: () => [] },
  slotName: { type: Function, required: true },
  slotRows: { type: Array, default: () => [] },
  statSheet: Object,
  statsLoading: Boolean,
  toggleLock: Function,
  togglePad: Function,
  unpackCarry: Function,
  unwearInstance: Function,
  useCarry: Function,
  wearGear: Function,
  workHands: { type: Object, default: () => ({}) },
})
defineEmits(['update:filterFamily', 'update:ascendPanel', 'inspect', 'gotoShop'])

// 工作视图:两只手看工具与副手;战斗视图:两只手看武器实例
const view = ref('combat')
const handOpen = ref(false)
const selectedSlot = ref('')
const statsOpen = ref(false)
const statsSkill = ref('')

const byCode = computed(() => new Map((props.slotRows || []).map((row) => [row.code, row])))
const dollRow = (code) => byCode.value.get(code) || { code, name: props.slotName ? props.slotName(code) : code, gear: null }
const leftSlots = computed(() => dollSlots(DOLL_SIDES.LEFT).map((slot) => dollRow(slot.code)))
const rightSlots = computed(() => dollSlots(DOLL_SIDES.RIGHT).map((slot) => dollRow(slot.code)))
const bottomSlots = computed(() => dollSlots(DOLL_SIDES.BOTTOM).map((slot) => dollRow(slot.code)))

const slotLabel = (code) => props.slotName(code)

/** 两只手:选中主手/副手格时可以切主攻手,其余格没有这个概念 */
const isHandSlot = computed(() => selectedSlot.value === 'WEAPON' || selectedSlot.value === 'OFF_HAND')
const handActive = computed(() => !!byCode.value.get(selectedSlot.value)?.active)
const makeActiveHand = () => {
  if (!isHandSlot.value) return
  props.selectHand?.(selectedSlot.value)
}

/** 选中格里那件实例的完整行(纸娃娃只带 id/名字/战力,详情要词缀/属性/套装) */
const selectedWorn = computed(() => {
  const slot = byCode.value.get(selectedSlot.value)
  if (!slot?.gear) return null
  return props.gearInstRows.find((row) => row.id === slot.gear.id) || null
})

/** 同部位候选:没穿、没有在途升品,按战力降序只亮前 8 件 */
const candidates = computed(() => {
  if (!selectedSlot.value) return []
  const family = slotFamily(selectedSlot.value)
  return props.gearInstRows
    .filter((row) => row.family === family && !row.wornSlot && !row.pending)
    .sort((a, b) => b.power - a.power || a.id - b.id)
    .slice(0, 8)
})

function takeOff() {
  const slot = byCode.value.get(selectedSlot.value)
  if (!slot?.gear) return
  const row = props.unwearInstance && props.gearInstRows.find((one) => one.id === slot.gear.id)
  if (row) props.unwearInstance(row)
}

function wearCandidate(row) {
  // 候选是武器时,副手格统一走 OFF_HAND,其余按蓝本自身部位
  props.wearGear(row, selectedSlot.value === 'OFF_HAND' ? 'OFF_HAND' : undefined)
  selectedSlot.value = ''
}

// 预设列表只渲染「已拥有 + 下一条待解锁」,50 位也不会一次铺满
const ownedLoadouts = computed(() => props.loadoutRows.filter((row) => row.owned))
const visibleLoadouts = computed(() => {
  const owned = ownedLoadouts.value
  const next = props.loadoutRows.find((row) => !row.owned)
  return next ? [...owned, next] : owned
})
const boundBy = (skill) => ownedLoadouts.value.find((row) => row.boundSkill === skill)?.index || 0

function openSheet() {
  statsOpen.value = true
  props.openGearStats?.(statsSkill.value)
}
watch(statsSkill, (skill) => {
  if (statsOpen.value) props.openGearStats?.(skill)
})
</script>
