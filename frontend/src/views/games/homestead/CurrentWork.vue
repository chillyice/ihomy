<template>
  <header class="hs-now current-work" :class="{ 'is-warn': currentMaterialsOut, 'is-idle': !currentAction && !serviceJob }">
    <div class="hs-now-top">
      <WorkIllustration v-if="skillArt[workSkill]" class="work-scene" :skill="workSkill" :paused="currentMaterialsOut" />
      <span v-else-if="!receiptOnly" class="hs-now-icon" aria-hidden="true">{{ currentAction ? currentIcon : '🛠' }}</span>
      <button type="button" class="hs-now-text" :class="{ 'has-gain': workGain }" @click="$emit('enter')">
        <b class="hs-now-title">
          <template v-if="currentAction">{{ $t('games.homestead.working', { name: pickName(currentAction, locale) }) }}</template>
          <template v-else-if="serviceJob">{{ serviceKindText(serviceJob.kind) }} · {{ serviceTargetName }}</template>
          <template v-else-if="pendingBattle">{{ $t('games.homestead.queue.pendingBattle', { name: pendingBattle.name }) }}</template>
          <template v-else>{{ $t(receiptOnly ? 'games.homestead.workGain' : 'games.homestead.idle') }}</template>
        </b>
        <span v-if="currentMaterialsOut" class="hs-now-hint">{{ $t('games.homestead.materialsAuto') }}</span>
        <span v-else-if="currentAction || serviceJob" class="hs-now-sub">{{
          [
            $t('games.homestead.village.cost', { n: perText(currentAction ? currentPerMs : serviceJob.perMs) }),
            currentRunsText,
            loadoutName,
          ]
            .filter(Boolean)
            .join(' · ')
        }}</span>
        <span v-else-if="pendingBattle" class="hs-now-sub">{{
          pendingBattle.times
            ? $t('games.homestead.queue.battleProgress', { done: pendingBattle.done, n: pendingBattle.times })
            : $t('games.homestead.queue.endless')
        }}</span>
        <span
          v-if="workGain"
          :key="workGain.id"
          class="work-gain"
          :style="{ animationDuration: workGain.duration + 'ms' }"
          :title="workGain.name"
          role="status"
        >
          <MaterialIcon :code="workGain.code" />
          <span class="gain-name">{{ workGain.name }}</span>
          <b>×{{ workGain.qty }}</b>
        </span>
      </button>
      <span v-if="latestUpgrade" class="hs-now-run latest-result" :class="{ 'is-fail': !latestUpgrade.ok }">
        {{ serviceRunText(latestUpgrade, serviceKind) }}
      </span>
      <el-button v-if="!receiptOnly" size="small" round @click="showDetails">{{ $t('games.homestead.activityDetails') }}</el-button>
      <el-button
        v-if="serviceJob && rushTicket && rushTicket.qty > 0"
        size="small"
        round
        :disabled="busy"
        :aria-label="$t('games.homestead.serviceJob.rush', { name: rushTicket.name, n: rushTicket.qty })"
        @click="rushService()"
      >
        <span class="rush-long">{{ $t('games.homestead.serviceJob.rush', { name: rushTicket.name, n: rushTicket.qty }) }}</span>
        <span class="rush-short">{{ $t('games.homestead.serviceJob.rushShort') }}</span>
      </el-button>
      <el-button v-if="currentAction || serviceJob" size="small" round :disabled="busy" @click="stopAction">
        {{ $t('games.homestead.stop') }}
      </el-button>
    </div>
    <WorkProgress v-if="currentAction || serviceJob" :timer="currentTimer" :label="$t('games.homestead.village.progress')" />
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
                done: serviceJob.done,
                qty: serviceJob.qty,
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
import WorkProgress from './WorkProgress.vue'
import MaterialIcon from './MaterialIcon.vue'
import ActionDialog from './ActionDialog.vue'
import { skillArt } from './skillArt.js'
defineEmits(['enter'])
const props = defineProps({
  bpToPercent: null,
  readBuffs: Function,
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
  workGain: Object,
  locale: null,
  perText: null,
  /** 没有挂机动作、队头是排队战斗时,工作条显示「待开打」 */
  pendingBattle: null,
  pickName: null,
  currentTimer: Object,
  loadoutName: String,
  /** 队列里排在队头(正在做)之后的部分,只读展示 */
  queuePending: null,
  /** 队列换位(挪到第 0 格 = 立即执行) */
  moveQueueRow: null,
  /** 删掉队列里的某一格(删队头即取消正在做的那件) */
  removeQueueRow: null,
  /** 服务加急券:当前在途服务可用的那张券(没有对应门类/没存货时为 null) */
  rushTicket: null,
  rushService: null,
  serviceJob: null,
  serviceTargetName: null,
  serviceKindText: null,
  /** 逐件结果:{id, kind, runs},在途看当前这趟,做完看最近一次回执 */
  serviceRunRows: null,
  serviceRunText: null,
  stopAction: null,
})
const workSkill = computed(() => props.currentAction?.skill ?? props.serviceJob?.kind)
const details = ref(false)
const buffRows = computed(() => (details.value ? props.readBuffs?.() || [] : []))
const view = ref('summary')
const serviceRuns = computed(() => props.serviceRunRows?.runs || [])
const serviceKind = computed(() => props.serviceRunRows?.kind)
const receiptOnly = computed(() => props.workGain && !props.currentAction && !props.serviceJob && !props.pendingBattle)
const latestUpgrade = computed(() =>
  props.serviceJob && !props.workGain && ['ENHANCE', 'TOOL', 'HAND'].includes(serviceKind.value) ? serviceRuns.value.at(-1) : null,
)
function rowIndex(item, index) {
  const value = Number(item?.index)
  return Number.isFinite(value) ? value : index
}
function showDetails() {
  view.value = 'summary'
  details.value = true
}
</script>

<style scoped>
/* 常驻在工具条下，滚动与切换手艺都不会卸载当前工作。 */
.hs-shell .hs-now.current-work {
  flex: none;
  gap: 5px;
  min-width: 0;
  padding: 5px clamp(10px, 2vw, 32px) 7px;
  border-width: 0 0 1px;
  border-radius: 0;
  box-shadow: none;
}
.current-work .hs-now-top {
  gap: 8px;
}
.current-work .hs-now-text {
  position: relative;
  container-type: inline-size;
  min-width: 0;
  border: none;
  padding: 0;
  background: none;
  text-align: start;
  cursor: pointer;
}
.current-work .hs-now-title {
  font-size: 14px;
}
.current-work .hs-now-sub {
  font-variant-numeric: tabular-nums;
  color: var(--color-text-secondary);
}
.current-work .work-scene {
  width: 58px;
  height: 43px;
  object-fit: contain;
}
.current-work .el-button {
  margin: 0;
  min-height: 30px;
  flex: none;
}
.work-gain {
  --hs-material-size: 22px;
  position: absolute;
  inset-inline-end: 10px;
  top: 0;
  bottom: 0;
  display: flex;
  align-items: center;
  gap: 5px;
  max-width: 48%;
  font-size: 14px;
  font-weight: 600;
  color: var(--color-text);
  white-space: nowrap;
  pointer-events: none;
  animation: gain-fade ease-in-out both;
}
.gain-name {
  overflow: hidden;
  text-overflow: ellipsis;
}
.work-gain b {
  color: var(--color-brand);
  font-variant-numeric: tabular-nums;
}
@keyframes gain-fade {
  0%,
  100% {
    opacity: 0;
  }
  12%,
  76% {
    opacity: 1;
  }
}
/* 读条与按钮不参与动画。窄屏仅暂借标题行，单件耗时仍在原位。 */
@container (min-width: 380px) {
  .has-gain .hs-now-title,
  .has-gain .hs-now-sub,
  .has-gain .hs-now-hint {
    max-width: 48%;
  }
}
@container (width < 380px) {
  .has-gain .hs-now-title {
    opacity: 0;
  }
  .work-gain {
    --hs-material-size: 16px;
    inset-inline: 0;
    bottom: auto;
    max-width: 100%;
    gap: 3px;
    font-size: 13px;
    line-height: 16px;
  }
}
.current-work .latest-result {
  max-width: 32%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.current-work .rush-short {
  display: none;
}
@media (max-width: 680px), (max-height: 550px) {
  .hs-shell .hs-now.current-work {
    gap: 4px;
    padding-block: 4px 5px;
  }
  .current-work .hs-now-top {
    gap: 5px;
  }
  .current-work .hs-now-title {
    font-size: 13px;
  }
  .current-work .work-scene {
    width: 42px;
    height: 32px;
  }
  .current-work .el-button {
    padding-inline: 8px;
  }
  .current-work .latest-result,
  .current-work .rush-long {
    display: none;
  }
  .current-work .rush-short {
    display: inline;
  }
  .current-work .work-progress {
    height: 5px;
  }
}
@media (max-width: 400px) {
  .current-work:has(.rush-short) .work-scene,
  .current-work:has(.rush-short) .hs-now-icon {
    display: none;
  }
  .current-work .el-button {
    padding-inline: 6px;
  }
}
</style>
