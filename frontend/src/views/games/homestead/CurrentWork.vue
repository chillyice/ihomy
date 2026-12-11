<template>
  <header class="hs-now" :class="{ 'is-warn': currentMaterialsOut, 'is-idle': !currentAction && !serviceJob }">
    <div class="hs-now-top">
      <WorkIllustration v-if="skillArt[workSkill]" :skill="workSkill" :paused="currentMaterialsOut" />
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
      <el-button v-if="serviceJob && rushTicket && rushTicket.qty > 0" size="small" round :disabled="busy" @click="rushService()">
        {{ $t('games.homestead.serviceJob.rush', { name: rushTicket.name, n: rushTicket.qty }) }}
      </el-button>
      <el-button v-if="currentAction || serviceJob" size="small" round :disabled="busy" @click="stopAction">
        {{ $t('games.homestead.stop') }}
      </el-button>
    </div>
    <div v-if="currentAction || serviceJob" class="hs-progress">
      <i v-if="currentAction && !currentMaterialsOut" class="hs-progress-fill" :style="progressStyle"></i>
      <i v-else-if="serviceJob" class="hs-progress-fill" :style="serviceProgressStyle"></i>
    </div>
    <div v-if="serviceJob && serviceRuns.length" class="hs-now-runs">
      <span v-for="run in recentRuns" :key="run.no" class="hs-now-run" :class="{ 'is-fail': !run.ok }">
        {{ serviceRunText(run, serviceKind) }}
      </span>
    </div>
    <ActionDialog
      v-model="details"
      :title="currentAction ? pickName(currentAction, locale) : serviceTargetName || $t('games.homestead.current')"
    >
      <div v-if="queuePending.length || buffRows.length || serviceRuns.length" class="action-tabs">
        <button type="button" :aria-pressed="view === 'summary'" @click="view = 'summary'">
          {{ $t('games.homestead.arena.summary') }}
        </button>
        <button v-if="queuePending.length" type="button" :aria-pressed="view === 'queue'" @click="view = 'queue'">
          {{ $t('games.homestead.queue.upNext', { n: queuePending.length }) }}
        </button>
        <button v-if="serviceRuns.length" type="button" :aria-pressed="view === 'runs'" @click="view = 'runs'">
          {{ $t('games.homestead.serviceJob.runs.title', { n: serviceRuns.length }) }}
        </button>
        <button v-if="buffRows.length" type="button" :aria-pressed="view === 'buffs'" @click="view = 'buffs'">
          {{ $t('games.homestead.buffs') }}
        </button>
      </div>
      <template
        v-if="
          view === 'summary' ||
          (view === 'queue' && !queuePending.length) ||
          (view === 'runs' && !serviceRuns.length) ||
          (view === 'buffs' && !buffRows.length)
        "
      >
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
        <span v-for="(item, index) in queuePending" :key="item.index ?? index" class="hs-now-queue-item">
          <b>{{ item.name }}</b>
          <em>{{
            (item.battle ? $t('games.homestead.queue.pending') + ' · ' : '') +
            (item.times
              ? $t('games.homestead.queue.' + (item.battle ? 'battleProgress' : item.service ? 'serviceProgress' : 'progress'), {
                  done: item.done,
                  n: item.times,
                })
              : $t('games.homestead.queue.endless'))
          }}</em>
          <span class="hs-now-queue-ops">
            <el-button
              size="small"
              circle
              :disabled="busy || rowIndex(item, index) <= 1"
              :title="$t('games.homestead.queue.moveUp')"
              @click="moveQueueRow(rowIndex(item, index), rowIndex(item, index) - 1)"
            >
              ↑
            </el-button>
            <el-button
              size="small"
              circle
              :disabled="busy || index >= queuePending.length - 1"
              :title="$t('games.homestead.queue.moveDown')"
              @click="moveQueueRow(rowIndex(item, index), rowIndex(item, index) + 1)"
            >
              ↓
            </el-button>
            <el-button size="small" round :disabled="busy || rowIndex(item, index) === 0" @click="moveQueueRow(rowIndex(item, index), 0)">
              {{ $t('games.homestead.queue.runNow') }}
            </el-button>
            <el-button
              size="small"
              circle
              type="danger"
              plain
              :disabled="busy"
              :title="$t('games.homestead.queue.remove')"
              @click="removeQueueRow(item)"
            >
              ✕
            </el-button>
          </span>
        </span>
      </div>
      <div v-else-if="view === 'runs'" class="hs-now-runs is-detail">
        <span v-for="run in serviceRuns" :key="run.no" class="hs-now-run" :class="{ 'is-fail': !run.ok }">
          {{ serviceRunText(run, serviceKind) }}
        </span>
      </div>
      <div v-else class="hs-buffs">
        <span v-for="buff in buffRows" :key="buff.item" class="hs-buff" :class="'is-' + buff.kind.toLowerCase()">
          {{ buff.name }} ·
          {{
            buff.kind === 'WEAR_GUARD'
              ? $t('games.homestead.buffKind.WEAR_GUARD') + ' −' + bpToPercent(buff.bp) + '%'
              : buff.kind === 'RARE_GUARANTEE'
                ? $t('games.homestead.buffKind.RARE_GUARANTEE')
                : $t('games.homestead.buffKind.' + buff.kind) + ' +' + bpToPercent(buff.bp) + '%'
          }}
          <em>{{ buff.leftText }}</em>
        </span>
      </div>
    </ActionDialog>
  </header>
</template>
<script setup>
import { computed, ref } from 'vue'
import WorkIllustration from './WorkIllustration.vue'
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
  /** 队列换位(挪到第 0 格 = 立即执行) */
  moveQueueRow: null,
  /** 删掉队列里的某一格(删队头即取消正在做的那件) */
  removeQueueRow: null,
  remainingSec: null,
  /** 服务加急券:当前在途服务可用的那张券(没有对应门类/没存货时为 null) */
  rushTicket: null,
  rushService: null,
  serviceJob: null,
  serviceTargetName: null,
  serviceKindText: null,
  serviceProgress: null,
  serviceProgressStyle: null,
  serviceRemainingSec: null,
  /** 逐件结果:{id, kind, runs},在途看当前这趟,做完看最近一次回执 */
  serviceRunRows: null,
  serviceRunText: null,
  stopAction: null,
})
const workSkill = computed(() => props.currentAction?.skill ?? props.serviceJob?.kind)
const details = ref(false)
const view = ref('summary')
const serviceRuns = computed(() => props.serviceRunRows?.runs || [])
const serviceKind = computed(() => props.serviceRunRows?.kind)
const recentRuns = computed(() => serviceRuns.value.slice(-3))
function rowIndex(item, index) {
  const value = Number(item?.index)
  return Number.isFinite(value) ? value : index
}
function showDetails() {
  view.value = 'summary'
  details.value = true
}
</script>
