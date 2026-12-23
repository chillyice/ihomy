<template>
  <PageHead :art="yardPageArt.GEAR" :title="$t('games.homestead.tabGear')" :desc="$t('games.homestead.pageDesc.GEAR')" />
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
            <ActorPreview :trying="!!trialPiece"><HomesteadCharacter :tiles="previewTiles" /></ActorPreview>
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
              :style="{ '--tile-border': tierColor(slot.tier), gridRow: slot.row, gridColumn: slot.col }"
              :aria-pressed="selectedSlot === slot.code"
              :aria-label="slot.description"
              :title="slot.description"
              @click="pickSlot(slot)"
            >
              <b v-if="slot.tier" class="hs-doll-level">{{ tierText(slot.tier) }}</b>
              <b v-if="slot.enhance > 0" class="hs-gear-enhance">+{{ slot.enhance }}</b>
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
              :style="{ '--tile-border': tierColor(bag.tier), gridRow: bag.row, gridColumn: bag.col }"
              :aria-label="
                bag.label +
                (bag.enhance > 0 ? ' +' + bag.enhance : '') +
                ' · ' +
                (bag.cap ? $t('games.homestead.carry.slots', { n: bag.slots.length, max: bag.cap }) : $t('games.homestead.slotEmpty'))
              "
              aria-haspopup="dialog"
              @click="bag.gearId ? inspectBag(bag.gearId) : (bagCode = bag.bag)"
            >
              <b v-if="bag.tier" class="hs-doll-level">{{ tierText(bag.tier) }}</b>
              <b v-if="bag.enhance > 0" class="hs-gear-enhance">+{{ bag.enhance }}</b>
              <small v-if="bag.cap" class="hs-bag-count">{{ bag.slots.length + '/' + bag.cap }}</small>
              <GearIcon v-if="bag.cap" class="hs-doll-icon" :code="bag.bag === 'DRINK' ? 'WATER_SKIN' : 'LUNCHBOX'" :fallback="bag.icon" />
              <span class="hs-doll-name">{{ bag.label }}</span>
            </button>
          </div>
        </div>
        <section v-if="selectedSlot" class="hs-doll-detail">
          <header class="hs-doll-detail-head">
            <b>{{ selectedTile?.name }}</b>
            <button type="button" class="hs-mini" @click="selectedSlot = ''">{{ $t('common.close') }}</button>
          </header>
          <p v-if="selectedTile?.gear" class="hs-doll-current">
            <button type="button" class="hs-mini" @click="inspectPiece(selectedTile.gear)">
              {{ $t('games.homestead.gear.worn') }} · {{ selectedTile.gear.name }}
            </button>
          </p>
          <p v-else-if="selectedTile?.tool" class="hs-doll-current">
            <button type="button" class="hs-mini" @click="$emit('inspect', selectedTile.tool.code)">
              {{ $t('games.homestead.gear.worn') }} · {{ selectedTile.tool.name }}
            </button>
          </p>
          <p v-if="selectedTile?.reserved" class="hs-empty">{{ $t('games.homestead.hands.occupied') }}</p>
          <template v-if="isHandSlot && toolCandidates.length">
            <h4 class="hs-doll-detail-title">{{ $t('games.homestead.gear.toolMine') }}</h4>
            <div class="hs-stock-grid hs-piece-grid slot-candidate-grid">
              <button
                v-for="tool in toolCandidates"
                :key="tool.code"
                type="button"
                class="hs-doll-slot is-filled slot-candidate"
                :style="{ '--tile-border': tierColor(tool.tier || tool.rank) }"
                data-hs-no-item-hover
                :class="{ 'is-disabled': toolDisabled(tool) }"
                :aria-disabled="toolDisabled(tool) || undefined"
                :aria-label="toolCandidateLabel(tool)"
                @click="equipTool(tool)"
                @pointerenter="startToolHover(tool, $event)"
                @pointerleave="closeSlotHover"
                @focus="startToolHover(tool, $event)"
                @blur="closeSlotHover"
              >
                <b v-if="tool.enhance > 0" class="hs-gear-enhance">+{{ tool.enhance }}</b>
                <b v-if="tool.tier || tool.rank" class="hs-doll-level">{{ tierText(tool.tier || tool.rank) }}</b>
                <span v-if="selectedTile?.tool?.code === tool.code" class="hs-doll-active" aria-hidden="true">✓</span>
                <GearIcon class="hs-doll-icon" :code="tool.code" :tier="tool.tier || tool.rank" :fallback="toolIcon(tool)" />
                <span class="hs-stock-name hs-doll-name">{{ tool.name }}</span>
                <small v-if="toolBlocked(tool)" class="gear-badge is-busy">{{ $t('games.homestead.compareGear.blockedOff') }}</small>
                <small v-else-if="tool.pending" class="gear-badge is-busy">{{ $t('games.homestead.compareGear.upgrading') }}</small>
              </button>
            </div>
          </template>
          <template v-if="candidates.length">
            <h4 class="hs-doll-detail-title">{{ $t('games.homestead.gear.mine') }}</h4>
            <div class="hs-stock-grid hs-piece-grid slot-candidate-grid">
              <button
                v-for="row in candidates"
                :key="row.id"
                type="button"
                class="hs-doll-slot is-filled slot-candidate"
                :style="{ '--tile-border': tierColor(row.carryTier || row.tier || row.band) }"
                data-hs-no-item-hover
                :class="{ 'is-disabled': gearDisabled(row) }"
                :aria-disabled="gearDisabled(row) || undefined"
                :aria-label="pieceTitle(row)"
                @click="equipGear(row)"
                @pointerenter="startGearHover(row, $event)"
                @pointerleave="closeSlotHover"
                @focus="startGearHover(row, $event)"
                @blur="closeSlotHover"
              >
                <b v-if="row.carryTier || row.tier || row.band" class="hs-doll-level">{{
                  tierText(row.carryTier || row.tier || row.band)
                }}</b>
                <b v-if="row.enhance > 0" class="hs-gear-enhance">+{{ row.enhance }}</b>
                <GearIcon class="hs-doll-icon" :code="row.code" :fallback="inventoryIcon(row)" />
                <span class="hs-stock-name hs-doll-name" :class="'is-' + row.quality.toLowerCase()">{{ row.name }}</span>
                <small class="gear-badge" :class="{ 'is-busy': !!gearRequirement(row) }">
                  {{ gearRequirement(row) || (row.power ? $t('games.homestead.gear.powerShort', { n: row.power }) : row.qualityText) }}
                </small>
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
          <p v-if="!inventoryGroups.length && !stockTools.length" class="hs-empty">
            {{ $t(hasFilters ? 'games.homestead.compareGear.empty' : 'games.homestead.gear.mineEmpty') }}
          </p>
          <div v-else>
            <GearInventoryGroup
              :rows="stockTools"
              :label="$t('games.homestead.bagSection.TOOL')"
              :describe="toolTitle"
              @inspect="$emit('inspect', $event)"
            />
            <GearInventoryGroup
              v-for="[category, pieces] in inventoryGroups"
              :key="category"
              :rows="pieces"
              :label="$t('games.homestead.gear.groups.' + category)"
              :selected-id="trialPiece?.id"
              :describe="pieceTitle"
              :fallback="inventoryIcon"
              @inspect="$emit('inspect', $event)"
            />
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
  <Teleport to=".hs-shell">
    <div v-if="hoverTarget && hoverCardData" ref="hoverCard" class="hs-slot-hover" role="tooltip" :style="hoverStyle">
      <header class="hs-slot-hover-head">
        <span class="hs-slot-hover-icon" aria-hidden="true">
          <GearIcon :code="hoverCardData.code" :tier="hoverCardData.tier" :fallback="hoverCardData.icon" />
        </span>
        <span class="hs-slot-hover-title">
          <strong>{{ hoverCardData.name }}</strong>
          <small class="hs-slot-hover-meta">{{ hoverCardData.meta.join(' · ') }}</small>
        </span>
      </header>
      <p v-if="hoverCardData.requirement" class="hs-slot-hover-short" role="status">{{ hoverCardData.requirement }}</p>
      <p v-if="hoverCardData.workText" class="hs-slot-hover-effect">{{ hoverCardData.workText }}</p>
      <p v-if="hoverCardData.attrsText" class="hs-slot-hover-attrs">
        <GearStatLine :stats="hoverCardData.stats" :fallback="hoverCardData.attrsText" />
      </p>
      <p v-if="hoverCardData.combatAffixText" class="hs-slot-hover-attrs">{{ hoverCardData.combatAffixText }}</p>
      <p v-if="hoverCardData.effectText" class="hs-slot-hover-attrs">{{ hoverCardData.effectText }}</p>
      <p v-if="hoverCardData.setName" class="hs-slot-hover-set">
        {{ $t('games.homestead.gear.setOf', { name: hoverCardData.setName }) }}
      </p>
      <section class="hs-slot-hover-compare">
        <h5>{{ $t('games.homestead.gear.trialAgainst', { slot: selectedTile?.name || '', item: slotCurrentName }) }}</h5>
        <p v-if="hoverLoading" class="hs-slot-hover-note">{{ $t('common.loading') }}</p>
        <p v-else-if="hoverFail" class="hs-slot-hover-note">{{ $t('games.homestead.compareGear.' + hoverFail) }}</p>
        <GearChanges v-else-if="hoverSnapshot" :snapshot="hoverSnapshot" :skills="skills" :sets="setRows" />
      </section>
    </div>
  </Teleport>
</template>

<script setup>
import PageHead from './PageHead.vue'
import { yardPageArt } from './yardPageArt'
// 装备页:纸娃娃 14 格、空位候选、随身行囊、
// 1–50 套换装预设(可绑技能自动换装)、套装(含加冕)、筛选与实例强化/洗练/分解。
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useArtText } from './artMessages'
import CarryDock from '@/components/games/CarryDock.vue'
import GearStatSheet from './GearStatSheet.vue'
import GearSuggestion from './GearSuggestion.vue'
import GearComparison from './GearComparison.vue'
import GearChanges from './GearChanges.vue'
import { matchesGearUse } from '@/utils/games/homesteadComparison'
import { homesteadApi } from '@/api'
import GearIcon from './GearIcon.vue'
import GearInventoryGroup from './GearInventoryGroup.vue'
import StatIcon from './StatIcon.vue'
import GearStatLine from './GearStatLine.vue'
import CharacterEditor from './CharacterEditor.vue'
import ActorPreview from './ActorPreview.vue'
import HomesteadCharacter from './HomesteadCharacter.vue'
import ActionDialog from './ActionDialog.vue'
import { DOLL_CARRY, DOLL_SLOTS, groupGearByCategory, offhandIcon } from '@/utils/games/homesteadDoll'
import { tierLabel } from '@/utils/games/homesteadTier.js'
import { slotFamily } from '@/utils/games/homestead'
import { trialSlotsFor, wearRequirement as requirementFor } from './itemDetail'
import { hoverCardPlacement } from './itemHover'

const { t, te, locale } = useI18n()
const art = useArtText()
const tierColor = (tier) => (tier >= 1 && tier <= 9 ? `var(--tier-${tier})` : undefined)
const tierText = (tier) => tierLabel(tier, locale.value)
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
  wearTool: Function,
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
const inventoryGroups = computed(() => groupGearByCategory(stockPieces.value))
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
      enhance: tool.enhance,
      pending: tool.pending,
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
      pending: row.pending,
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
    tool.enhance > 0 && '+' + tool.enhance,
    tool.tierText,
    tool.wornSlot && t('games.homestead.gear.worn'),
    tool.pending && t('games.homestead.compareGear.upgrading'),
    t('games.homestead.gear.slotOnly', { slot: toolSlotName(tool) }),
    // 工具的具体属性就是工作加成(速度/经验/多收/稀有),副手是它自己的加成
    tool.tool?.effectText || tool.offhand?.bonusText,
  ]
    .filter(Boolean)
    .join(' · ')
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
const pieceTitle = (piece) =>
  [
    piece.name,
    piece.materialName,
    piece.qualityText,
    piece.wornSlot && t('games.homestead.gear.wornIn', { slot: props.slotName(piece.wornSlot) }),
    piece.enhance > 0 && '+' + piece.enhance,
    piece.auxName,
    piece.locked && t('games.homestead.compareGear.locked'),
    piece.pending && t('games.homestead.compareGear.upgrading'),
    piece.reservedForMerge && t('games.homestead.compareGear.reserved'),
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
  closeSlotHover()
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
    const tier = inst?.carryTier || inst?.tier || tool?.tier || tool?.rank || 0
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
      tier,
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
              tier: trialPiece.value.carryTier || trialPiece.value.tier || trialPiece.value.band,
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
const slotCurrent = computed(() => byCode.value.get(selectedSlot.value) || null)
const mainTwoHanded = computed(() => !!byCode.value.get('WEAPON')?.twoHanded)
const slotCurrentName = computed(() => {
  const slot = slotCurrent.value
  if (slot?.gear) return slot.gear.name + (slot.gear.enhance > 0 ? ' +' + slot.gear.enhance : '')
  if (slot?.tool) return slot.tool.name + (slot.tool.enhance > 0 ? ' +' + slot.tool.enhance : '')
  return t('games.homestead.slotEmpty')
})
function gearBlockedKey(row) {
  if (selectedSlot.value === 'WEAPON' && row.mainBlocked) return 'blockedMain'
  if (selectedSlot.value === 'OFF_HAND' && row.offBlocked) return 'blockedOff'
  return ''
}
function gearRequirement(row) {
  const reason = wearRequirement(row)
  if (reason) return reason
  const blocked = gearBlockedKey(row)
  return blocked ? t('games.homestead.compareGear.' + blocked) : ''
}
function gearDisabled(row) {
  return props.busy || !row.canWear || !!gearBlockedKey(row)
}
function toolBlocked(_tool) {
  return selectedSlot.value === 'OFF_HAND' && mainTwoHanded.value
}
function toolDisabled(tool) {
  return props.busy || toolBlocked(tool) || !(tool.tier || tool.rank)
}
function toolCandidateLabel(tool) {
  return [
    tool.name,
    t('games.homestead.toolTier', { n: tool.tier || tool.rank, max: tool.tier ? tool.max : 3 }),
    tool.pending && t('games.homestead.compareGear.upgrading'),
    toolBlocked(tool) && t('games.homestead.compareGear.blockedOff'),
  ]
    .filter(Boolean)
    .join(' · ')
}
async function equipGear(row) {
  if (gearDisabled(row)) return
  closeSlotHover()
  await props.wearGear?.(row, selectedSlot.value)
}
async function equipTool(tool) {
  if (toolDisabled(tool)) return
  closeSlotHover()
  await props.wearTool?.(tool, selectedSlot.value)
}

const hoverTarget = ref(null)
const hoverCard = ref(null)
const hoverPos = ref(null)
const hoverSnapshot = shallowRef(null)
const hoverFail = ref('')
const hoverLoading = ref(false)
const hoverCache = new Map()
let hoverSeq = 0
const hoverPiece = computed(() =>
  hoverTarget.value?.kind === 'gear' ? props.gearInstRows.find((row) => row.id === hoverTarget.value.id) || null : null,
)
const hoverTool = computed(() => {
  if (hoverTarget.value?.kind !== 'tool') return null
  const code = hoverTarget.value.code
  return (props.toolRows || []).find((row) => row.code === code) || (props.offhandRows || []).find((row) => row.code === code) || null
})
const hoverCardData = computed(() => {
  const target = hoverTarget.value
  if (!target) return null
  if (target.kind === 'gear') {
    const row = hoverPiece.value
    if (!row) return null
    return {
      kind: 'gear',
      code: row.code,
      name: row.name,
      icon: inventoryIcon(row),
      tier: undefined,
      meta: [
        row.carryTier && 'T' + row.carryTier,
        row.enhance > 0 && '+' + row.enhance,
        row.qualityText,
        row.power && t('games.homestead.gear.powerShort', { n: row.power }),
      ].filter(Boolean),
      workText: row.workText || '',
      attrsText: row.attrsText || '',
      stats: row.stats || null,
      combatAffixText: row.combatAffixText || '',
      effectText: '',
      setName: row.setName || '',
      requirement: gearRequirement(row),
    }
  }
  const tool = hoverTool.value
  if (!tool) return null
  const tier = tool.tier || tool.rank
  return {
    kind: 'tool',
    code: tool.code,
    name: tool.name,
    icon: toolIcon(tool),
    tier,
    meta: [
      t('games.homestead.toolTier', { n: tier, max: tool.tier ? tool.max : 3 }),
      tool.enhance > 0 && '+' + tool.enhance,
      tool.pending && t('games.homestead.compareGear.upgrading'),
    ].filter(Boolean),
    workText: '',
    attrsText: '',
    stats: null,
    combatAffixText: '',
    effectText: tool.effectText || tool.bonusText || '',
    setName: '',
    requirement: toolBlocked(tool) ? t('games.homestead.compareGear.blockedOff') : '',
  }
})
const hoverStyle = computed(() =>
  hoverPos.value ? { left: hoverPos.value.left + 'px', top: hoverPos.value.top + 'px' } : { left: '-9999px', top: '-9999px' },
)
function rectOf(el) {
  const rect = el.getBoundingClientRect()
  return { left: rect.left, top: rect.top, right: rect.right, bottom: rect.bottom, width: rect.width, height: rect.height }
}
function updateHoverPos() {
  const el = hoverCard.value
  const rect = hoverTarget.value?.rect
  if (!el || !rect) return
  hoverPos.value = hoverCardPlacement(
    rect,
    { width: el.offsetWidth, height: el.offsetHeight },
    { width: window.innerWidth, height: window.innerHeight },
  )
}
function closeSlotHover() {
  if (!hoverTarget.value) return
  hoverSeq++
  hoverTarget.value = null
  hoverSnapshot.value = null
  hoverFail.value = ''
  hoverLoading.value = false
  hoverPos.value = null
}
function startHover(kind, payload, event) {
  if (!selectedSlot.value || !event?.currentTarget || event.pointerType === 'touch') return
  const key =
    kind === 'tool'
      ? `tool:${payload.code}:${selectedSlot.value}:${outfitKey.value}`
      : `gear:${payload.id}:${selectedSlot.value}:${outfitKey.value}`
  if (hoverTarget.value?.key === key) return
  hoverSeq++
  const seq = hoverSeq
  hoverTarget.value = { kind, key, id: payload.id, code: payload.code, rect: rectOf(event.currentTarget) }
  hoverPos.value = null
  hoverFail.value = ''
  hoverSnapshot.value = null
  hoverLoading.value = false
  loadHoverPreview(kind, payload, key, seq)
  nextTick(updateHoverPos)
}
function startGearHover(row, event) {
  startHover('gear', row, event)
}
function startToolHover(tool, event) {
  startHover('tool', tool, event)
}
async function loadHoverPreview(kind, payload, key, seq) {
  const slot = selectedSlot.value
  const cached = hoverCache.get(key)
  if (cached) {
    hoverSnapshot.value = cached
    nextTick(updateHoverPos)
    return
  }
  if (kind === 'gear') {
    const blocked = gearBlockedKey(payload)
    if (blocked) {
      hoverFail.value = blocked
      return
    }
  } else if (toolBlocked(payload)) {
    hoverFail.value = 'blockedOff'
    return
  }
  hoverLoading.value = true
  try {
    const data = kind === 'tool' ? await homesteadApi.previewWearTool(payload.code, slot) : await homesteadApi.previewWear(payload.id, slot)
    if (seq !== hoverSeq || hoverTarget.value?.key !== key) return
    const validTarget = kind === 'tool' ? data?.toolCode === payload.code : data?.gearId === payload.id
    if (!data?.before || !data?.after || data.slot !== slot || !validTarget) {
      hoverFail.value = 'failed'
      return
    }
    const current = byCode.value.get(slot)
    if ((data.currentId || 0) !== (current?.gear?.id || 0) || (data.currentTool || '') !== (current?.tool?.code || '')) {
      hoverFail.value = 'changed'
      return
    }
    if (hoverCache.size >= 40) hoverCache.clear()
    hoverCache.set(key, data)
    hoverSnapshot.value = data
    nextTick(updateHoverPos)
  } catch {
    if (seq === hoverSeq && hoverTarget.value?.key === key) hoverFail.value = 'failed'
  } finally {
    if (seq === hoverSeq) hoverLoading.value = false
  }
}
watch([hoverSnapshot, hoverFail, hoverLoading, () => hoverCardData.value?.requirement], () => nextTick(updateHoverPos))
watch(selectedSlot, closeSlotHover)
watch(outfitKey, closeSlotHover)
onMounted(() => {
  window.addEventListener('scroll', closeSlotHover, true)
  window.addEventListener('resize', closeSlotHover)
})
onBeforeUnmount(() => {
  hoverSeq++
  window.removeEventListener('scroll', closeSlotHover, true)
  window.removeEventListener('resize', closeSlotHover)
})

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
.hs-doll-current {
  margin: 0 0 6px;
}
.slot-candidate-grid {
  max-height: 284px;
  overflow-y: auto;
  padding: 2px;
}
.slot-candidate.is-disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.slot-candidate.is-disabled:hover {
  border-color: color-mix(in srgb, var(--gs-accent) 40%, var(--color-border));
  background: color-mix(in srgb, var(--gs-accent) 6%, var(--color-card));
}
.hs-slot-hover {
  position: fixed;
  z-index: var(--z-popup);
  box-sizing: border-box;
  width: 344px;
  max-width: calc(100vw - 16px);
  max-height: min(72vh, 520px);
  overflow-y: auto;
  padding: 11px 12px;
  border: 1px solid var(--hs-line);
  border-radius: var(--hs-radius);
  background: var(--hs-paper);
  color: var(--color-text);
  box-shadow: var(--hs-lift);
  font-size: 12px;
  line-height: 1.45;
  pointer-events: none;
}
.hs-slot-hover-head {
  display: flex;
  align-items: center;
  gap: 9px;
  margin: 0 0 7px;
}
.hs-slot-hover-icon {
  display: grid;
  place-items: center;
  flex: none;
  width: 38px;
  height: 38px;
  border: 1px solid var(--color-border);
  border-radius: 9px;
  background: var(--color-card-2);
  font-size: 24px;
  line-height: 1;
}
.hs-slot-hover-title {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}
.hs-slot-hover-title strong {
  font-size: 14px;
  line-height: 1.35;
  overflow-wrap: anywhere;
}
.hs-slot-hover-meta {
  color: var(--color-text-secondary);
  font-size: 11px;
  overflow-wrap: anywhere;
}
.hs-slot-hover-short {
  margin: 0 0 5px;
  color: var(--el-color-warning);
  font-weight: 600;
}
.hs-slot-hover-effect {
  margin: 0 0 4px;
  color: var(--gs-accent);
  font-weight: 550;
}
.hs-slot-hover-attrs {
  margin: 0 0 4px;
  overflow-wrap: anywhere;
}
.hs-slot-hover-set {
  margin: 0 0 4px;
  color: var(--color-text-secondary);
}
.hs-slot-hover-compare {
  margin-top: 7px;
  padding-top: 7px;
  border-top: 1px solid var(--color-border);
}
.hs-slot-hover-compare h5 {
  margin: 0 0 5px;
  color: var(--color-text-secondary);
  font-size: 12px;
  font-weight: 600;
}
.hs-slot-hover-note {
  margin: 0;
  color: var(--color-text-secondary);
}
.hs-slot-hover :deep(.gear-comparison) {
  gap: 4px;
  font-size: 12px;
}
.hs-slot-hover :deep(th),
.hs-slot-hover :deep(td) {
  padding: 2px 4px;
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
  width: 64px;
  flex: none;
  min-height: 70px;
  aspect-ratio: auto;
  padding: 0;
}
.hs-piece-grid .hs-doll-slot .gear-badge {
  position: absolute;
  right: 3px;
  bottom: 2px;
  z-index: 2;
  max-width: 55%;
  font-size: 9px;
  line-height: 1.1;
  text-align: right;
  text-shadow: 0 1px 2px var(--color-card);
  pointer-events: none;
}
.hs-piece-grid .hs-doll-slot:has(.gear-badge) .hs-doll-name {
  max-width: calc(100% - 28px);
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
