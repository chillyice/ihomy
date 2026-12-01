<template>
  <header class="hs-now" :class="{ 'is-warn': currentMaterialsOut, 'is-idle': !currentAction && !serviceJob }">
    <div class="hs-now-top">
      <img v-if="art" :src="art" alt="" width="40" height="40" />
      <span v-else class="hs-now-icon" aria-hidden="true">{{ currentAction ? currentIcon : '🛠' }}</span>
      <div class="hs-now-text">
        <b class="hs-now-title">
          <template v-if="currentAction">{{ $t('games.homestead.working', { name: pickName(currentAction, locale) }) }}</template>
          <template v-else-if="serviceJob">{{ serviceKindText(serviceJob.kind) }} · {{ serviceTargetName }}</template>
          <template v-else>{{ $t('games.homestead.idle') }}</template>
        </b>
        <span class="hs-now-sub">
          <template v-if="currentAction">
            {{ $t('games.homestead.actionMeta', { s: perText(currentPerMs), xp: currentXp }) }}
          </template>
          <template v-else-if="serviceJob">
            {{
              $t('games.homestead.serviceJob.meta', {
                s: perText(serviceJob.perMs),
                done: serviceProgress.done,
                qty: serviceProgress.qty,
              })
            }}
          </template>
          <template v-else>{{ $t('games.homestead.idleHint') }}</template>
        </span>
      </div>
      <el-button v-if="currentAction || serviceJob" size="small" round :disabled="busy" @click="stopAction">
        {{ $t('games.homestead.stop') }}
      </el-button>
    </div>
    <p v-if="combat && currentAction" class="hs-now-battle">
      {{ pickName(currentAction?.battle, locale) }} · {{ $t('games.homestead.attackTypes.' + attackStyle) }} ·
      {{ $t('games.homestead.hitChance', { p: combat.hitBp / 100 }) }}
    </p>
    <div v-if="currentAction || serviceJob" class="hs-progress">
      <i v-if="currentAction && !currentMaterialsOut" class="hs-progress-fill" :style="progressStyle"></i>
      <i v-else-if="serviceJob" class="hs-progress-fill" :style="serviceProgressStyle"></i>
    </div>
    <div class="hs-now-foot">
      <span v-if="currentAction && !currentMaterialsOut" class="hs-now-left">
        {{ $t('games.homestead.remaining', { s: remainingSec }) }}
      </span>
      <span v-else-if="serviceJob" class="hs-now-left">
        {{ $t('games.homestead.serviceJob.left', { s: serviceRemainingSec }) }}
      </span>
      <span v-if="currentMaterialsOut" class="hs-now-hint">{{ $t('games.homestead.materialsAuto') }}</span>
      <span v-else-if="currentYieldText" class="hs-now-out">
        {{ $t('games.homestead.actionOut', { list: currentYieldText }) }}
      </span>
    </div>
    <div v-if="queuePending.length" class="hs-now-queue">
      <span class="hs-now-queue-label">{{ $t('games.homestead.queue.upNext', { n: queuePending.length }) }}</span>
      <span v-for="(item, index) in queuePending" :key="index" class="hs-now-queue-item">
        <b>{{ item.name }}</b>
        <em>{{
          item.times ? $t('games.homestead.queue.progress', { done: item.done, n: item.times }) : $t('games.homestead.queue.endless')
        }}</em>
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
import { computed } from 'vue'
import { skillArt } from './skillArt.js'
const props = defineProps({
  bpToPercent: null,
  buffRows: null,
  busy: null,
  combat: null,
  attackStyle: null,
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
  /** 队列里排在队头(正在做)之后的部分,只读展示 */
  queuePending: null,
  remainingSec: null,
  serviceJob: null,
  serviceTargetName: null,
  serviceKindText: null,
  serviceProgress: null,
  serviceProgressStyle: null,
  serviceRemainingSec: null,
  stopAction: null,
})
const art = computed(() => skillArt[props.currentAction?.skill ?? props.serviceJob?.kind])
</script>
