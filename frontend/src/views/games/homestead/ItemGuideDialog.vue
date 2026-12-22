<template>
  <ActionDialog
    sheet
    :model-value="!!guide"
    modal-class="hs-guide-overlay"
    :title="guide?.name || ''"
    @update:model-value="$emit('dismiss')"
  >
    <template #header="{ titleId }">
      <header v-if="guide" class="detail-head">
        <span class="detail-icon" aria-hidden="true">
          <GearIcon v-if="guide.tool || gear" :code="guide.code" :tier="guide.tier" :fallback="guide.icon" />
          <template v-else>
            <ReferenceIcon :code="guide.code" :size="60" />
            <span class="detail-glyph">{{ guide.icon }}</span>
          </template>
        </span>
        <div>
          <h2 :id="titleId">
            {{ guide.name }}<strong v-if="guide.enhance > 0"> +{{ guide.enhance }}</strong>
          </h2>
          <div class="detail-meta">
            <b v-if="guide.tier" :title="$t('games.homestead.gear.toolTierLabel')">T{{ guide.tier }}</b>
            <span v-if="guide.rarityName || gear?.qualityText">{{ guide.rarityName || gear.qualityText }}</span>
            <span>{{ guide.slotName || $t('games.homestead.' + (special ? 'bagSection.' : 'category.') + guide.category) }}</span>
            <span v-if="guide.tool?.crowned" :title="$t('games.homestead.gear.crowned')">👑</span>
            <span v-if="gear?.locked" :title="$t('games.homestead.compareGear.locked')">🔒</span>
            <span v-if="guide.wornSlot" class="worn">✓ {{ $t('games.homestead.gear.worn') }}</span>
            <span v-if="guide.qty != null && (guide.qty || special)">×{{ guide.qty.toLocaleString() }}</span>
            <span v-if="guide.price > 0" :title="$t('games.homestead.guide.price')"
              ><ReferenceIcon code="COIN" :size="18" /> {{ guide.price.toLocaleString() }}</span
            >
            <span v-if="guide.kind === 'CHEST'"><ReferenceIcon code="EXPLORE_POINTS" :size="18" /> {{ guide.badge }}</span>
          </div>
        </div>
      </header>
    </template>
    <template v-if="guide">
      <div v-if="canBack || hasLinks" class="detail-nav">
        <button
          v-if="canBack"
          type="button"
          class="hs-mini"
          :aria-label="$t('games.homestead.materialsPlan.prevGuide')"
          @click="$emit('back')"
        >
          ←
        </button>
        <div v-if="hasLinks" class="action-tabs">
          <button type="button" :aria-pressed="!links" @click="links = false">{{ $t('games.homestead.guide.details') }}</button>
          <button type="button" :aria-pressed="links" @click="links = true">{{ $t('games.homestead.guide.links') }}</button>
        </div>
      </div>
      <div v-if="links && hasLinks" class="detail-links">
        <template v-for="group in ['sources', 'uses']" :key="group">
          <template v-if="guide[group]?.length">
            <h3 class="hs-guide-title">{{ $t('games.homestead.guide.' + group) }}</h3>
            <ul class="hs-guide-list">
              <li v-for="line in expanded[group] ? guide[group] : guide[group].slice(0, 4)" :key="line.text">
                <button
                  v-if="line.target"
                  type="button"
                  class="hs-guide-link"
                  :title="$t('games.homestead.guide.jumpHint')"
                  @click="$emit('jump', line.target)"
                >
                  <ReferenceIcon
                    :code="line.target.output || line.target.item || line.target.focus || line.target.code"
                    :skill="line.target.code || line.target.skill"
                    :monster="line.target.monster"
                    :size="18"
                  />{{ line.text }}<span class="hs-guide-arrow" aria-hidden="true">›</span>
                </button>
                <span v-else>{{ line.text }}</span>
              </li>
            </ul>
            <button
              v-if="guide[group]?.length > 4"
              type="button"
              class="hs-mini"
              :aria-expanded="!!expanded[group]"
              @click="expanded[group] = !expanded[group]"
            >
              {{ expanded[group] ? $t('games.homestead.codex.less') : $t('games.homestead.codex.more', { n: guide[group]?.length - 4 }) }}
            </button>
          </template>
        </template>
        <template v-if="guide.related?.length">
          <h3 class="hs-guide-title">{{ $t('games.homestead.guide.related') }}</h3>
          <div v-for="group in guide.related" :key="group.label" class="hs-guide-related">
            <p class="hs-guide-related-label">{{ group.label }}</p>
            <div class="hs-recipe-line">
              <button v-for="row in group.rows" :key="row.code" type="button" class="hs-mini" @click="$emit('inspect', row.code)">
                <ReferenceIcon :code="row.code" />{{ row.name }}<template v-if="row.qty"> ×{{ row.qty }}</template>
              </button>
            </div>
          </div>
        </template>
        <div v-if="hasChain" class="hs-guide-chain">
          <button type="button" class="hs-mini" @click="$emit('chain', guide.code)">
            {{ $t('games.homestead.chain.open') }}
          </button>
        </div>
      </div>
      <div v-else class="detail-body">
        <select
          v-if="guide.instances?.length > 1"
          :aria-label="$t('games.homestead.guide.chooseGear')"
          :value="guide.piece?.id || ''"
          @change="$emit('choose', Number($event.target.value))"
        >
          <option value="" disabled>{{ $t('games.homestead.guide.chooseGear') }}</option>
          <option v-for="piece in guide.instances" :key="piece.id" :value="piece.id">
            {{
              [
                piece.qualityText,
                piece.enhance > 0 && '+' + piece.enhance,
                piece.auxName,
                piece.wornSlot && $t('games.homestead.gear.worn'),
                '#' + piece.id,
              ]
                .filter(Boolean)
                .join(' · ')
            }}
          </option>
        </select>
        <p v-if="guide.source" class="detail-desc">
          <strong>{{ $t('games.homestead.bagWallet.source') }} · </strong>{{ guide.source }}
        </p>
        <p v-if="guide.desc" class="detail-desc">{{ guide.desc }}</p>
        <p v-if="guide.info">{{ guide.info }}</p>
        <section v-if="stats.length">
          <h3>{{ $t('games.homestead.guide.attributes') }}</h3>
          <div class="metrics">
            <div v-for="stat in stats" :key="stat.id" class="metric">
              <StatIcon :code="stat.id" :size="20" />
              <span>{{ stat.name }}</span
              ><b>{{ stat.text }}</b>
            </div>
          </div>
        </section>
        <section
          class="bonuses"
          v-if="guide.bonuses?.length || guide.bonusText || guide.trail || hasArt || gear?.bagTiers || gear?.setName"
        >
          <h3>{{ $t('games.homestead.gear.toolBonusLabel') }}</h3>
          <div v-if="guide.bonuses?.length" class="metrics">
            <div v-for="bonus in guide.bonuses" :key="bonus.code + (bonus.target || '')" class="metric">
              <StatIcon :code="bonus.code" :size="20" />
              <span>{{ bonusName(bonus) }}</span>
              <b>{{ bonus.code === 'wearGuard' ? '−' : '+' }}{{ bonus.code === 'capHours' ? bonus.bp + ' h' : percentText(bonus.bp) }}</b>
            </div>
          </div>
          <p v-if="guide.bonusText"><StatIcon v-if="guide.bonusIcon" :code="guide.bonusIcon" :size="20" /> {{ guide.bonusText }}</p>
          <p v-if="guide.trail">{{ $t('games.homestead.trailLink.tactics.' + guide.trail) }}</p>
          <WeaponStyle v-if="hasArt" :row="gear" compact />
          <p v-if="gear?.setName">{{ $t('games.homestead.gear.setOf', { name: gear.setName }) }}</p>
          <CarryTiers v-if="gear?.bagTiers" :tiers="gear.bagTiers" :family="gear.family" :instance="gear" />
        </section>
        <dl v-if="materials.length || guide.skillName" class="detail-facts">
          <template v-if="materials.length">
            <dt>{{ $t('games.homestead.gear.toolAuxLabel') }}</dt>
            <dd>
              <button v-for="code in materials" :key="code" type="button" class="material-link" @click="$emit('inspect', code)">
                <ReferenceIcon :code="code" :size="24" />{{ itemName(code) || code }} ›
              </button>
            </dd>
          </template>
          <template v-if="guide.skillName">
            <dt>{{ $t('games.homestead.gear.toolSkillLabel') }}</dt>
            <dd><ReferenceIcon :skill="guide.skill" :size="22" />{{ guide.skillName }}</dd>
          </template>
        </dl>
        <slot />
      </div>
    </template>
  </ActionDialog>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { groupedStats, percentText, statKey } from '@/utils/games/homesteadStats'
import ActionDialog from './ActionDialog.vue'
import ReferenceIcon from './ReferenceIcon.vue'
import GearIcon from './GearIcon.vue'
import StatIcon from './StatIcon.vue'
import WeaponStyle from './WeaponStyle.vue'
import CarryTiers from './CarryTiers.vue'
import { workArt } from './artMessages'
import { BONUS_META } from './toolBonuses'

const props = defineProps({ guide: Object, hasChain: Boolean, canBack: Boolean, itemName: Function, targetLabel: Function })
defineEmits(['dismiss', 'jump', 'inspect', 'chain', 'back', 'choose'])
const links = defineModel('links', { type: Boolean, default: false })
const { t } = useI18n()
const gear = computed(() => props.guide?.equipment)
const special = computed(() => ['CHEST', 'CURRENCY'].includes(props.guide?.kind))
const hasLinks = computed(() => props.hasChain || ['sources', 'uses', 'related'].some((key) => props.guide?.[key]?.length))
const materials = computed(() => [...new Set(Object.values(props.guide?.materials || {}).filter(Boolean))])
const hasArt = computed(() => {
  const row = gear.value
  return row && (row.attackType || row.branch || row.special || row.code === 'STAR_SABRE' || workArt(row))
})
const stats = computed(() => {
  const rows = groupedStats(gear.value?.stats).flatMap((group) => group.rows.map((row) => ({ ...row, name: t(statKey(row.id)) })))
  if (gear.value?.power > 0) rows.unshift({ id: 'powerBp', name: t('games.homestead.bonus.power'), text: gear.value.power })
  return rows
})
function bonusName({ code, target }) {
  const name = code === 'wearGuard' ? t('games.homestead.buffKind.WEAR_GUARD') : t('games.homestead.bonus.' + BONUS_META[code].label)
  if (!target) return name
  const phase = target.match(/(?:^|_)(PREP|MIX|MATURE|FINISH)$/)?.[1]
  return (phase ? t('games.homestead.remake.phases.' + phase) : props.targetLabel(target)) + ' · ' + name
}
const expanded = ref({})
watch(
  () => props.guide?.code,
  () => {
    expanded.value = {}
  },
)
</script>

<style>
.el-overlay.hs-guide-overlay {
  z-index: calc(var(--z-overlay) + 1) !important;
}
.hs-guide-overlay .hs-action-dialog {
  --el-dialog-margin-top: 0px;
}
.hs-guide-overlay .detail-body :is(.hs-inst-acts, .hs-item-acts) {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 96px), 1fr));
  gap: 7px;
  margin: 0;
}
.hs-guide-overlay .detail-body :is(.hs-inst-acts, .hs-item-acts):empty {
  display: none;
}
.hs-guide-overlay .detail-body .hs-mini,
.hs-guide-overlay .detail-links .hs-mini {
  height: auto;
  min-height: 34px;
  padding: 6px 9px;
  line-height: 1.4;
  white-space: normal;
  overflow-wrap: anywhere;
  font-size: 13px;
}
</style>
<style scoped>
.detail-head {
  display: flex;
  align-items: center;
  gap: 14px;
  min-width: 0;
  color: var(--color-text);
  font-variant-numeric: tabular-nums;
}
.detail-icon {
  display: grid;
  place-items: center;
  flex: none;
  width: 74px;
  height: 74px;
  font-size: 52px;
  line-height: 1;
  background: var(--color-card-2);
  border: 1px solid var(--color-border);
  border-radius: 14px;
}
.detail-icon .reference-icon {
  margin: 0;
}
html:not(.ht-mode) .reference-icon + .detail-glyph {
  display: none;
}
.detail-head h2 {
  margin: 0;
  font-size: 20px;
  line-height: 1.28;
  overflow-wrap: anywhere;
}
.detail-head strong,
.detail-meta b,
.worn,
.metric b,
.material-link {
  color: var(--gs-accent);
}
.detail-meta {
  display: flex;
  gap: 3px 10px;
  align-items: center;
  flex-wrap: wrap;
  font-size: 12px;
  line-height: 1.45;
  color: var(--color-text-secondary);
  margin-top: 5px;
}
.detail-meta b {
  font-weight: 750;
}
.detail-nav {
  display: flex;
  gap: 8px;
  align-items: center;
  margin-bottom: 12px;
}
.detail-nav .action-tabs {
  flex: 1;
}
.detail-body,
.detail-links {
  font-size: 13px;
  line-height: 1.55;
  overflow-wrap: anywhere;
}
.detail-body {
  display: grid;
  gap: 10px;
  grid-template-columns: minmax(0, 1fr);
}
.detail-body p,
.detail-body h3,
.detail-facts,
.detail-facts dd {
  margin: 0;
}
.detail-desc,
.detail-facts dt {
  color: var(--color-text-secondary);
}
.detail-body h3 {
  font-size: 13px;
  line-height: 1.5;
  margin-bottom: 5px;
}
.detail-body select {
  max-width: 100%;
  height: 34px;
  background: var(--color-card);
  border: 1px solid var(--color-border);
  border-radius: 8px;
  color: inherit;
}
.metrics {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 150px), 1fr));
  gap: 4px 18px;
  font-variant-numeric: tabular-nums;
}
.detail-body .bonuses :deep(.arts) {
  margin: 4px 0 0;
  border: none;
  padding: 0;
  background: none;
}
.detail-body .bonuses :deep(.weapon-style) {
  margin-top: 4px;
}
.metric {
  display: flex;
  align-items: center;
  gap: 6px;
  min-height: 26px;
}
.metric b {
  margin-left: auto;
  white-space: nowrap;
}
.detail-facts {
  display: grid;
  grid-template-columns: max-content minmax(0, 1fr);
  align-items: center;
  gap: 8px 18px;
  padding-top: 10px;
  border-top: 1px solid var(--color-border);
}
.detail-facts dd,
.material-link {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
}
.material-link {
  border: none;
  background: none;
  cursor: pointer;
  font: inherit;
  padding: 0;
  text-align: start;
}
.material-link:hover {
  text-decoration: underline;
}
@media (max-width: 420px) {
  .detail-head {
    gap: 10px;
  }
  .detail-head h2 {
    font-size: 18px;
  }
  .detail-icon {
    width: 64px;
    height: 64px;
    font-size: 48px;
  }
  .metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    column-gap: 12px;
  }
  .metric {
    font-size: 12px;
    gap: 4px;
  }
}
@media (max-width: 350px) {
  .metrics {
    grid-template-columns: 1fr;
  }
}
.hs-guide-title {
  margin: 12px 0 6px;
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text);
}
.hs-guide-list {
  display: grid;
  gap: 4px;
  margin: 0 0 10px;
  padding-left: 16px;
}
.hs-guide-link {
  padding: 0;
  border: 0;
  border-bottom: 1px dashed currentColor;
  background: none;
  font: inherit;
  text-align: left;
  color: var(--gs-accent);
  cursor: pointer;
}
.hs-guide-link:hover {
  border-bottom-style: solid;
}
.hs-guide-arrow {
  margin-left: 2px;
}
.hs-guide-related {
  margin: 0 0 8px;
}
.hs-guide-related-label {
  margin: 0 0 4px;
  font-size: 12px;
  color: var(--color-text-tertiary);
}
.hs-guide-chain {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px dashed var(--hs-line-soft);
}
</style>
