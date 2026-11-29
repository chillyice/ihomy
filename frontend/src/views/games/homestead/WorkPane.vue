<template>
  <header class="hs-now" :class="{ 'is-warn': currentMaterialsOut, 'is-idle': !currentAction }">
    <div class="hs-now-top">
      <span class="hs-now-icon" aria-hidden="true">{{ currentIcon }}</span>
      <div class="hs-now-text">
        <b class="hs-now-title">
          {{ currentAction ? $t('games.homestead.working', { name: pickName(currentAction, locale) }) : $t('games.homestead.idle') }}
        </b>
        <span class="hs-now-sub">
          {{
            currentAction ? $t('games.homestead.actionMeta', { s: perText(currentPerMs), xp: currentXp }) : $t('games.homestead.idleHint')
          }}
        </span>
      </div>
      <el-button v-if="currentAction" size="small" round :disabled="busy" @click="stopAction">
        {{ $t('games.homestead.stop') }}
      </el-button>
    </div>
    <p v-if="combat" class="hs-now-battle">
      {{ $t('games.homestead.battleKind.' + combat.kind) }} · {{ $t('games.homestead.battleEnemy', { p: combat.enemy }) }} ·
      {{ $t('games.homestead.battleWin', { p: combatWinPercent }) }}
    </p>
    <div class="hs-progress" :style="progressStyle">
      <i v-if="currentAction && !currentMaterialsOut" class="hs-progress-fill"></i>
    </div>
    <div class="hs-now-foot">
      <span v-if="currentAction && !currentMaterialsOut" class="hs-now-left">
        {{ $t('games.homestead.remaining', { s: remainingSec }) }}
      </span>
      <span v-if="currentMaterialsOut" class="hs-now-hint">{{ $t('games.homestead.materialsAuto') }}</span>
      <span v-else-if="currentYieldText" class="hs-now-out">
        {{ $t('games.homestead.actionOut', { list: currentYieldText }) }}
      </span>
    </div>
    <div v-if="currentAction && bonusChips.length" class="hs-now-bonus">
      <span v-for="chip in bonusChips" :key="chip" class="hs-bonus">{{ chip }}</span>
    </div>
    <div class="hs-buffs">
      <span class="hs-buffs-label">{{ $t('games.homestead.buffs') }}</span>
      <span v-if="!buffRows.length" class="hs-buff-empty">{{ $t('games.homestead.buffNone') }}</span>
      <span v-for="buff in buffRows" :key="buff.item" class="hs-buff" :class="'is-' + buff.kind.toLowerCase()">
        {{ buff.name }} · {{ $t('games.homestead.buffKind.' + buff.kind) }} +{{ bpToPercent(buff.bp) }}%
        <em>{{ buff.leftText }}</em>
      </span>
    </div>
  </header>

  <div class="hs-cards">
    <article
      v-for="row in actionRows"
      :key="row.code"
      class="hs-card"
      :class="['is-' + row.state.toLowerCase(), { 'is-current': row.current }]"
    >
      <header class="hs-card-head">
        <b class="hs-card-name">{{ row.name }}</b>
        <span class="hs-card-lv">{{ $t('games.homestead.level', { n: row.level }) }}</span>
      </header>
      <p v-if="row.state !== 'READY'" class="hs-card-tag" :class="'is-' + row.state.toLowerCase()">{{ row.tagText }}</p>
      <p class="hs-card-line">{{ $t('games.homestead.actionMeta', { s: row.per, xp: row.xp }) }}</p>
      <p v-if="row.battleText" class="hs-card-line is-battle">
        {{ row.battleText }}<em v-if="row.battleWinText" class="hs-card-win"> · {{ row.battleWinText }}</em>
      </p>
      <p v-if="row.inputsText" class="hs-card-line">{{ $t('games.homestead.actionIn', { list: row.inputsText }) }}</p>
      <p class="hs-card-line">{{ $t('games.homestead.actionOut', { list: row.outputsText }) }}</p>
      <p v-for="(rare, ri) in row.rareRows" :key="ri" class="hs-card-line is-rare">
        {{ $t('games.homestead.actionRare', { p: rare.percent, list: rare.text }) }}
      </p>
      <p v-if="row.missingText" class="hs-card-line is-warn">
        {{ $t('games.homestead.actionMissing', { list: row.missingText }) }}
      </p>
      <p v-if="row.toolText" class="hs-card-line is-tool">{{ row.toolText }}</p>
      <button
        type="button"
        class="hs-card-go"
        :class="{ 'is-stop': row.current }"
        :disabled="busy || (!row.current && row.state !== 'READY')"
        @click="row.current ? stopAction() : startAction(row.code)"
      >
        {{ row.current ? $t('games.homestead.stop') : $t('games.homestead.start') }}
      </button>
    </article>
  </div>
</template>

<script setup>
// 工作页:当前工作卡 + 动作网格。所有数值来自 useHomestead 的展示行,组件不自己算收益。

defineProps({
  actionRows: null,
  bonusChips: null,
  bpToPercent: null,
  buffRows: null,
  busy: null,
  combat: null,
  combatWinPercent: null,
  currentAction: null,
  currentIcon: null,
  currentMaterialsOut: null,
  currentPerMs: null,
  currentXp: null,
  currentYieldText: null,
  locale: null,
  perText: null,
  pickName: null,
  progressStyle: null,
  remainingSec: null,
  startAction: null,
  stopAction: null,
})
</script>
