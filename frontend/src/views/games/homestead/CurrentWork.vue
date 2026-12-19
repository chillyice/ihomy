<template>
  <header class="hs-now current-work" :class="{ 'is-warn': currentMaterialsOut, 'is-idle': !currentAction && !serviceJob }">
    <div class="hs-now-top">
      <WorkIllustration v-if="skillArt[workSkill]" class="work-scene" :skill="workSkill" :paused="currentMaterialsOut" />
      <span v-else-if="!receiptOnly" class="hs-now-icon" aria-hidden="true">{{ currentAction ? currentIcon : '🛠' }}</span>
      <div class="hs-now-main">
        <button type="button" class="hs-now-text" @click="$emit('enter')">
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
        </button>
        <div class="hs-now-meta">
          <div v-if="buffIcons.length" class="hs-now-buffs" @mouseleave="clearHover">
            <div class="hs-buff-row">
              <button
                v-for="buff in buffIcons"
                :key="buff.key"
                type="button"
                class="hs-buff-icon"
                :class="{ 'is-open': activeBuff?.key === buff.key }"
                :aria-label="buff.label"
                :aria-expanded="activeBuff?.key === buff.key"
                :aria-controls="'hs-buff-popover-' + buff.key"
                @pointerenter="hoverBuff(buff.key, $event)"
                @click.stop="toggleBuff(buff.key)"
                @keydown.esc="closeBuff(buff.key)"
              >
                <span aria-hidden="true">{{ buff.icon }}</span
                ><small v-if="buff.value">+{{ bpToPercent(buff.value) }}%</small>
              </button>
            </div>
            <div
              v-if="activeBuff"
              :id="'hs-buff-popover-' + activeBuff.key"
              class="hs-buff-popover"
              role="dialog"
              :aria-label="activeBuff.label"
            >
              <b class="hs-buff-popover-title">
                {{ activeBuff.label }}
                <template v-if="activeBuff.value > 0"> +{{ bpToPercent(activeBuff.value) }}%</template>
              </b>
              <span v-for="(entry, index) in activeBuff.providers" :key="index" class="hs-buff-provider">
                <span>{{ providerText(entry) }}</span>
                <em v-if="entry.guaranteed">{{ $t('games.homestead.buffKind.RARE_GUARANTEE') }}</em>
                <em v-else>+{{ bpToPercent(entry.value) }}%</em>
              </span>
            </div>
          </div>
          <div class="hs-now-gains" :class="{ 'is-empty': !workGains.length }" role="status" aria-live="polite">
            <span
              v-for="gain in workGains"
              :key="gain.code + ':' + gain.id + ':' + gain.qty"
              class="work-gain"
              :style="{ animationDuration: gain.duration + 'ms' }"
              :title="gain.name"
            >
              <MaterialIcon :code="gain.code" />
              <span class="gain-name">{{ gain.name }}</span>
              <b>×{{ gain.qty }}</b>
              <small v-if="gain.extraYield">{{ $t('games.homestead.offline.includedYield', { n: gain.extraYield }) }}</small>
            </span>
          </div>
        </div>
      </div>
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
      <button v-if="queuePending?.length" type="button" class="hs-now-queue-chip" @click="showDetails">
        <span class="queue-chip-label">{{ $t('games.homestead.queue.workTitle', { n: queuePending.length }) }}</span>
      </button>
      <el-button v-if="currentAction || serviceJob" size="small" round :disabled="busy" @click="stopAction">
        {{ $t('games.homestead.stop') }}
      </el-button>
    </div>
    <WorkProgress v-if="currentAction || serviceJob" :timer="currentTimer" :label="$t('games.homestead.village.progress')" />
    <ActionDialog v-model="details" :title="$t('games.homestead.queue.workTitle', { n: queuePending?.length || 0 })">
      <div class="hs-work-detail">
        <div v-if="queuePending?.length" class="hs-now-queue">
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
      </div>
    </ActionDialog>
  </header>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { homesteadApi } from '@/api'
import WorkIllustration from './WorkIllustration.vue'
import WorkProgress from './WorkProgress.vue'
import MaterialIcon from './MaterialIcon.vue'
import ActionDialog from './ActionDialog.vue'
import { skillArt } from './skillArt.js'

defineEmits(['enter'])
const props = defineProps({
  bpToPercent: null,
  busy: null,
  combat: null,
  attackStyle: null,
  currentAction: null,
  currentSkillKind: null,
  currentIcon: null,
  currentMaterialsOut: null,
  currentPerMs: null,
  currentRunsText: null,
  currentXp: null,
  currentYieldText: null,
  workGains: { type: Array, default: () => [] },
  bonus: { type: Object, default: () => ({}) },
  buffs: { type: Array, default: () => [] },
  bonusProviderNames: { type: Object, default: () => ({}) },
  locale: null,
  perText: null,
  pickName: null,
  pendingBattle: null,
  currentTimer: Object,
  loadoutName: String,
  queuePending: null,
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

const { t, te } = useI18n()
const workSkill = computed(() => props.currentAction?.skill ?? props.serviceJob?.kind)
const details = ref(false)
const serviceRuns = computed(() => props.serviceRunRows?.runs || [])
const serviceKind = computed(() => props.serviceRunRows?.kind)
const receiptOnly = computed(() => props.workGains.length > 0 && !props.currentAction && !props.serviceJob && !props.pendingBattle)
const latestUpgrade = computed(() =>
  props.serviceJob && !props.workGains.length && ['ENHANCE', 'TOOL', 'HAND'].includes(serviceKind.value) ? serviceRuns.value.at(-1) : null,
)

function rowIndex(item, index) {
  const value = Number(item?.index)
  return Number.isFinite(value) ? value : index
}
function showDetails() {
  closeBuff()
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

const STAT_ICONS = {
  speedBp: '⚡',
  xpBp: '✨',
  yieldBp: '🌾',
  rareBp: '💎',
  essenceBp: '🔮',
  efficiencyBp: '♻️',
  saveBp: '🪶',
  powerBp: '⚔️',
  taskSpeedBp: '🏃',
  taskDamageBp: '🗡️',
}
const STAT_LABELS = {
  speedBp: 'speed',
  xpBp: 'xp',
  yieldBp: 'yield',
  rareBp: 'rare',
  essenceBp: 'essence',
  efficiencyBp: 'efficiency',
  saveBp: 'save',
  powerBp: 'power',
  taskSpeedBp: 'taskSpeed',
  taskDamageBp: 'taskDamage',
}
const STAT_KIND = {
  speedBp: 'SPEED',
  xpBp: 'XP',
  yieldBp: 'YIELD',
  rareBp: 'RARE',
  essenceBp: 'ESSENCE',
  efficiencyBp: 'EFFICIENCY',
  saveBp: 'SAVE',
  powerBp: 'POWER',
}
const rareItemsForAction = computed(() => {
  const action = props.currentAction
  if (!action) return []
  return [
    ...(action.rares || (action.rare ? [action.rare] : [])),
    ...(action.discoveries || []).filter((row) => !String(row.item || '').startsWith('ESSENCE_')),
  ]
})
const essenceForAction = computed(() => {
  const action = props.currentAction
  return !!action && (!!action.essence || (action.discoveries || []).some((row) => String(row.item || '').startsWith('ESSENCE_')))
})
const statKeys = computed(() => {
  const action = props.currentAction
  if (!action) return []
  const keys = ['speedBp']
  if (Number(action.xp) > 0) keys.push('xpBp')
  if (props.currentSkillKind === 'GATHER') keys.push('yieldBp')
  keys.push('rareBp')
  if (essenceForAction.value) keys.push('essenceBp')
  if (!action.battle) keys.push('efficiencyBp')
  if ((action.inputs || []).length) keys.push('saveBp')
  if (action.battle) keys.push('powerBp', 'taskSpeedBp', 'taskDamageBp')
  return keys
})
function buffMatchesTarget(buff) {
  const action = props.currentAction
  const target = buff?.target
  if (!target || target === 'ALL') return true
  if (action?.skill && target === action.skill) return true
  if (props.currentSkillKind && target === props.currentSkillKind) return true
  return false
}
const guaranteeBuffs = computed(() => (props.buffs || []).filter((buff) => buff.kind === 'RARE_GUARANTEE' && buffMatchesTarget(buff)))
function sourceLabel(source) {
  const key = 'games.homestead.preparation.' + source
  return te(key) ? t(key) : ''
}
function providerText(entry) {
  const names = entry.names.join(' · ')
  return entry.label && entry.label !== names ? `${entry.label} · ${names}` : names
}
function providerNamesFor(source, stat) {
  if (source === 'BUFF') {
    const kind = STAT_KIND[stat]
    const sameKind = (props.buffs || []).filter((buff) => buff.kind === kind || (kind === 'RARE' && buff.kind === 'RARE_GUARANTEE'))
    const targeted = sameKind.filter((buff) => buffMatchesTarget(buff))
    const names = (targeted.length ? targeted : sameKind).map((buff) => buff.name).filter(Boolean)
    return names.length ? names : [t('games.homestead.preparation.BUFF')]
  }
  const known = props.bonusProviderNames?.[source]
  if (Array.isArray(known) && known.length) return known
  if (source === 'EXPLORATION') return [t('games.homestead.preparation.EXPLORATION')]
  const key = 'games.homestead.preparation.' + source
  return te(key) ? [t(key)] : [source]
}
const buffIcons = computed(() => {
  if (!props.currentAction) return []
  const rows = Object.entries(preview.value?.bonusRows || {})
  const icons = []
  for (const stat of statKeys.value) {
    const providers = []
    let total = 0
    for (const [source, stats] of rows) {
      const value = Number(stats?.[stat]) || 0
      if (!(value > 0)) continue
      total += value
      providers.push({ label: sourceLabel(source), names: providerNamesFor(source, stat), value, guaranteed: false })
    }
    if (stat === 'rareBp' && guaranteeBuffs.value.length) {
      providers.push({
        label: sourceLabel('BUFF'),
        names: guaranteeBuffs.value.map((buff) => buff.name).filter(Boolean),
        value: 0,
        guaranteed: true,
      })
    }
    total = Number(preview.value?.bonusTotal?.[stat] ?? (total || props.bonus?.[stat] || 0))
    if (total <= 0 && !providers.length) continue
    icons.push({
      key: stat,
      icon: STAT_ICONS[stat],
      label:
        stat === 'rareBp' && !rareItemsForAction.value.length
          ? t('games.homestead.workshopLabels.inactive')
          : stat === 'rareBp' && props.currentAction.discoveries?.length
            ? t('games.homestead.workshopLabels.progress')
            : t('games.homestead.bonus.' + STAT_LABELS[stat]),
      value: total,
      providers,
    })
  }
  return icons
})
// 鼠标悬停即时展示来源,触屏点击固定展开;移动端不把 pointerenter 当成悬停。
const openBuff = ref('')
const hoverBuffKey = ref('')
const activeBuffKey = computed(() => hoverBuffKey.value || openBuff.value)
const activeBuff = computed(() => buffIcons.value.find((buff) => buff.key === activeBuffKey.value) || null)
function hoverBuff(key, event) {
  if (event?.pointerType && event.pointerType !== 'mouse') return
  hoverBuffKey.value = key
}
function clearHover() {
  hoverBuffKey.value = ''
}
function toggleBuff(key) {
  openBuff.value = openBuff.value === key ? '' : key
}
function closeBuff(key = '') {
  if (!key || hoverBuffKey.value === key) hoverBuffKey.value = ''
  if (!key || openBuff.value === key) openBuff.value = ''
}
watch(buffIcons, (icons) => {
  if (activeBuffKey.value && !icons.some((buff) => buff.key === activeBuffKey.value)) closeBuff()
})
watch(
  () => props.currentAction?.code,
  () => {
    closeBuff()
  },
)
watch(
  () => props.queuePending?.length || 0,
  (length) => {
    if (!length) details.value = false
  },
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
  gap: 8px;
  flex-wrap: nowrap;
}
.current-work .hs-now-main {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.current-work .hs-now-text {
  flex: none;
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
/* 当前增益图标与收获槽共用一行，不额外撑高工作栏。 */
.hs-now-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  height: 22px;
}
.hs-now-buffs {
  position: relative;
  flex: 0 1 auto;
  min-width: 0;
}
.hs-buff-row {
  display: flex;
  align-items: center;
  gap: 3px;
  flex-wrap: wrap;
  overflow-x: auto;
  overflow-y: hidden;
  scrollbar-width: none;
}
.hs-buff-row::-webkit-scrollbar {
  display: none;
}
.hs-buff-icon {
  flex: none;
  display: inline-grid;
  place-items: center;
  grid-auto-flow: column;
  height: 22px;
  padding: 0 3px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: rgba(var(--color-card-rgb), 0.7);
  color: var(--color-text);
  font: inherit;
  font-size: 13px;
  line-height: 1;
  cursor: pointer;
}
.hs-buff-icon.is-open,
.hs-buff-icon:hover {
  border-color: var(--gs-accent);
  background: color-mix(in srgb, var(--gs-accent) 12%, var(--color-card));
}
.hs-buff-popover {
  position: absolute;
  top: calc(100% + 4px);
  left: 0;
  z-index: var(--z-sticky);
  display: flex;
  flex-direction: column;
  gap: 4px;
  width: max-content;
  max-width: min(280px, calc(100vw - 72px));
  padding: 8px 10px;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  background: var(--color-card);
  box-shadow: 0 4px 14px rgba(var(--color-brand-rgb), 0.16);
  color: var(--color-text-secondary);
  font-size: 12px;
  white-space: normal;
}
/* 透明桥接条盖住图标行与气泡之间的 4px 空隙，鼠标移进气泡查看来源时不会先触发容器 mouseleave。 */
.hs-buff-popover::before {
  content: '';
  position: absolute;
  top: -5px;
  right: 0;
  left: 0;
  height: 5px;
}
/* 获取的物品占固定高度槽位并排展示，出现和消失都不改变工作栏与页面高度。 */
.hs-now-gains {
  display: flex;
  flex: 1 1 0;
  flex-wrap: nowrap;
  align-items: center;
  gap: 4px 6px;
  min-width: 0;
  height: 22px;
  overflow-x: auto;
  overflow-y: hidden;
  scrollbar-width: none;
}
.hs-now-gains::-webkit-scrollbar {
  display: none;
}
.work-gain {
  --hs-material-size: 18px;
  display: inline-flex;
  flex: 0 0 auto;
  align-items: center;
  gap: 3px;
  max-width: 100%;
  padding: 0 6px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: rgba(var(--color-card-rgb), 0.7);
  font-size: 12px;
  font-weight: 600;
  line-height: 20px;
  color: var(--color-text);
  white-space: nowrap;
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
  0% {
    opacity: 0;
  }
  10%,
  82% {
    opacity: 1;
  }
  100% {
    opacity: 0;
  }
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
/* 工作队列弹窗:工作栏已经直接展示增益与收工，这里只做队列排布。 */
.hs-work-detail {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.hs-work-detail .hs-now-queue {
  flex-direction: column;
  align-items: stretch;
  gap: 5px;
  padding-top: 0;
  border-top: 0;
  font-size: 12px;
}
.hs-work-detail .hs-now-queue-item {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 5px;
  padding: 4px 7px;
  line-height: 20px;
}
.hs-work-detail .hs-now-queue-ops {
  margin-left: auto;
}
.hs-buff-popover-title {
  color: var(--color-text);
  font-size: 12.5px;
}
.hs-buff-provider {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
  line-height: 18px;
}
.hs-buff-provider em {
  flex: none;
  font-style: normal;
  font-variant-numeric: tabular-nums;
  color: var(--gs-accent);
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
