<template>
  <header class="hs-now hs-gear-head">
    <div class="hs-now-top">
      <span class="hs-now-icon" aria-hidden="true">🛡️</span>
      <div class="hs-now-text">
        <b class="hs-now-title">{{ $t('games.homestead.gear.powerNow', { n: power }) }}</b>
        <span class="hs-now-sub">{{ $t('games.homestead.gear.slotsHint') }}</span>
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

  <!-- 12 个穿戴格:点已穿的格＝脱下,点空格的格＝按该部位筛选下面的蓝本 -->
  <section class="hs-slots">
    <button
      v-for="slot in slotRows"
      :key="slot.code"
      type="button"
      class="hs-slot"
      :class="{ 'is-filled': !!slot.gear }"
      :title="slot.gear ? $t('games.homestead.gear.takeOffHint', { name: slot.gear.name }) : $t('games.homestead.gear.filterHint')"
      @click="slot.gear ? unwearSlot(slot) : $emit('update:filterFamily', slot.family)"
    >
      <span class="hs-slot-name">{{ slot.name }}</span>
      <template v-if="slot.gear">
        <b class="hs-slot-gear" :class="'is-' + slot.gear.quality.toLowerCase()">{{ slot.gear.name }}</b>
        <span class="hs-slot-power">{{ $t('games.homestead.gear.powerShort', { n: slot.gear.power }) }}</span>
      </template>
      <span v-else class="hs-slot-empty">{{ $t('games.homestead.slotEmpty') }}</span>
    </button>
  </section>

  <div class="hs-loadouts">
    <h2 class="hs-pane-title">
      <span>{{ $t('games.homestead.gear.loadouts') }}</span>
      <em>{{ $t('games.homestead.gear.loadoutsHint', { n: loadoutFree }) }}</em>
    </h2>
    <div class="hs-loadout-grid">
      <article v-for="row in loadoutRows" :key="row.index" class="hs-loadout" :class="{ 'is-locked': !row.owned }">
        <header class="hs-loadout-head">
          <b>{{ $t('games.homestead.gear.loadoutN', { n: row.index }) }}</b>
          <span v-if="row.owned">{{ $t('games.homestead.gear.loadoutPieces', { n: row.pieces }) }}</span>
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
        </template>
        <template v-else>
          <p class="hs-empty">{{ $t('games.homestead.gear.loadoutLocked') }}</p>
          <button type="button" class="hs-mini is-main" :disabled="busy || coins < row.price" @click="buyLoadout(row.index)">
            {{ $t('games.homestead.gear.loadoutBuy', { n: compact(row.price) }) }}
          </button>
        </template>
      </article>
    </div>
  </div>

  <div class="hs-sets">
    <h2 class="hs-pane-title">
      <span>{{ $t('games.homestead.gear.sets') }}</span>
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
  </div>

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
        <p v-if="row.affixText" class="hs-inst-affix">{{ row.affixText }}</p>
        <p v-if="row.attrsText" class="hs-inst-attrs">{{ row.attrsText }}</p>
        <p v-if="row.setName" class="hs-inst-set">{{ $t('games.homestead.gear.setOf', { name: row.setName }) }}</p>
        <p v-if="row.enhanceCostText" class="hs-inst-cost">
          {{ row.enhanceCostText }}
          <em v-if="row.enhanceLackText">{{ $t('games.homestead.costLack', { list: row.enhanceLackText }) }}</em>
          <em v-else-if="row.rateText" class="hs-rate">{{ row.rateText }}</em>
        </p>
        <p v-if="row.canReroll" class="hs-inst-cost">{{ rerollCostText }}</p>
        <p v-else-if="row.rerollHint" class="hs-inst-cost">{{ row.rerollHint }}</p>
        <p v-if="row.canRefine" class="hs-inst-cost">{{ refineCostText }}</p>
        <div class="hs-inst-acts">
          <button type="button" class="hs-mini is-main" :disabled="busy || !row.canEnhance" :title="row.rateText" @click="enhanceGear(row)">
            {{ $t('games.homestead.gear.enhance') }}
          </button>
          <!-- 护符:失败只掉 1 级而不是归零;成功不消耗,所以只在不满成功率时出现 -->
          <button
            v-if="row.canEnhance && row.enhanceRate > 0 && row.enhanceRate < 10000"
            type="button"
            class="hs-mini"
            :class="{ 'is-charm': isCharm(row.id) }"
            :disabled="busy || !charmQty"
            :title="$t('games.homestead.enhance.charmHint', { n: charmQty })"
            :aria-pressed="isCharm(row.id)"
            @click="toggleCharm(row.id)"
          >
            {{ $t('games.homestead.enhance.charm', { n: charmQty }) }}
          </button>
          <button
            v-if="row.wornDown > 0"
            type="button"
            class="hs-mini"
            :disabled="busy || !row.canRepair"
            :title="row.repairHint"
            @click="repairGear(row)"
          >
            {{ $t('games.homestead.enhance.repair') }}
          </button>
          <button
            v-if="!row.ascendTop"
            type="button"
            class="hs-mini"
            :disabled="busy || !row.ascendBase"
            :title="$t('games.homestead.enhance.ascendHint')"
            @click="openAscend(row)"
          >
            {{ $t('games.homestead.enhance.ascend') }}
          </button>
          <button
            type="button"
            class="hs-mini"
            :disabled="busy || (!row.wornSlot && !row.canWear)"
            @click="row.wornSlot ? unwearInstance(row) : wearGear(row)"
          >
            {{ row.wornSlot ? $t('games.homestead.gear.takeOff') : $t('games.homestead.gear.wear') }}
          </button>
          <button type="button" class="hs-mini" :disabled="busy || !row.canReroll" @click="rerollGear(row)">
            {{ $t('games.homestead.gear.reroll') }}
          </button>
          <button type="button" class="hs-mini" :disabled="busy || !row.canRefine" :title="refineCostText" @click="refineGear(row)">
            {{ $t('games.homestead.gear.refine') }}
          </button>
          <button type="button" class="hs-mini" :disabled="busy" @click="toggleLock(row)">
            {{ row.locked ? $t('games.homestead.gear.unlock') : $t('games.homestead.gear.lock') }}
          </button>
          <button
            type="button"
            class="hs-mini is-danger"
            :disabled="busy || !!row.wornSlot || row.locked"
            :title="row.dismantleText ? $t('games.homestead.gear.dismantlePreview', { list: row.dismantleText }) : ''"
            @click="dismantleGear(row)"
          >
            {{ $t('games.homestead.gear.dismantle') }}
          </button>
        </div>
        <!-- 升品:挑两件同部位同品质的垫子,花费由内容表下发 -->
        <div v-if="ascendPanel === row.id" class="hs-ascend">
          <p class="hs-ascend-cost">{{ ascendCostText }}</p>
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
          <div class="hs-ascend-acts">
            <button type="button" class="hs-mini is-main" :disabled="busy || ascendPick.length !== 2" @click="confirmAscend(row)">
              {{ $t('games.homestead.enhance.ascend') }}
            </button>
            <button type="button" class="hs-mini" @click="$emit('update:ascendPanel', 0)">
              {{ $t('common.cancel') }}
            </button>
          </div>
        </div>
      </article>
    </div>
  </div>

  <div class="hs-craft">
    <h2 class="hs-pane-title">
      <span>{{ $t('games.homestead.gear.craftBook') }}</span>
      <em>{{ $t('games.homestead.gear.craftBookHint', { n: craftRows.length }) }}</em>
    </h2>
    <div class="hs-craft-grid">
      <article v-for="row in craftRows" :key="row.code" class="hs-craft-card" :class="{ 'is-drop': !row.craftable }">
        <header class="hs-craft-head">
          <b>{{ row.name }}</b>
          <span class="hs-craft-slot">{{ row.slotName }}</span>
        </header>
        <p v-if="row.effectText" class="hs-craft-line is-effect">{{ row.effectText }}</p>
        <p class="hs-craft-line">
          {{ $t('games.homestead.gear.craftPower', { n: row.power }) }}
          <template v-if="row.setName"> · {{ $t('games.homestead.gear.setOf', { name: row.setName }) }}</template>
        </p>
        <template v-if="row.craftable">
          <p class="hs-craft-cost">
            {{ row.costText }}
            <em v-if="row.lackText">{{ $t('games.homestead.costLack', { list: row.lackText }) }}</em>
            <em v-else-if="!row.levelOk">{{ $t('games.homestead.gear.requireLevel', { n: row.requireLevel }) }}</em>
          </p>
          <div class="hs-craft-foot">
            <span v-if="row.owned">{{ $t('games.homestead.gear.owned', { n: row.owned }) }}</span>
            <button type="button" class="hs-mini is-main" :disabled="busy || !row.ok" @click="craftGear(row.code)">
              {{ $t('games.homestead.gear.craft') }}
            </button>
          </div>
        </template>
        <p v-else class="hs-craft-line is-drop">
          {{ $t('games.homestead.gear.dropOnly', { q: row.qualityFloor }) }}
        </p>
      </article>
    </div>
  </div>
</template>

<script setup>
// 装备页:12 槽、预设、套装(含加冕)、蓝本合成、实例强化/洗练/分解。

defineEmits(['update:filterFamily', 'update:ascendPanel'])
defineProps({
  AUTO_FOCUS: null,
  applyLoadout: null,
  ascendCostText: null,
  ascendPads: null,
  ascendPanel: null,
  ascendPick: null,
  autoWear: null,
  busy: null,
  buyLoadout: null,
  charmQty: null,
  coins: null,
  compact: null,
  confirmAscend: null,
  craftGear: null,
  craftRows: null,
  crownMeta: null,
  crownSet: null,
  crownSetCostText: null,
  dismantleGear: null,
  enhanceGear: null,
  filterFamily: null,
  gearFamilies: null,
  gearRows: null,
  index: null,
  isCharm: null,
  loadoutFree: null,
  loadoutNames: null,
  loadoutRows: null,
  openAscend: null,
  pane: null,
  power: null,
  refineCostText: null,
  refineGear: null,
  repairGear: null,
  rerollCostText: null,
  rerollGear: null,
  saveLoadout: null,
  setLoadoutName: null,
  setRows: null,
  slotName: null,
  slotRows: null,
  toggleCharm: null,
  toggleLock: null,
  togglePad: null,
  unwearInstance: null,
  unwearSlot: null,
  wearGear: null,
})
</script>
