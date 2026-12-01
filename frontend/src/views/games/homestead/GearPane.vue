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

  <section class="hs-slots">
    <button
      v-for="slot in slotRows"
      :key="slot.code"
      type="button"
      class="hs-slot"
      :class="{ 'is-filled': !!slot.gear || slot.reserved }"
      :title="slot.gear ? $t('games.homestead.gear.takeOffHint', { name: slot.gear.name }) : $t('games.homestead.gear.filterHint')"
      @click="slot.gear ? unwearSlot(slot) : $emit('update:filterFamily', slot.family)"
    >
      <span class="hs-slot-name">{{ slot.name }}</span>
      <template v-if="slot.gear">
        <b class="hs-slot-gear" :class="'is-' + slot.gear.quality.toLowerCase()">{{ slot.gear.name }}</b>
        <span class="hs-slot-power">{{ $t('games.homestead.gear.powerShort', { n: slot.gear.power }) }}</span>
      </template>
      <span v-else class="hs-slot-empty">{{ $t(slot.reserved ? 'games.homestead.hands.occupied' : 'games.homestead.slotEmpty') }}</span>
    </button>
  </section>

  <section>
    <h2 class="hs-pane-title">{{ $t('games.homestead.tools') }}</h2>
    <p v-if="!tools.length" class="hs-empty">{{ $t('games.homestead.workshop.noTools') }}</p>
    <div class="hs-slots">
      <div v-for="tool in tools" :key="tool.code" class="hs-slot is-filled">
        <span class="hs-slot-name">{{ tool.skillName }}</span
        ><b>{{ tool.name }}</b>
        <small>{{ $t('games.homestead.toolTier', { n: tool.tier, max: tool.max }) }} · +{{ tool.enhance }}</small>
        <button v-if="tool.canCrown" class="hs-mini" :title="crownToolCostText" :disabled="busy || !tool.crownOk" @click="crownTool(tool)">
          {{ $t('games.homestead.gear.crownTool') }}
        </button>
      </div>
    </div>
  </section>
  <details class="hs-loadouts">
    <summary>{{ $t('games.homestead.gear.loadouts') }}</summary>
    <h2 class="hs-pane-title">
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
        <p v-if="row.bandOk === false">{{ $t('games.homestead.workshop.bandGate', { n: row.band }) }}</p>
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
            :title="$t('games.homestead.enhance.ascendHint')"
            @click="openAscend(row)"
          >
            {{ $t('games.homestead.enhance.ascend') }}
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
          <div class="hs-ascend-acts">
            <button
              type="button"
              class="hs-mini is-main"
              :disabled="busy || !row.ascendReady || ascendPick.length !== 2"
              @click="confirmAscend(row)"
            >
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
</template>

<script setup>
// 装备页:12 槽、预设、套装(含加冕)、蓝本合成、实例强化/洗练/分解。

defineEmits(['update:filterFamily', 'update:ascendPanel', 'inspect'])
defineProps({
  itemName: Function,
  attributeSummary: String,
  tools: Array,
  crownTool: Function,
  crownToolCostText: String,
  AUTO_FOCUS: null,
  applyLoadout: null,
  ascendCostText: null,
  ascendPads: null,
  ascendPanel: null,
  ascendPick: null,
  autoWear: null,
  busy: null,
  buyLoadout: null,
  coins: null,
  compact: null,
  confirmAscend: null,
  crownMeta: null,
  crownSet: null,
  crownSetCostText: null,
  dismantleGear: null,
  filterFamily: null,
  gearFamilies: null,
  gearRows: null,
  index: null,
  loadoutFree: null,
  loadoutNames: null,
  loadoutRows: null,
  openAscend: null,
  pane: null,
  power: null,
  refineCostText: null,
  refineGear: null,
  rerollCostText: null,
  rerollGear: null,
  saveLoadout: null,
  sellGear: null,
  sellTotal: null,
  setLoadoutName: null,
  setRows: null,
  slotName: null,
  slotRows: null,
  toggleLock: null,
  togglePad: null,
  unwearInstance: null,
  unwearSlot: null,
  wearGear: null,
})
</script>
