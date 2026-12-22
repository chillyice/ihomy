<template>
  <div v-if="buffIcons.length" ref="root" class="hs-now-buffs" :class="{ sheet }" @mouseleave="clearHover">
    <div class="hs-buff-row">
      <button
        v-for="buff in buffIcons"
        :key="buff.key"
        type="button"
        class="hs-buff-icon"
        :data-stat="buff.key"
        :class="{ 'is-open': activeBuff?.key === buff.key, 'is-inactive': buff.inactive }"
        :aria-label="buff.label"
        :aria-expanded="activeBuff?.key === buff.key"
        :aria-controls="popupId + buff.key"
        @pointerenter="hoverBuff(buff.key, $event)"
        @click.stop="toggleBuff(buff.key)"
        @keydown.esc.stop="closeBuff(buff.key)"
      >
        <StatIcon :code="buff.key" />
        <span class="hs-buff-glyph" aria-hidden="true">{{ buff.icon }}</span>
        <small v-if="buff.value">+{{ bpToPercent(buff.value) }}%</small>
      </button>
    </div>
    <div v-if="activeBuff" :id="popupId + activeBuff.key" class="hs-buff-popover" role="dialog" :aria-label="activeBuff.label">
      <b class="hs-buff-popover-title">
        {{ activeBuff.label }}
        <template v-if="activeBuff.value > 0"> +{{ bpToPercent(activeBuff.value) }}%</template>
      </b>
      <span v-if="activeBuff.inactive">{{ $t('games.homestead.workshopLabels.inactive') }}</span>
      <span v-if="activeBuff.key === 'yieldBp' && example">{{ example }}</span>
      <span v-if="activeBuff.key === 'gatherProcessBp'">
        <template v-if="gatherBonusName">{{ gatherBonusName }} ×1 · </template>
        {{ $t('games.homestead.meal.extraHint') }}
      </span>
      <span v-for="(entry, index) in activeBuff.providers" :key="index" class="hs-buff-provider">
        <span>{{ providerText(entry) }}</span>
        <em v-if="entry.guaranteed">{{ $t('games.homestead.buffKind.RARE_GUARANTEE') }}</em>
        <em v-else>+{{ bpToPercent(entry.value) }}%</em>
      </span>
    </div>
  </div>
</template>
<script setup>
import { computed, ref, toRef, useId, watch, onBeforeUnmount } from 'vue'
import { useI18n } from 'vue-i18n'
import StatIcon from './StatIcon.vue'
import { bpToPercent } from '@/utils/games/homestead'
import { matchesMeal } from '@/utils/games/homesteadMeals'
const props = defineProps({
  currentAction: Object,
  currentSkillKind: String,
  gatherBonusName: String,
  bonus: Object,
  buffs: Array,
  preview: Object,
  bonusProviderNames: { type: Object, default: () => ({}) },
  sheet: Boolean,
  example: String,
  tool: String,
  changedOutfit: Boolean,
})
const { t, te } = useI18n()
const preview = toRef(props, 'preview')
const popupId = 'hs-buff-' + useId() + '-'
const root = ref(null)
function outside(e) {
  if (!root.value?.contains(e.target)) closeBuff()
}
const STAT_ICONS = {
  speedBp: '⚡',
  sellBonusBp: '🪙',
  xpBp: '✨',
  yieldBp: '🌾',
  gatherProcessBp: '🪵',
  rareBp: '💎',
  essenceBp: '🔮',
  efficiencyBp: '♻️',
  saveBp: '🪶',
  powerBp: '⚔️',
  taskWorkSpeedBp: '🏃',
  taskWorkXpBp: '✨',
  taskDamageBp: '🗡️',
}
const STAT_LABELS = {
  speedBp: 'speed',
  sellBonusBp: 'sell',
  xpBp: 'xp',
  yieldBp: 'yield',
  gatherProcessBp: 'gatherProcess',
  rareBp: 'rare',
  essenceBp: 'essence',
  efficiencyBp: 'efficiency',
  saveBp: 'save',
  powerBp: 'power',
  taskWorkSpeedBp: 'taskWorkSpeed',
  taskWorkXpBp: 'taskWorkXp',
  taskDamageBp: 'taskDamage',
}
const STAT_KIND = {
  speedBp: 'SPEED',
  sellBonusBp: 'SELL_BONUS',
  xpBp: 'XP',
  yieldBp: 'YIELD',
  gatherProcessBp: 'GATHER_PROCESS',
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
  if (Number(action.xp) > 0 && !preview.value?.maxed) keys.push('xpBp')
  if (props.currentSkillKind === 'GATHER') keys.push('yieldBp')
  if (action.gatherBonus && (preview.value?.gatherBonus?.chancePpm ?? props.bonus?.gatherProcessBp) > 0) keys.push('gatherProcessBp')
  keys.push('rareBp')
  if (essenceForAction.value) keys.push('essenceBp')
  if (!action.battle) keys.push('efficiencyBp')
  if ((action.inputs || []).length) keys.push('saveBp')
  if (props.sheet) keys.push('sellBonusBp')
  if (action.battle) keys.push('powerBp', 'taskDamageBp')
  return keys
})
function buffMatchesTarget(buff) {
  return matchesMeal(buff, props.currentAction?.skill, props.currentSkillKind)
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
function buffProvider(buff) {
  return [buff.name, buff.targetName, buff.timeLeft].filter(Boolean).join(' · ')
}
function providerNamesFor(source, stat) {
  if (source === 'BUFF') {
    const kind = STAT_KIND[stat]
    const sameKind = (props.buffs || []).filter((buff) => buff.kind === kind)
    const targeted = sameKind.filter((buff) => buffMatchesTarget(buff))
    const names = targeted.map(buffProvider).filter(Boolean)
    return names.length ? names : [t('games.homestead.preparation.BUFF')]
  }
  if (props.tool && source === 'TOOL') return [props.tool]
  if (props.changedOutfit && ['TOOL', 'OFFHAND'].includes(source)) return [sourceLabel(source)]
  const known = props.bonusProviderNames?.[source]
  if (Array.isArray(known) && known.length) return known
  if (source === 'EXPLORATION') return [t('games.homestead.preparation.EXPLORATION')]
  const key = 'games.homestead.preparation.' + source
  return te(key) ? [t(key)] : [source]
}
function providerBreakdown(source, stat, value) {
  const keys = source === 'GEAR' ? ['GEAR/', 'SET/'] : source === 'BUILDING' ? ['BUILDING/'] : []
  const details = Object.entries(preview.value?.bonusDetails || {})
    .filter(([code, stats]) => keys.some((prefix) => code.startsWith(prefix)) && stats[stat] > 0 && props.bonusProviderNames[code])
    .map(([code, stats]) => ({ label: sourceLabel(source), names: [props.bonusProviderNames[code]], value: stats[stat] }))
  // 新旧端短暂混用或口径不一致时保留可靠的总数，不臆测哪件装备贡献了多少。
  if (details.length && details.reduce((sum, row) => sum + row.value, 0) === value) return details
  return [{ label: sourceLabel(source), names: providerNamesFor(source, stat), value }]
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
      providers.push(...providerBreakdown(source, stat, value))
    }
    if (stat === 'rareBp' && guaranteeBuffs.value.length) {
      providers.push({
        label: sourceLabel('BUFF'),
        names: guaranteeBuffs.value.map(buffProvider).filter(Boolean),
        value: 0,
        guaranteed: true,
      })
    }
    total = Number(preview.value?.bonusTotal?.[stat] || total || props.bonus?.[stat] || 0)
    if (stat === 'gatherProcessBp' && preview.value?.gatherBonus) total = preview.value.gatherBonus.chancePpm / 100
    if (total <= 0 && !providers.length) continue
    icons.push({
      key: stat,
      icon: STAT_ICONS[stat],
      inactive: stat === 'rareBp' && !rareItemsForAction.value.length,
      label:
        stat === 'rareBp' && rareItemsForAction.value.length && props.currentAction.discoveries?.length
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

watch(openBuff, (key) => {
  if (key) document.addEventListener('pointerdown', outside, true)
  else document.removeEventListener('pointerdown', outside, true)
})
onBeforeUnmount(() => document.removeEventListener('pointerdown', outside, true))
defineExpose({ closeBuff })
</script>
<style scoped>
html:not(.ht-mode) .hs-stat-icon + .hs-buff-glyph {
  display: none;
}
.hs-buff-icon.is-inactive:not(.is-open) {
  color: var(--color-text-secondary);
  background: transparent;
  border-style: dashed;
  filter: grayscale(0.7);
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
  flex-wrap: nowrap;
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
  gap: 2px;
  min-height: 26px;
  padding: 0 4px;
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

.hs-now-buffs.sheet {
  flex: 1;
  min-width: 0;
}
.sheet .hs-buff-row {
  flex-wrap: wrap;
  gap: 5px;
}
.sheet .hs-buff-icon {
  min-height: 32px;
  padding: 3px 6px;
  gap: 3px;
  background: var(--hs-tone);
  border-color: transparent;
  border-radius: 8px;
}
.sheet .hs-buff-icon:hover,
.sheet .hs-buff-icon.is-open {
  border-color: var(--gs-accent);
}
.hs-buff-icon small {
  font-size: 11px;
  font-variant-numeric: tabular-nums;
}
.sheet .hs-buff-popover {
  top: auto;
  bottom: calc(100% + 4px);
  max-width: min(275px, 100%);
  overflow-wrap: anywhere;
}
.sheet .hs-buff-popover::before {
  top: auto;
  bottom: -5px;
}
.hs-buff-popover {
  line-height: 1.55;
}
@media (max-width: 820px) {
  .hs-buff-icon {
    padding-inline: 3px;
  }
  .hs-buff-icon small {
    font-size: 10px;
  }
  .sheet .hs-buff-icon small {
    font-size: 11px;
  }
}
</style>
