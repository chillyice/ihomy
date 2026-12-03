<template>
  <header class="hs-now" :class="{ 'is-warn': currentMaterialsOut, 'is-idle': !currentAction && !serviceJob }">
    <div class="hs-now-top">
      <img v-if="art" :src="art" alt="" width="40" height="40" />
      <span v-else class="hs-now-icon" aria-hidden="true">{{ currentAction ? currentIcon : '🛠' }}</span>
      <div class="hs-now-text">
        <b class="hs-now-title">
          <template v-if="currentAction">{{ $t('games.homestead.working', { name: pickName(currentAction, locale) }) }}</template>
          <template v-else-if="serviceJob">{{ serviceKindText(serviceJob.kind) }} · {{ serviceTargetName }}</template>
          <template v-else-if="pendingBattle">{{ $t('games.homestead.queue.pendingBattle', { name: pendingBattle.name }) }}</template>
          <template v-else>{{ $t('games.homestead.idle') }}</template>
        </b>
        <span v-if="currentMaterialsOut" class="hs-now-hint">{{ $t('games.homestead.materialsAuto') }}</span>
        <span v-else-if="currentAction || serviceJob" class="hs-now-sub">{{
          [$t('games.homestead.remaining', { s: currentAction ? remainingSec : serviceRemainingSec }), currentRunsText]
            .filter(Boolean)
            .join(' · ')
        }}</span>
        <span v-else-if="pendingBattle" class="hs-now-sub">{{
          pendingBattle.times
            ? $t('games.homestead.queue.battleProgress', { done: pendingBattle.done, n: pendingBattle.times })
            : $t('games.homestead.queue.endless')
        }}</span>
      </div>
      <el-button size="small" round @click="showDetails">{{ $t('games.homestead.activityDetails') }}</el-button>
      <el-button v-if="currentAction || serviceJob" size="small" round :disabled="busy" @click="stopAction">
        {{ $t('games.homestead.stop') }}
      </el-button>
    </div>
    <div v-if="currentAction || serviceJob" class="hs-progress">
      <i v-if="currentAction && !currentMaterialsOut" class="hs-progress-fill" :style="progressStyle"></i>
      <i v-else-if="serviceJob" class="hs-progress-fill" :style="serviceProgressStyle"></i>
    </div>
    <ActionDialog
      v-model="details"
      :title="currentAction ? pickName(currentAction, locale) : serviceTargetName || $t('games.homestead.current')"
    >
      <div v-if="queuePending.length || buffRows.length" class="action-tabs">
        <button type="button" :aria-pressed="view === 'summary'" @click="view = 'summary'">
          {{ $t('games.homestead.arena.summary') }}
        </button>
        <button v-if="queuePending.length" type="button" :aria-pressed="view === 'queue'" @click="view = 'queue'">
          {{ $t('games.homestead.queue.upNext', { n: queuePending.length }) }}
        </button>
        <button v-if="buffRows.length" type="button" :aria-pressed="view === 'buffs'" @click="view = 'buffs'">
          {{ $t('games.homestead.buffs') }}
        </button>
      </div>
      <template v-if="view === 'summary' || (view === 'queue' && !queuePending.length) || (view === 'buffs' && !buffRows.length)">
        <p>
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
        </p>
        <p v-if="combat && currentAction" class="hs-now-battle">
          {{ pickName(currentAction?.battle, locale) }} · {{ $t('games.homestead.attackTypes.' + attackStyle) }} ·
          {{ $t('games.homestead.hitChance', { p: combat.hitBp / 100 }) }}
        </p>
        <p v-if="currentYieldText">
          {{ $t('games.homestead.actionOut', { list: currentYieldText }) }}
        </p>
      </template>
      <div v-else-if="view === 'queue'" class="hs-now-queue">
        <span v-for="(item, index) in queuePending" :key="index" class="hs-now-queue-item">
          <b>{{ item.name }}</b>
          <em>{{
            (item.battle ? $t('games.homestead.queue.pending') + ' · ' : '') +
            (item.times
              ? $t('games.homestead.queue.' + (item.battle ? 'battleProgress' : 'progress'), { done: item.done, n: item.times })
              : $t('games.homestead.queue.endless'))
          }}</em>
        </span>
      </div>
      <div v-else class="hs-buffs">
        <span v-for="buff in buffRows" :key="buff.item" class="hs-buff" :class="'is-' + buff.kind.toLowerCase()">
          {{ buff.name }} · {{ $t('games.homestead.buffKind.' + buff.kind) }} +{{ bpToPercent(buff.bp) }}%
          <em>{{ buff.leftText }}</em>
        </span>
      </div>
    </ActionDialog>
  </header>
</template>
<script setup>
import { computed, ref } from 'vue'
import ActionDialog from './ActionDialog.vue'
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
  /** 正在做的工作还能做几次(本批剩余或材料折算,空串=不限) */
  currentRunsText: null,
  currentPerMs: null,
  currentXp: null,
  currentYieldText: null,
  locale: null,
  perText: null,
  /** 没有挂机动作、队头是排队战斗时,工作条显示「待开打」 */
  pendingBattle: null,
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
const details = ref(false)
const view = ref('summary')
function showDetails() {
  view.value = 'summary'
  details.value = true
}
</script>
