<template>
  <header class="hs-now current-work" :class="{ 'is-warn': currentMaterialsOut, 'is-idle': finished }">
    <div class="hs-now-top">
      <button
        v-if="battleSummary"
        type="button"
        class="receipt-slot"
        :aria-label="t('games.homestead.battle.tabs.field')"
        @click="$emit('battle')"
      >
        <ReferenceIcon v-if="pendingBattle" :monster="pendingBattle.monster" :code="pendingBattle.region" :size="36" />
        <StatIcon v-else code="ATK" :size="34" />
      </button>
      <button
        v-else
        type="button"
        class="receipt-slot"
        :disabled="!workTotals.length"
        :aria-label="t('games.homestead.queue.onlineGains')"
        :title="receiptTitle"
        @click="showGains = true"
      >
        <WorkIllustration v-if="!finished && skillArt[workSkill]" class="work-scene" :skill="workSkill" :paused="currentMaterialsOut" />
        <span v-else class="hs-now-icon" aria-hidden="true">{{ finished ? '✓' : currentAction ? currentIcon : '🛠' }}</span>
        <span
          v-if="workGains.length"
          class="receipt-fresh"
          aria-hidden="true"
          :data-hs-item="workGains[0].money ? undefined : workGains[0].code"
        >
          <span v-if="workGains[0].money" class="hs-receipt-coin"></span>
          <MaterialIcon v-else :code="workGains[0].code" />
          <b>+{{ compact(workGains[0].qty) }}</b>
          <small v-if="workGains.length > 1">+{{ workGains.length - 1 }}</small>
        </span>
        <i v-else-if="workTotals.length" aria-hidden="true"></i>
      </button>
      <div class="hs-now-main">
        <button type="button" class="hs-now-text" :disabled="finished && !battleSummary && !workTotals.length" @click="openSummary">
          <b class="hs-now-title">
            <template v-if="currentAction">{{ $t('games.homestead.working', { name: pickName(currentAction, locale) }) }}</template>
            <template v-else-if="serviceJob">{{ serviceKindText(serviceJob.kind) }} · {{ serviceTargetName }}</template>
            <template v-else-if="battleSummary">{{ pendingBattle?.name || $t('games.homestead.tabDungeon') }}</template>
            <template v-else>{{ $t('games.homestead.queue.finishedName', { name: recent?.name }) }}</template>
          </b>
          <span v-if="battleSummary" class="hs-now-sub" :title="status.progress">{{ status.progress }}</span>
          <span v-else-if="finished && workTotals.length" class="hs-now-sub"
            >{{ $t('games.homestead.queue.viewGains', { n: workTotals.length }) }} ↗</span
          >
          <span v-if="currentMaterialsOut" class="hs-now-hint">{{ $t('games.homestead.materialsAuto') }}</span>
          <span v-else-if="currentAction || serviceJob" class="hs-now-sub">{{
            [currentCostText, currentRunsText, loadoutName].filter(Boolean).join(' · ')
          }}</span>
        </button>
        <div class="hs-now-meta">
          <CombatVitals v-if="inBattle && campaign?.maxHp > 0" :campaign="campaign" :now="arenaClock" @click="$emit('battle')" />
          <WorkBonuses
            ref="boosts"
            v-if="currentAction"
            v-bind="{ currentAction, currentSkillKind, bonus, buffs, bonusProviderNames, preview, gatherBonusName }"
          />
          <span v-if="battleSummary && status.wait" class="hs-now-sub" :title="status.wait">{{ status.wait }}</span>
          <button
            v-else-if="!battleSummary && (finished || serviceJob?.kind === 'TRADE') && workTotals.length"
            type="button"
            class="receipt-summary"
            @click="showGains = true"
          >
            <span v-for="gain in workTotals.slice(0, 3)" :key="gain.code" :data-hs-item="gain.money ? undefined : gain.code">
              <span v-if="gain.money" class="hs-receipt-coin" aria-hidden="true"></span>
              <MaterialIcon v-else :code="gain.code" /> {{ gain.name }} <b>{{ amount(gain) }}</b>
            </span>
            <span v-if="workTotals.length > 3">+{{ workTotals.length - 3 }}</span>
          </button>
          <span v-else-if="!battleSummary && !currentAction" class="receipt-placeholder">
            {{ finished ? $t('games.homestead.idle') : loadoutName || currentYieldText }}
          </span>
        </div>
      </div>
      <div class="hs-now-controls">
        <span v-if="latestUpgrade" class="hs-now-run latest-result" :class="{ 'is-fail': !latestUpgrade.ok }">
          {{ serviceRunText(latestUpgrade, serviceKind) }}
        </span>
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
        <button
          v-if="queueRows?.length"
          type="button"
          class="hs-now-queue-chip"
          :class="{ 'is-blocked': queueBlocked }"
          :title="queueBlocked ? $t('games.homestead.queue.blockedChip') : undefined"
          @click="showDetails"
        >
          <span v-if="queueBlocked" aria-hidden="true">! </span
          >{{ $t('games.homestead.queue.short', { n: queueRows.length, max: queueSlots }) }}
        </button>
        <el-button v-if="currentAction || serviceJob || pendingBattle" size="small" round :disabled="busy" @click="stopAction">
          {{ $t('games.homestead.stop') }}
        </el-button>
        <template v-if="finished">
          <button v-if="recent?.action" type="button" class="hs-mini is-main" @click="$emit('repeat')">
            {{ $t('games.homestead.queue.repeat') }}
          </button>
          <button type="button" class="receipt-close" :aria-label="$t('common.close')" @click="$emit('dismiss')">×</button>
        </template>
      </div>
    </div>
    <span class="receipt-live" role="status" aria-live="polite">{{ freshText }}</span>
    <WorkProgress v-if="currentAction || serviceJob" :timer="currentTimer" :label="$t('games.homestead.village.progress')" />
    <div v-else class="progress-space" aria-hidden="true"></div>
    <ActionDialog v-model="showGains" :title="$t('games.homestead.queue.onlineGains')">
      <div v-for="gain in workTotals" :key="gain.code" class="receipt-line" :data-hs-item="gain.money ? undefined : gain.code">
        <span v-if="gain.money" class="hs-receipt-coin" aria-hidden="true"></span>
        <MaterialIcon v-else :code="gain.code" />
        <span>{{ gain.name }}</span>
        <small v-if="gain.extraYield">{{ $t('games.homestead.offline.includedYield', { n: gain.extraYield }) }}</small>
        <b>{{ amount(gain) }}</b>
      </div>
    </ActionDialog>
    <QueueDialog
      v-if="details"
      v-model="details"
      :rows="queueRows"
      :slots="queueSlots"
      :cost="queueExpandCost"
      :coins="coins"
      :busy="busy"
      :move="moveQueueRow"
      :remove="removeQueueRow"
      :change-times="changeQueueTimes"
      :clear="clearQueue"
      :expand="expandQueue"
    />
  </header>
</template>

<script setup>
import ReferenceIcon from './ReferenceIcon.vue'
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { homesteadApi } from '@/api'
import WorkIllustration from './WorkIllustration.vue'
import CombatVitals from './CombatVitals.vue'
import { battleStatus } from './currentWorkBattle'
import StatIcon from './StatIcon.vue'
import WorkBonuses from './WorkBonuses.vue'
import WorkProgress from './WorkProgress.vue'
import ActionDialog from './ActionDialog.vue'
import MaterialIcon from './MaterialIcon.vue'
import QueueDialog from './QueueDialog.vue'
import { skillArt } from './skillArt.js'

const emit = defineEmits(['enter', 'battle', 'repeat', 'dismiss'])
const props = defineProps({
  busy: null,
  combat: null,
  attackStyle: null,
  currentAction: null,
  currentSkillKind: null,
  gatherBonusName: String,
  currentIcon: null,
  currentMaterialsOut: null,
  currentCostText: String,
  currentRunsText: null,
  currentXp: null,
  currentYieldText: null,
  compact: Function,
  workGains: { type: Array, default: () => [] },
  workTotals: { type: Array, default: () => [] },
  recent: Object,
  bonus: { type: Object, default: () => ({}) },
  buffs: { type: Array, default: () => [] },
  bonusProviderNames: { type: Object, default: () => ({}) },
  locale: null,
  pickName: null,
  pendingBattle: null,
  campaign: Object,
  arenaClock: Number,
  currentTimer: Object,
  loadoutName: String,
  queueRows: Array,
  queueSlots: Number,
  queueExpandCost: Number,
  coins: Number,
  changeQueueTimes: Function,
  clearQueue: Function,
  expandQueue: Function,
  moveQueueRow: null,
  removeQueueRow: null,
  rushTicket: null,
  rushService: null,
  serviceJob: null,
  serviceTargetName: null,
  serviceKindText: null,
  serviceRunRows: null,
  serviceRunText: null,
  stopAction: null,
})

const { t } = useI18n()
const boosts = ref(null)
const workSkill = computed(() => props.currentAction?.skill ?? props.serviceJob?.kind)
const details = ref(false)
const queueBlocked = computed(() => props.queueRows?.slice(0, -1).some((row) => !row.times))
const serviceRuns = computed(() => props.serviceRunRows?.runs || [])
const serviceKind = computed(() => props.serviceRunRows?.kind)
const finished = computed(() => !props.currentAction && !props.serviceJob && !props.pendingBattle && !props.queueRows?.length)
// 血蓝只在真的开打时跟在战况信息后面，平时不占工作栏。
const inBattle = computed(() => !!props.pendingBattle)
const battleSummary = computed(() => !!props.pendingBattle || (finished.value && !!props.campaign && !props.recent))
const status = computed(() => battleStatus(props.pendingBattle, props.campaign, props.arenaClock, t))
const showGains = ref(false)
function openSummary() {
  if (battleSummary.value) emit('battle')
  else if (finished.value) showGains.value = true
  else emit('enter')
}
const amount = (row) => (row.money ? '+' : '×') + row.qty.toLocaleString()
const freshText = computed(() => props.workGains.map((g) => g.name + ' ' + amount(g)).join(' · '))
const receiptTitle = computed(() => freshText.value || (props.workTotals.length ? t('games.homestead.queue.onlineGains') : ''))
const latestUpgrade = computed(() =>
  props.serviceJob && ['ENHANCE', 'TOOL', 'HAND'].includes(serviceKind.value) ? serviceRuns.value.at(-1) : null,
)

defineExpose({ showDetails })
function showDetails() {
  boosts.value?.closeBuff()
  details.value = true
}

// 当前工作的真实增益:预览接口按来源折出的有效值,只有实际加成大于零时才出图标。
const preview = ref(null)
let previewSeq = 0
const previewSignature = computed(() => {
  const code = props.currentAction?.code
  if (!code) return ''
  return JSON.stringify({
    code,
    providers: props.bonusProviderNames,
    bonus: props.bonus || {},
    buffs: (props.buffs || []).map((buff) => [buff.item, buff.kind, buff.target, Number(buff.bp) || 0, buff.expireAt || 0]),
  })
})
watch(
  previewSignature,
  async (signature) => {
    const code = props.currentAction?.code
    if (!signature || !code) {
      previewSeq += 1
      preview.value = null
      return
    }
    if (preview.value?.code !== code) preview.value = null
    const seq = ++previewSeq
    try {
      const result = await homesteadApi.actionPreview(code)
      if (seq === previewSeq && props.currentAction?.code === code) preview.value = result
    } catch {
      if (seq === previewSeq) preview.value = null
    }
  },
  { immediate: true },
)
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
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  grid-template-rows: 44px;
  align-items: center;
  gap: 10px;
}
.hs-now-controls {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.current-work .hs-now-main {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 12px;
}
.current-work .hs-now-text {
  flex: 0 1 auto;
  max-width: 48%;
  min-width: 0;
  border: none;
  padding: 0;
  background: none;
  text-align: start;
  cursor: pointer;
}
.current-work .hs-now-title {
  font-size: 14px;
  line-height: 20px;
}
.current-work .hs-now-sub,
.current-work .hs-now-hint {
  font-size: 12px;
  line-height: 16px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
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
/* 时间和增益各有固定位置。多出的来源横向查阅，收货不挤占它们的宽度。 */
.hs-now-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  height: 28px;
  flex: 1;
}
/* 到账只替换图格里的绝对定位数字，不参与工作条或主面板的排版。 */
.receipt-slot {
  position: relative;
  display: grid;
  place-items: center;
  width: 58px;
  height: 42px;
  padding: 0;
  border: 0;
  color: var(--gs-accent);
  background: none;
  font: inherit;
}
.receipt-slot:enabled,
.receipt-summary,
.receipt-close {
  cursor: pointer;
}
.receipt-slot:disabled,
.hs-now-text:disabled {
  opacity: 1;
  cursor: default;
}
.receipt-slot i {
  position: absolute;
  right: 1px;
  bottom: 2px;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  border: 1px solid var(--color-card);
  background: var(--gs-accent);
}
.receipt-fresh {
  --hs-material-size: 23px;
  position: absolute;
  inset: 0;
  display: grid;
  align-content: center;
  justify-items: center;
  color: var(--gs-accent);
  background: var(--color-card);
  border-radius: 9px;
  line-height: 15px;
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}
.receipt-fresh small {
  position: absolute;
  top: 0;
  right: -3px;
  color: var(--color-text-secondary);
}
.receipt-live {
  position: absolute;
  width: 1px;
  height: 1px;
  clip-path: inset(50%);
  overflow: hidden;
}
.receipt-summary,
.receipt-summary > span,
.receipt-line {
  display: flex;
  align-items: center;
  gap: 5px;
  font-variant-numeric: tabular-nums;
}
.receipt-summary,
.receipt-placeholder,
.receipt-close {
  --hs-material-size: 19px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  min-width: 0;
  background: none;
  border: 0;
  color: var(--color-text-secondary);
  padding: 0;
  font: inherit;
  font-size: 12px;
  gap: 12px;
}
.receipt-close {
  width: 32px;
  height: 32px;
  font-size: 20px;
}
.receipt-summary b,
.receipt-line b {
  color: var(--gs-accent);
}
.receipt-line {
  --hs-material-size: 30px;
  min-height: 40px;
  gap: 8px;
}
.receipt-line > span:not(.hs-material-icon):not(.hs-receipt-coin) {
  flex: 1;
}
.receipt-line small {
  color: var(--color-text-secondary);
}
.current-work .progress-space,
.current-work .work-progress {
  height: 5px;
  flex: none;
}
.hs-now-queue-chip {
  flex: none;
  min-height: 28px;
  padding: 0 9px;
  border: 1px solid var(--color-border);
  border-radius: 999px;
  background: rgba(var(--color-brand-rgb), 0.1);
  color: var(--color-text);
  font: inherit;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
}
.hs-now-queue-chip:hover {
  border-color: var(--gs-accent);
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
.hs-now-queue-chip.is-blocked {
  border-color: var(--el-color-warning);
  background: var(--el-color-warning-light-9);
}
@media (max-width: 820px) {
  .hs-shell .hs-now.current-work {
    gap: 4px;
    padding-block: 4px 5px;
  }
  .current-work .hs-now-top {
    grid-template-rows: 40px 28px;
    column-gap: 6px;
    row-gap: 3px;
  }
  .current-work .hs-now-main {
    display: contents;
  }
  .current-work .hs-now-text {
    max-width: none;
  }
  .current-work .hs-now-meta {
    grid-row: 2;
    grid-column: 1/-1;
  }
  .current-work .hs-now-title {
    font-size: 14px;
  }
  .current-work .work-scene,
  .receipt-slot {
    width: 42px;
    height: 38px;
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
}
@media (max-width: 400px) {
  .current-work .hs-now-controls {
    gap: 4px;
  }
  .current-work .el-button,
  .hs-now-queue-chip {
    padding-inline: 6px;
  }
}
@media (max-height: 480px) and (min-width: 561px) {
  .hs-shell .hs-now.current-work {
    padding-block: 2px;
    gap: 2px;
  }
  .current-work .hs-now-top {
    grid-template-rows: 40px;
  }
  .current-work .hs-now-main {
    display: flex;
  }
  .current-work .hs-now-text {
    max-width: 50%;
  }
}
</style>
