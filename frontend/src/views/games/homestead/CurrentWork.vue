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
    <div v-if="currentAction" class="hs-progress">
      <i v-if="currentAction && !currentMaterialsOut" class="hs-progress-fill" :style="progressStyle"></i>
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
    <div v-if="buffRows.length" class="hs-buffs">
      <span class="hs-buffs-label">{{ $t('games.homestead.buffs') }}</span>
      <span v-for="buff in buffRows" :key="buff.item" class="hs-buff" :class="'is-' + buff.kind.toLowerCase()">
        {{ buff.name }} · {{ $t('games.homestead.buffKind.' + buff.kind) }} +{{ bpToPercent(buff.bp) }}%
        <em>{{ buff.leftText }}</em>
      </span>
    </div>
  </header>
</template>
<script setup>
defineProps({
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
  stopAction: null,
})
</script>
