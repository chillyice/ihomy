<template>
  <div class="hs-gear-page">
    <div class="hs-gear-layout">
      <section class="hs-gear-equipped">
        <header class="hs-gear-bar">
          <h2 class="hs-doll-title">{{ $t('games.homestead.hands.title') }}</h2>
          <button type="button" class="hs-mini" @click="openSheet">{{ $t('games.homestead.gear.statsOpen') }}</button>
        </header>
        <div class="hs-loadout-preview" :class="{ 'is-trying': trialPiece }">
          <div class="hs-loadout-character">
            <CharacterEditor />
            <HomesteadCharacter :tiles="previewTiles" />
          </div>
          <section v-if="trialPiece" ref="trialPanel" class="hs-trial-panel" tabindex="-1" :aria-label="$t('games.homestead.gear.tryOn')">
            <b>{{ $t('games.homestead.gear.tryOn') }} · {{ gearLabel(trialPiece) }}</b>
            <select v-if="trialSlots.length > 1" v-model="trialSlot" :aria-label="$t('games.homestead.gear.trialSlot')">
              <option v-for="slot in trialSlots" :key="slot" :value="slot">{{ slotName(slot) }}</option>
            </select>
            <span>{{
              $t('games.homestead.gear.trialAgainst', {
                slot: slotName(trialSlot),
                item: gearLabel(trialCurrent) || trialTile?.tool?.name || $t('games.homestead.slotEmpty'),
              })
            }}</span>
            <span v-if="trialPiece.workText" class="gear-work">{{ trialPiece.workText }}</span>
            <span v-if="wearRequirement(trialPiece)" class="hs-short" role="status">{{ wearRequirement(trialPiece) }}</span>
            <div class="hs-filter">
              <button
                v-if="trialPiece.bandOk === false"
                type="button"
                class="hs-mini is-main"
                @click="emit('study', trialPiece, trialSlot)"
              >
                {{ $t('games.homestead.compareGear.study', { tier: trialPiece.band }) }} ↗
              </button>
              <button
                v-if="trialPiece.bandOk && trialPiece.levelOk"
                type="button"
                class="hs-mini"
                :disabled="busy || !trialPiece.canWear || !trialSlots.includes(trialSlot)"
                @click="confirmTrial"
              >
                {{ $t('games.homestead.gear.confirmTrial') }}
              </button>
              <button type="button" class="hs-mini" :disabled="busy" @click="endTrial">{{ $t('common.cancel') }}</button>
              <button type="button" class="hs-mini" @click="inspectPiece(trialPiece, trialSlot)">
                {{ $t('games.homestead.gear.trialDetails') }}
              </button>
            </div>
          </section>
          <div v-else class="hs-doll-board">
            <button
              v-for="slot in tiles"
              :key="slot.code"
              type="button"
              class="hs-doll-slot"
              :data-hs-item="slot.item || slot.tool ? slot.artCode : undefined"
              :class="{ 'is-filled': slot.item || slot.tool, 'is-reserved': slot.reserved }"
              :style="{ gridRow: slot.row, gridColumn: slot.col }"
              :aria-pressed="selectedSlot === slot.code"
              :aria-label="slot.description"
              :title="slot.description"
              @click="pickSlot(slot)"
            >
              <b v-if="slot.enhance > 0" class="hs-doll-level">+{{ slot.enhance }}</b>
              <span v-if="slot.active" class="hs-doll-active" aria-hidden="true">◆</span>
              <GearIcon
                v-if="slot.item || slot.reserved || slot.tool"
                class="hs-doll-icon"
                :code="slot.artCode"
                :tier="slot.tool?.tier"
                :fallback="slot.reserved ? '🔒' : slot.item ? slot.icon : slot.tool.icon"
              />
              <span class="hs-doll-name" :class="slot.quality && 'is-' + slot.quality.toLowerCase()">{{ slot.name }}</span>
            </button>

            <!-- 食盒/水囊是装备:没穿上时纸娃娃只留虚线空槽,穿上了才显示袋子的图标与格数 -->
            <button
              v-for="bag in bagTiles"
              :key="bag.bag"
              type="button"
              class="hs-doll-slot hs-bag-tile"
              :data-hs-item="bag.cap ? (bag.bag === 'DRINK' ? 'WATER_SKIN' : 'LUNCHBOX') : undefined"
              :class="{ 'is-filled': bag.cap > 0 }"
              :style="{ gridRow: bag.row, gridColumn: bag.col }"
              :aria-label="
                bag.label +
                ' · ' +
                (bag.cap ? $t('games.homestead.carry.slots', { n: bag.slots.length, max: bag.cap }) : $t('games.homestead.slotEmpty'))
              "
              aria-haspopup="dialog"
              @click="bag.gearId ? inspectBag(bag.gearId) : (bagCode = bag.bag)"
            >
              <small v-if="bag.cap" class="hs-bag-count">{{ bag.slots.length + '/' + bag.cap }}</small>
              <GearIcon v-if="bag.cap" class="hs-doll-icon" :code="bag.bag === 'DRINK' ? 'WATER_SKIN' : 'LUNCHBOX'" :fallback="bag.icon" />
              <span class="hs-doll-name">{{ bag.label }}</span>
            </button>
          </div>
        </div>
        <div class="hs-gear-power">
          <b><StatIcon code="powerBp" :size="16" /> {{ $t('games.homestead.gear.powerNow', { n: power }) }}</b>
          <span v-for="stat in attributeSummary" :key="stat.id" class="hs-power-chip">
            <small><StatIcon :code="stat.id" :size="15" /> {{ stat.label }}</small
            ><b>+{{ stat.text }}</b>
          </span>
        </div>
        <GearComparison
          v-if="trialPiece"
          :candidate="trialPiece"
          :current="trialCurrent"
          :slot-code="trialSlot"
          :tool="trialTile?.tool"
          :skills="skills"
          :sets="setRows"
          :outfit="outfitKey"
        />
        <div class="hs-auto">
          <span class="hs-auto-label">{{ $t('games.homestead.gear.autoLabel') }}</span>
          <button
            v-for="focus in AUTO_FOCUS"
            :key="focus"
            type="button"
            class="hs-mini"
            :disabled="busy"
            :title="$t('games.homestead.gear.autoHint.' + focus)"
            @click="autoFocus = focus"
          >
            {{ $t('games.homestead.gear.auto.' + focus) }}
          </button>
        </div>

        <section v-if="selectedSlot" class="hs-doll-detail">
          <header class="hs-doll-detail-head">
            <b>{{ selectedTile?.name }}</b>
            <button type="button" class="hs-mini" @click="selectedSlot = ''">{{ $t('common.close') }}</button>
          </header>
          <p v-if="selectedTile?.reserved" class="hs-empty">{{ $t('games.homestead.hands.occupied') }}</p>
          <template v-if="isHandSlot && toolCandidates.length">
            <h4 class="hs-doll-detail-title">{{ $t('games.homestead.gear.toolMine') }}</h4>
            <div class="hs-filter">
              <button
                v-for="tool in toolCandidates"
                :key="tool.code"
                type="button"
                class="hs-filter-chip"
                :data-hs-item="tool.code"
                :disabled="busy || !(tool.tier || tool.rank)"
                @click="$emit('inspect', tool.code)"
              >
                <GearIcon :code="tool.code" :tier="tool.tier" :fallback="toolIcon(tool)" /> {{ tool.name }} ·
                {{ $t('games.homestead.toolTier', { n: tool.tier || tool.rank, max: tool.tier ? tool.max : 3 }) }}
              </button>
            </div>
          </template>
          <template v-if="candidates.length">
            <h4 class="hs-doll-detail-title">{{ $t('games.homestead.gear.mine') }}</h4>
            <div class="hs-filter slot-candidates">
              <button
                v-for="row in candidates"
                :key="row.id"
                type="button"
                class="hs-filter-chip is-candidate"
                :data-hs-item="row.code || undefined"
                :disabled="busy"
                @click="inspectPiece(row, selectedSlot)"
              >
                <span
                  >{{ gearLabel(row)
                  }}<template v-if="row.power">
                    · <StatIcon code="powerBp" :size="15" /> {{ $t('games.homestead.gear.powerShort', { n: row.power }) }}</template
                  ></span
                >
                <small v-if="row.workText" class="gear-work">{{ row.workText }}</small>
                <small v-if="wearRequirement(row)" class="hs-short">{{ wearRequirement(row) }}</small>
                <small v-if="row.attrsText" class="hs-candidate-attrs"><GearStatLine :stats="row.stats" :fallback="row.attrsText" /></small>
              </button>
            </div>
          </template>
          <p v-else-if="!selectedTile?.reserved" class="hs-empty">{{ $t('games.homestead.gear.mineEmpty') }}</p>
          <div v-if="selectedSlot === 'OFF_HAND'" class="hs-hand-recipes">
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
                <button class="hs-mini" type="button" :disabled="busy || queueFull || !row.ready" @click="craftWorkHand(row, true)">
                  {{ $t('games.homestead.queue.add') }}
                </button>
              </template>
            </details>
          </div>
        </section>
      </section>
      <section class="hs-gear-storage">
        <nav class="hs-gear-tabs" :aria-label="$t('games.homestead.category.GEAR')">
          <button
            v-for="key in ['mine', 'loadouts', 'sets']"
            :key="key"
            type="button"
            class="hs-filter-chip"
            :class="{ 'is-on': panel === key }"
            :aria-pressed="panel === key"
            @click="panel = key"
          >
            {{ $t('games.homestead.gear.' + key) }}
          </button>
        </nav>
        <section v-if="panel === 'loadouts'" class="hs-loadouts">
          <h2 class="hs-pane-title">
            <em>
              {{
                loadoutRows.length >= loadoutMax
                  ? $t('games.homestead.gear.loadoutCap', { n: loadoutMax })
                  : $t('games.homestead.gear.loadoutUsed', { n: loadoutRows.length, max: loadoutMax })
              }}
            </em>
          </h2>
          <p class="hs-loadout-hint">{{ $t('games.homestead.gear.loadoutsHint', { n: loadoutFree }) }}</p>
          <p v-if="!loadoutRows.length" class="hs-empty">{{ $t('games.homestead.gear.loadoutEmptyHint') }}</p>
          <div class="hs-loadout-list">
            <article v-for="row in loadoutRows" :key="row.index" class="hs-loadout">
              <header class="hs-loadout-head">
                <b>{{ $t('games.homestead.gear.loadoutN', { n: row.index }) }}</b>
                <span>{{ $t('games.homestead.gear.loadoutPieces', { n: row.pieces }) }}</span>
              </header>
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
                <button type="button" class="hs-mini" :disabled="busy || !row.pieces" @click="previewPreset = row.index">
                  {{ $t('games.homestead.compareGear.comparePreset') }}
                </button>
                <button type="button" class="hs-mini is-main" :disabled="busy || !row.pieces" @click="applyLoadout(row.index)">
                  {{ $t('games.homestead.gear.loadoutApply') }}
                </button>
              </div>
            </article>
          </div>
          <div v-if="loadoutNext" class="hs-loadout-acts">
            <button type="button" class="hs-mini is-main" :disabled="busy" @click="createLoadout()">
              {{ $t('games.homestead.gear.loadoutNew') }}
            </button>
            <span v-if="loadoutNext.price > 0" class="hs-loadout-hint">
              {{ $t('games.homestead.gear.loadoutNewCost', { n: loadoutNext.index, price: compact(loadoutNext.price) }) }}
            </span>
          </div>
          <p v-else class="hs-loadout-hint">{{ $t('games.homestead.gear.loadoutCap', { n: loadoutMax }) }}</p>
        </section>

        <section v-else-if="panel === 'sets'" class="hs-sets">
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
              <p v-else-if="row.pieces > 0 && row.steps.some((step) => step.pieces === 9)" class="hs-set-crown-cost">
                {{ $t('games.homestead.gear.crownNeed', { n: crownMeta.setPieces, have: row.pieces }) }}
              </p>
              <p class="hs-set-crown-cost">{{ art(row.code + '.d') }}</p>
              <p v-if="row.code === 'BASTION' || row.code === 'RAMPART'" class="hs-set-crown-cost">{{ art('anger') }}</p>
              <p v-for="step in row.steps" :key="step.pieces" class="hs-set-step" :class="{ 'is-on': step.active }">
                <i>{{ step.pieces }}</i>
                <span>{{ step.text }}</span>
              </p>
            </article>
          </div>
        </section>

        <section v-else class="hs-gear-stock">
          <header class="hs-gear-bar stock-filters" :class="{ 'has-material': materialOptions.length }">
            <select v-model="gearUse" :aria-label="$t('games.homestead.remake.gearUse')">
              <option v-for="value in ['ALL', 'LIFE', 'COMBAT', 'BOTH']" :key="value" :value="value">
                {{ $t('games.homestead.remake.gearUses.' + value) }}
              </option>
            </select>
            <select
              :value="filterFamily"
              :aria-label="$t('games.homestead.gear.all')"
              @change="$emit('update:filterFamily', $event.target.value)"
            >
              <option value="ALL">{{ $t('games.homestead.gear.all') }}</option>
              <option v-for="family in gearFamilies" :key="family" :value="family">{{ slotName(family) }}</option>
            </select>
            <select
              :value="filterSchool"
              :aria-label="$t('games.homestead.gear.school')"
              @change="$emit('update:filterSchool', $event.target.value)"
            >
              <option value="ALL">{{ $t('games.homestead.gear.schoolAll') }}</option>
              <option v-for="school in gearSchools" :key="school" :value="school">
                {{ $t('games.homestead.school.' + school) }}
              </option>
            </select>
            <!-- 材质筛选:同格主材版/特产版是两件独立蓝本,按材质挑能直接对比两版 -->
            <select v-if="materialOptions.length" v-model="materialPick" :aria-label="$t('games.homestead.gear.material')">
              <option value="ALL">{{ $t('games.homestead.gear.materialAll') }}</option>
              <option v-for="option in materialOptions" :key="option.code" :value="option.code">{{ option.name }}</option>
            </select>
          </header>
          <div class="stock-count">
            <small>{{ $t('games.homestead.gear.mineHint', { n: stockPieces.length + stockTools.length }) }}</small>
            <button type="button" class="hs-mini" v-if="hasFilters" @click="resetFilters">
              {{ $t('games.homestead.compareGear.reset') }}
            </button>
            <p v-if="sellTotal?.count && !hasFilters" class="hs-stock-value" :title="$t('games.homestead.gear.sellTotalHint')">
              {{ $t('games.homestead.gear.sellTotal', { n: sellTotal.count, coins: compact(sellTotal.coins) }) }}
            </p>
          </div>
          <!-- 工具也是装备:和武器、各部位装备同在一张清单里,按穿戴槽分组 -->
          <p v-if="!inventoryGroups.length && !stockTools.length" class="hs-empty">
            {{ $t(hasFilters ? 'games.homestead.compareGear.empty' : 'games.homestead.gear.mineEmpty') }}
          </p>
          <div v-else class="hs-stock-groups">
            <section v-if="stockTools.length">
              <h4>
                {{ $t('games.homestead.gear.tools') }}
                <small>{{ stockTools.length }}/{{ toolRows.length + offhandRows.length }}</small>
              </h4>
              <div class="hs-stock-grid">
                <button
                  v-for="tool in stockTools"
                  :key="tool.code"
                  type="button"
                  class="hs-doll-slot is-filled"
                  :data-hs-item="tool.code"
                  aria-haspopup="dialog"
                  :title="toolTitle(tool)"
                  @click="$emit('inspect', tool.code)"
                >
                  <b class="hs-doll-level">{{ tool.tierText }}</b>
                  <span
                    v-if="tool.wornSlot"
                    class="hs-doll-active"
                    :aria-label="$t('games.homestead.gear.wornIn', { slot: toolSlotName(tool) })"
                    >✓</span
                  >
                  <GearIcon class="hs-doll-icon" :code="tool.code" :tier="tool.tier" :fallback="tool.icon" />
                  <span class="hs-stock-name hs-doll-name">{{ tool.name }}</span>
                </button>
              </div>
            </section>
            <section v-for="[group, pieces] in inventoryGroups" :key="group">
              <h4>
                {{ groupTitle(group, pieces) }} <small>{{ pieces.length }}</small>
              </h4>
              <div class="hs-stock-grid hs-piece-grid">
                <button
                  v-for="piece in pieces"
                  :key="piece.id"
                  type="button"
                  class="hs-doll-slot is-filled"
                  :data-hs-item="piece.code"
                  aria-haspopup="dialog"
                  :title="pieceTitle(piece)"
                  :aria-label="pieceTitle(piece)"
                  :aria-pressed="piece.id === trialPiece?.id"
                  @click="inspectPiece(piece)"
                >
                  <b v-if="piece.carryTier" class="hs-doll-level">T{{ piece.carryTier }}</b>
                  <b v-else-if="piece.enhance" class="hs-doll-level">+{{ piece.enhance }}</b>
                  <span
                    v-if="piece.wornSlot"
                    class="hs-doll-active"
                    :aria-label="$t('games.homestead.gear.wornIn', { slot: slotName(piece.wornSlot) })"
                    >✓</span
                  >
                  <GearIcon class="hs-doll-icon" :code="piece.code" :fallback="inventoryIcon(piece)" />
                  <span class="hs-stock-name hs-doll-name" :class="'is-' + piece.quality.toLowerCase()">{{ piece.name }}</span>
                  <small class="gear-badge" :class="{ 'is-busy': piece.pending || piece.reservedForMerge }">{{ stockBadge(piece) }}</small>
                </button>
              </div>
            </section>
          </div>
        </section>
      </section>
    </div>
  </div>
  <ActionDialog :model-value="!!openBag" :title="openBag?.label || $t('games.homestead.carry.title')" @update:model-value="bagCode = ''">
    <CarryDock
      v-if="openBag"
      :bag="openBag"
      :initial-item="packItem"
      :key="openBag.bag + packItem"
      :carryables="carryables"
      :auto-used-text="carryAutoText"
      :busy="busy"
      @pack="packCarry"
      @inspect="$emit('inspect', $event)"
    />
    <button v-if="openBag?.gearId" type="button" class="hs-mini" @click="inspectBag(openBag.gearId)">
      {{ $t('games.homestead.carry.inspectGear') }}
    </button>
  </ActionDialog>
  <GearSuggestion
    v-model="autoFocus"
    v-model:preset="previewPreset"
    :apply-preset="applyLoadout"
    :skills="skills"
    :work-skill="workSkill"
    :outfit="outfitKey"
    :pieces="gearInstRows"
    :tools="ownedTools"
    :slot-name="slotName"
    :sets="setRows"
    :busy="busy"
    :apply="autoWear"
    @applied="endTrial"
  />
  <GearStatSheet
    v-model:open="statsOpen"
    v-model:skill="statsSkill"
    :loading="statsLoading"
    :sheet="statSheet"
    :providers="bonusProviderNames"
    :skills="skills"
    :buff-rows="buffRows"
    :set-rows="setRows"
    :carry-bags="carryBags"
    :buildings="buildingRows"
  />
</template>

<script setup>
// 装备页:纸娃娃 14 格、空位候选、随身行囊、
// 1–50 套换装预设(可绑技能自动换装)、套装(含加冕)、筛选与实例强化/洗练/分解。
import { computed, nextTick, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useArtText } from './artMessages'
import CarryDock from '@/components/games/CarryDock.vue'
import GearStatSheet from './GearStatSheet.vue'
import GearSuggestion from './GearSuggestion.vue'
import GearComparison from './GearComparison.vue'
import { matchesGearUse } from '@/utils/games/homesteadComparison'
import GearIcon from './GearIcon.vue'
import StatIcon from './StatIcon.vue'
import GearStatLine from './GearStatLine.vue'
import CharacterEditor from './CharacterEditor.vue'
import HomesteadCharacter from './HomesteadCharacter.vue'
import ActionDialog from './ActionDialog.vue'
import { DOLL_CARRY, DOLL_SLOTS, groupGearBySlot, offhandIcon } from '@/utils/games/homesteadDoll'
import { slotFamily } from '@/utils/games/homestead'
import { trialSlotsFor, wearRequirement as requirementFor } from './itemDetail'

const { t, te } = useI18n()
const art = useArtText()
const wearRequirement = (piece) => requirementFor(piece, t, te)

const props = defineProps({
  initialSlot: String,
  initialCarry: Object,
  initialTrial: Object,
  workSkill: String,
  workAction: String,
  attributeSummary: { type: Array, default: () => [] },
  AUTO_FOCUS: { type: Array, default: () => [] },
  applyLoadout: Function,
  bonusProviderNames: { type: Object, default: () => ({}) },
  autoWear: Function,
  buffRows: { type: Array, default: () => [] },
  buildingRows: { type: Array, default: () => [] },
  busy: Boolean,
  carryAutoText: String,
  carryBags: { type: Array, default: () => [] },
  carryables: { type: Array, default: () => [] },
  compact: { type: Function, required: true },
  craftWorkHand: Function,
  createLoadout: Function,
  crownMeta: { type: Object, default: () => ({}) },
  crownSet: Function,
  crownSetCostText: String,
  /** 队列满了:「加入队列」按不动 */
  queueFull: Boolean,
  filterFamily: { type: String, default: 'ALL' },
  filterSchool: { type: String, default: 'ALL' },
  gearFamilies: { type: Array, default: () => [] },
  gearSchools: { type: Array, default: () => [] },
  gearInstRows: { type: Array, default: () => [] },
  gearRows: { type: Array, default: () => [] },
  loadoutFree: { type: Number, default: 2 },
  loadoutMax: { type: Number, default: 50 },
  loadoutNames: { type: Object, default: () => ({}) },
  loadoutNext: { type: Object, default: null },
  loadoutRows: { type: Array, default: () => [] },
  offhandRows: { type: Array, default: () => [] },
  openGearStats: Function,
  packCarry: Function,
  power: Number,
  saveLoadout: Function,
  sellTotal: Object,
  setLoadoutName: Function,
  setRows: { type: Array, default: () => [] },
  skills: { type: Array, default: () => [] },
  slotName: { type: Function, required: true },
  slotRows: { type: Array, default: () => [] },
  statSheet: Object,
  statsLoading: Boolean,
  toolRows: { type: Array, default: () => [] },
  wearGear: Function,
  workHands: { type: Object, default: () => ({}) },
})
const emit = defineEmits(['update:filterFamily', 'update:filterSchool', 'inspect', 'study'])

const materialPick = ref('ALL')
// 材质选项取全量实例(不受部位/流派筛选影响),选中后只筛下面的背包清单;行囊/任务件没有材质,自然不出现
const materialOptions = computed(() => {
  const names = new Map()
  for (const row of props.gearInstRows) {
    if (!row.material) continue
    if (!names.has(row.material)) names.set(row.material, row.materialName || row.material)
  }
  return [...names]
    .map(([code, name]) => ({ code, name }))
    .sort((a, b) => (a.name < b.name ? -1 : a.name > b.name ? 1 : a.code < b.code ? -1 : a.code > b.code ? 1 : 0))
})
const gearUse = ref('ALL')
const hasFilters = computed(
  () => gearUse.value !== 'ALL' || materialPick.value !== 'ALL' || props.filterFamily !== 'ALL' || props.filterSchool !== 'ALL',
)
function resetFilters() {
  gearUse.value = 'ALL'
  materialPick.value = 'ALL'
  emit('update:filterFamily', 'ALL')
  emit('update:filterSchool', 'ALL')
}
const stockPieces = computed(() =>
  props.gearRows.filter(
    (row) => (materialPick.value === 'ALL' || row.material === materialPick.value) && matchesGearUse(row, gearUse.value),
  ),
)
const inventoryGroups = computed(() => groupGearBySlot(stockPieces.value))
const stockTools = computed(() =>
  ['COMBAT', 'BOTH'].includes(gearUse.value) ||
  materialPick.value !== 'ALL' ||
  props.filterSchool !== 'ALL' ||
  !['WEAPON', 'ALL'].includes(props.filterFamily)
    ? []
    : ownedTools.value,
)
const selectedSlot = ref(props.initialSlot || '')
const panel = ref('mine')
const bagCode = ref('')
const packItem = ref('')
watch(
  () => props.initialCarry,
  (focus) => {
    if (!focus) return
    bagCode.value = focus.bag
    packItem.value = focus.item
  },
  { immediate: true },
)
watch(bagCode, (code) => {
  if (!code) packItem.value = ''
})
// 食盒/水囊槽常驻在纸娃娃上:没穿容器就只留虚线空槽,穿上了才显示格数与内容
const bagTiles = computed(() => props.carryBags.map((bag) => ({ ...DOLL_CARRY.find((layout) => layout.bag === bag.bag), ...bag })))
const openBag = computed(() => bagTiles.value.find((bag) => bag.bag === bagCode.value))
// 工具不分实例:每个技能一把/每门手艺一件,阶数就是持有状态。主手工具与副手工具同在「工具」一组
const toolIcon = (tool) => (tool.skill ? props.skills.find((row) => row.code === tool.skill)?.icon : offhandIcon(tool.code)) || '🛠️'
const ownedTools = computed(() => [
  ...(props.toolRows || [])
    .filter((tool) => Number(tool.tier) > 0)
    .map((tool) => ({
      code: tool.code,
      name: tool.name,
      icon: toolIcon(tool),
      slot: 'WEAPON',
      tier: tool.tier,
      max: tool.max,
      tierText: 'T' + tool.tier,
      wornSlot: tool.wornSlot || '',
      tool,
      offhand: null,
    })),
  ...(props.offhandRows || [])
    .filter((row) => Number(row.rank) > 0)
    .map((row) => ({
      code: row.code,
      name: row.name,
      icon: offhandIcon(row.code),
      slot: 'OFF_HAND',
      tier: row.rank,
      max: 3,
      tierText: 'T' + row.rank,
      wornSlot: row.wornSlot || '',
      tool: null,
      offhand: row,
    })),
])
/** 工具也是装备:主手格能穿技能工具(16 把),副手格能穿三门手艺工具(3 把) */
const toolCandidates = computed(() => {
  if (selectedSlot.value === 'WEAPON') return (props.toolRows || []).filter((tool) => Number(tool.tier) > 0)
  if (selectedSlot.value === 'OFF_HAND') return (props.offhandRows || []).filter((row) => Number(row.rank) > 0)
  return []
})
/** 工具也是装备,只能穿主手或副手 */
const toolSlotName = (tool) => t(tool.slot === 'OFF_HAND' ? 'games.homestead.slot.OFF_HAND' : 'games.homestead.hands.main')
const toolTitle = (tool) =>
  [
    tool.name,
    tool.tierText,
    t('games.homestead.gear.slotOnly', { slot: toolSlotName(tool) }),
    // 工具的具体属性就是工作加成(速度/经验/多收/稀有),副手是它自己的加成
    tool.tool?.effectText || tool.offhand?.bonusText,
  ]
    .filter(Boolean)
    .join(' · ')
/** 库存分组标题:工作线组显示「槽位 · 技能」,行囊两袋并组、任务三格并组,其余直接用穿戴槽名 */
const groupTitle = (group, pieces = []) => {
  const [family, line] = String(group).split(':')
  if (line) return [props.slotName(family), pieces.find((piece) => piece.lineName)?.lineName].filter(Boolean).join(' · ')
  return family === 'CARRY'
    ? t('games.homestead.gear.groups.bag')
    : family === 'TASK'
      ? t('games.homestead.gear.groups.quest')
      : family === 'OTHER'
        ? t('games.homestead.gear.groups.other')
        : props.slotName(family)
}
/** 一件装备只能进自己的槽:武器占主手/副手,行囊占食盒/水囊,其余按蓝本槽位 */
const itemSlotName = (piece) => {
  if (piece.family === 'WEAPON') return t(piece.twoHanded ? 'games.homestead.hands.main' : 'games.homestead.gear.slotWeapon')
  if (piece.family === 'BOX') return t('games.homestead.carry.box')
  if (piece.family === 'SKIN') return t('games.homestead.carry.skin')
  return props.slotName(piece.family)
}
// 食盒/水囊本身就是那个袋位,说"占位"比"装备到食盒"顺
const slotRule = (piece) =>
  t(piece.family === 'BOX' || piece.family === 'SKIN' ? 'games.homestead.gear.carryOnly' : 'games.homestead.gear.slotOnly', {
    slot: itemSlotName(piece),
  })
function stockBadge(piece) {
  if (piece.pending) return t('games.homestead.compareGear.upgrading')
  if (piece.reservedForMerge) return t('games.homestead.compareGear.reserved')
  if (piece.locked) return t('games.homestead.compareGear.locked')
  if (piece.auxName) return piece.qualityText + ' · ' + piece.auxName
  if (piece.workBadge && (piece.code.startsWith('WORK_') || !piece.power)) return piece.workBadge
  return piece.bagTiers || !piece.power ? piece.qualityText : t('games.homestead.gear.powerShort', { n: piece.power })
}
const pieceTitle = (piece) =>
  [
    piece.name,
    piece.materialName,
    piece.qualityText,
    piece.wornSlot && t('games.homestead.gear.wornIn', { slot: props.slotName(piece.wornSlot) }),
    piece.enhance > 0 && '+' + piece.enhance,
    piece.auxName,
    (piece.locked || piece.pending) && stockBadge(piece),
    slotRule(piece),
    piece.carryTier ? 'T' + piece.carryTier : t('games.homestead.gear.powerShort', { n: piece.power }),
    // 说明里带具体属性与词缀,不用先点开详情才能判断这件装备值不值得用
    piece.workText,
    piece.attrsText,
    !piece.attrsText && piece.combatAffixText,
    wearRequirement(piece),
  ]
    .filter(Boolean)
    .join(' · ')
function inspectPiece(piece, slot = '') {
  if (piece) emit('inspect', { code: piece.code, id: piece.id, slot })
}
function pickSlot(tile) {
  const slot = byCode.value.get(tile.code)
  if (slot?.gear) inspectPiece(slot.gear)
  else if (tile.tool) emit('inspect', tile.tool.code)
  else selectedSlot.value = tile.code
}
function inspectBag(id) {
  bagCode.value = ''
  inspectPiece(props.gearInstRows.find((piece) => piece.id === id))
}
const familyIcons = Object.fromEntries(DOLL_SLOTS.map((slot) => [slotFamily(slot.code), slot.icon]))
// 食盒/水囊本身没有穿戴格图标,从行囊两槽借
const carryIcons = Object.fromEntries(DOLL_CARRY.map((bag) => [bag.bag === 'FOOD' ? 'BOX' : 'SKIN', bag.icon]))
const inventoryIcon = (piece) => carryIcons[piece.family] || weaponIcons[piece.attackType] || familyIcons[piece.family] || '🏅'
const autoFocus = ref('')
const previewPreset = ref(0)
const statsOpen = ref(false)
const statsSkill = ref('')

const byCode = computed(() => new Map((props.slotRows || []).map((row) => [row.code, row])))
const weaponIcons = {
  THRUST: '🗡️',
  BASH: '🛡️',
  BLUNT: '🔨',
  SLASH: '⚔️',
  BOW: '🏹',
  CROSSBOW: '🏹',
  THROW: '🪃',
  METAL: '🪄',
  WOOD: '🪄',
  WATER: '🪄',
  FIRE: '🪄',
  EARTH: '🪄',
}
/** 手位穿着的工具的具体加成(主手读效果行,副手读自己的 bonusText) */
const toolEffectOf = (code) => {
  const main = (props.toolRows || []).find((row) => row.code === code)
  if (main) return main.effectText || ''
  return (props.offhandRows || []).find((row) => row.code === code)?.bonusText || ''
}
const tiles = computed(() =>
  DOLL_SLOTS.map((layout) => {
    const { code } = layout
    const slot = byCode.value.get(code)
    const name = slot?.name || (code === 'WEAPON' ? t('games.homestead.hands.main') : props.slotName(code))
    // 工具就是装备:格子里放的是穿在这格上的工具(武器与工具同格互斥)
    const tool = slot?.tool || null
    const item = slot?.gear?.name
    const enhance = item ? slot.gear.enhance : tool?.enhance
    const icon = weaponIcons[slot?.attackType] || layout.icon
    const active = slot?.active && !!item
    const reserved = slot?.reserved
    const attackType = slot?.attackType
    const quality = slot?.gear?.quality
    // 纸娃娃的说明也要带具体属性:实例行里有 attrsText/affixText
    const inst = slot?.gear ? props.gearInstRows.find((row) => row.id === slot.gear.id) : null
    const description = [
      name,
      item || (reserved && t('games.homestead.hands.occupied')) || (!tool && t('games.homestead.slotEmpty')),
      slot?.gear?.enhance > 0 && '+' + slot.gear.enhance,
      inst?.auxName,
      inst?.workText,
      inst?.attrsText,
      !inst?.attrsText && inst?.combatAffixText,
      tool?.name,
      tool?.enhance > 0 && '+' + tool.enhance,
      toolEffectOf(tool?.code),
      attackType && t('games.homestead.attackTypes.' + attackType),
      active && t('games.homestead.hands.selected'),
    ]
      .filter(Boolean)
      .join(' · ')
    return {
      ...layout,
      icon,
      artCode: reserved ? undefined : inst?.code || tool?.code,
      name,
      item,
      enhance,
      active,
      reserved,
      attackType,
      quality,
      description,
      tool,
    }
  }),
)
const selectedTile = computed(() => tiles.value.find((tile) => tile.code === selectedSlot.value))

/** 两只手:选中主手/副手格时可以切主攻手,其余格没有这个概念 */
const isHandSlot = computed(() => selectedSlot.value === 'WEAPON' || selectedSlot.value === 'OFF_HAND')
/** 同部位先列可穿的。生活装可能没有战力，不截断候选。 */
const candidates = computed(() => {
  if (!selectedSlot.value || selectedTile.value?.reserved) return []
  const family = slotFamily(selectedSlot.value)
  return props.gearInstRows
    .filter((row) => row.family === family && !row.wornSlot && !row.pending)
    .filter(
      (row) =>
        !row.twoHanded || (selectedSlot.value !== 'OFF_HAND' && !byCode.value.get('OFF_HAND')?.gear && !byCode.value.get('OFF_HAND')?.tool),
    )
    .sort((a, b) => Number(b.canWear) - Number(a.canWear) || b.power - a.power || a.id - b.id)
})

const trialId = ref(0)
const trialSlot = ref('')
const trialPanel = ref(null)
let trialTrigger
const trialPiece = computed(() => props.gearInstRows.find((row) => row.id === trialId.value && !row.wornSlot && !row.pending))
const trialSlots = computed(() => trialSlotsFor(trialPiece.value, tiles.value))
const trialTile = computed(() => tiles.value.find((tile) => tile.code === trialSlot.value))
const trialCurrent = computed(() => props.gearInstRows.find((row) => row.wornSlot === trialSlot.value && trialSlot.value))
const previewTiles = computed(() =>
  !trialPiece.value
    ? tiles.value
    : tiles.value.map((tile) =>
        tile.code === trialSlot.value
          ? {
              ...tile,
              item: trialPiece.value.name,
              artCode: trialPiece.value.code,
              quality: trialPiece.value.quality,
              enhance: trialPiece.value.enhance,
              attackType: trialPiece.value.attackType,
              tool: null,
            }
          : tile,
      ),
)
const gearLabel = (piece) =>
  piece ? [piece.name, piece.enhance ? '+' + piece.enhance : '', piece.qualityText, piece.auxName].filter(Boolean).join(' ') : ''
const outfitKey = computed(() =>
  props.gearInstRows
    .filter((g) => g.wornSlot)
    .map((g) => [g.wornSlot, g.id, g.enhance, g.attrsText, g.workText, g.power].join('/'))
    .concat(tiles.value.filter((tile) => tile.tool).map((tile) => [tile.code, tile.tool.code, tile.tool.tier, tile.tool.enhance].join('/')))
    .join('|'),
)
async function startTrial(piece, preferred) {
  const slots = trialSlotsFor(piece, tiles.value)
  if (!slots.length) return inspectPiece(piece)
  trialTrigger = document.activeElement
  const defaultSlot = piece.family === 'RING' ? slots.find((slot) => !byCode.value.get(slot)?.gear) : slots[0]
  trialSlot.value = slots.includes(preferred) ? preferred : defaultSlot || slots[0]
  trialId.value = piece.id
  await nextTick()
  trialPanel.value?.focus()
}
watch(
  () => props.initialTrial,
  (choice) => {
    const piece = choice && props.gearInstRows.find((row) => row.id === choice.id && !row.pending && !row.wornSlot)
    if (piece) startTrial(piece, choice.slot)
  },
  { immediate: true },
)
watch(
  () => props.initialSlot,
  (slot) => {
    selectedSlot.value = slot || ''
  },
)
function endTrial() {
  trialId.value = 0
  nextTick(() => trialTrigger?.focus())
}
watch(trialSlots, (slots) => {
  if (!trialId.value) return
  if (!slots.length) endTrial()
  else if (!slots.includes(trialSlot.value)) trialSlot.value = slots[0]
})
async function confirmTrial() {
  if (props.busy || !trialPiece.value?.canWear || !trialSlots.value.includes(trialSlot.value)) return
  const id = trialPiece.value.id
  if ((await props.wearGear(trialPiece.value, trialSlot.value)) && trialId.value === id) endTrial()
}

// 配装列表只出现建好的那几套;下一条的位置与价格由服务端算好

function openSheet() {
  statsOpen.value = true
  props.openGearStats?.(statsSkill.value)
}
watch([statsSkill, () => props.workAction, outfitKey], ([skill]) => {
  if (statsOpen.value) props.openGearStats?.(skill)
})
</script>

<style scoped>
.stock-filters.hs-gear-bar {
  display: grid;
  grid-template-columns: minmax(0, 1.15fr) minmax(0, 1fr) minmax(0, 1.15fr);
}
.stock-filters.has-material {
  grid-template-columns: repeat(auto-fit, minmax(min(46%, 112px), 1fr));
}
.stock-filters.hs-gear-bar select {
  max-width: 100%;
  width: 100%;
  min-height: 32px;
  font-size: 13px;
}
.stock-count {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 10px;
  align-items: center;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.stock-count small {
  font-size: inherit;
}
.hs-auto .hs-mini {
  min-height: 32px;
}
@media (max-width: 480px) {
  .hs-auto {
    display: grid;
    grid-template-columns: repeat(5, minmax(0, 1fr));
  }
  .hs-auto .hs-auto-label {
    grid-column: 1/-1;
    font-size: 12px;
  }
  .hs-auto .hs-mini {
    padding-inline: 1px;
    font-size: 12px;
    white-space: normal;
    overflow-wrap: anywhere;
  }
}
.hs-loadout-preview.is-trying {
  grid-template-columns: minmax(0, min(30%, 132px)) minmax(0, 1fr);
}
.hs-trial-panel {
  outline-offset: 3px;
}
.gear-work {
  color: var(--gs-accent);
  font-weight: 550;
}
.slot-candidates {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 165px), 1fr));
  gap: 6px;
  max-height: 320px;
  overflow-y: auto;
}
.slot-candidates .is-candidate {
  display: grid;
  align-content: start;
  justify-items: start;
  white-space: normal;
  text-align: start;
  gap: 3px;
  padding: 6px 8px;
  border-radius: 8px;
}
.slot-candidates small {
  display: block;
  font-size: 12px;
  overflow-wrap: anywhere;
}

/* 同名工装靠末尾的档次区分，背包保留第二行给型号。 */
.hs-stock-grid .hs-stock-name {
  white-space: normal;
  overflow-wrap: anywhere;
  line-height: 1.16;
  text-overflow: clip;
  max-height: 2.32em;
}
.hs-stock-grid .hs-doll-slot {
  min-height: 68px;
}
.hs-piece-grid {
  gap: 5px;
}
.hs-piece-grid .hs-doll-slot {
  width: 72px;
  flex: none;
  min-height: 80px;
  aspect-ratio: auto;
  grid-template-columns: minmax(0, 1fr);
  grid-template-rows: 28px 1fr auto;
  align-items: center;
  gap: 2px;
  padding: 4px 3px;
}
.gear-badge {
  line-height: 1.35;
  color: var(--color-text-secondary);
  white-space: normal;
  overflow-wrap: anywhere;
  font-size: 11px;
}
.gear-badge.is-busy {
  color: var(--gs-accent);
  font-weight: 600;
}
</style>
