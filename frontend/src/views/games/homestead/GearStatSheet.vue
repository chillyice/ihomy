<template>
  <el-dialog
    :model-value="open"
    class="dialog-lg gs-sheet"
    append-to="#homestead-action-layer"
    :title="$t('games.homestead.gear.statsTitle')"
    @update:model-value="$emit('update:open', $event)"
  >
    <p class="gs-hint">{{ $t('games.homestead.gear.statsHint') }}</p>
    <label class="gs-pick">
      <span>{{ $t('games.homestead.gear.statsSkill') }}</span>
      <select :value="skill" @change="$emit('update:skill', $event.target.value)">
        <option value="">{{ $t('games.homestead.gear.statsGlobal') }}</option>
        <option v-for="row in skills" :key="row.code" :value="row.code">{{ row.name }}</option>
      </select>
    </label>
    <p v-if="!skill" class="gs-note">{{ $t('games.homestead.gear.statsGlobalOnly') }}</p>

    <p v-if="loading" class="gs-note" role="status">{{ $t('common.loading') }}</p>
    <template v-else-if="sheet">
      <p v-if="sheet.reference" class="gs-note">
        {{
          $t('games.homestead.compareGear.' + (sheet.reference.active ? 'activeRef' : 'sampleRef'), {
            name: pickName(sheet.reference, locale),
            n: sheet.reference.level,
          })
        }}
      </p>
      <section class="gs-block">
        <h3 class="gs-title">{{ $t('games.homestead.gear.statsCombat') }}</h3>
        <dl class="gs-rows">
          <div v-for="row in overviewRows" :key="row.code">
            <dt><StatIcon :code="row.code" /> {{ row.label }}</dt>
            <dd>{{ row.value }}</dd>
          </div>
        </dl>
      </section>

      <section v-for="block in statBlocks" :key="block.group" class="gs-block">
        <h3 class="gs-title">{{ $t('games.homestead.statGroup.' + block.group) }}</h3>
        <div class="gs-chips">
          <div v-for="row in block.rows" :key="row.id" class="gs-chip">
            <small><StatIcon :code="row.id" /> {{ $t(statKey(row.id)) }}</small>
            <b>{{ row.text }}</b>
          </div>
        </div>
      </section>
      <p v-if="!statBlocks.length" class="gs-note">{{ $t('games.homestead.gear.statsNone') }}</p>

      <section class="gs-block">
        <h3 class="gs-title">{{ $t('games.homestead.gear.statsWork') }}</h3>
        <dl class="gs-rows">
          <div v-for="row in workRows" :key="row.code">
            <dt><StatIcon :code="row.code" /> {{ row.label }}</dt>
            <dd>{{ row.value }}</dd>
          </div>
        </dl>
      </section>

      <section class="gs-block">
        <h3 class="gs-title">{{ $t('games.homestead.gear.statsSources') }}</h3>
        <dl class="gs-rows gs-sources">
          <div v-for="(row, i) in sourceRows" :key="row.id || row.building || row.label + i">
            <dt>{{ row.label }}</dt>
            <dd><PlaceArt v-if="row.building" :code="row.building" :size="18" /> {{ row.value }}</dd>
          </div>
        </dl>
        <p v-if="!sourceRows.length" class="gs-note">{{ $t('games.homestead.preparation.noBonuses') }}</p>
      </section>
    </template>
  </el-dialog>
</template>

<script setup>
// 全部属性弹窗:战斗/生产两块数字来自 /game/homestead/stats(服务端把所有增益折进 Bonus),
// 战斗区先给派生值(生命/伤害/命中这些),再按 CombatStat 四组列装备合计;
// 这里的「增益来源」只是把快照里能看明白的条目列出来(buff / 套装档位 / 副手 / 加冕 / 行囊 / 场地)。
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { workSourceRows } from '@/utils/games/homesteadComparison'
import { matchesMeal } from '@/utils/games/homesteadMeals'
import { pickName } from '@/utils/games/homestead'
import { groupedStats, percentText, statKey } from '@/utils/games/homesteadStats.js'
import PlaceArt from './PlaceArt.vue'
import StatIcon from './StatIcon.vue'

const props = defineProps({
  open: Boolean,
  loading: Boolean,
  sheet: Object,
  providers: { type: Object, default: () => ({}) },
  skills: { type: Array, default: () => [] },
  skill: { type: String, default: '' },
  buffRows: { type: Array, default: () => [] },
  setRows: { type: Array, default: () => [] },
  carryBags: { type: Array, default: () => [] },
  buildings: { type: Array, default: () => [] },
})
defineEmits(['update:open', 'update:skill'])

const { t, locale } = useI18n()

/** 万分比 → 百分比文本,去掉多余的 0(1250 → 12.5,2000 → 20) */
const percent = percentText

/** 派生概览:这些是打折后真正参与结算的数字,和装备合计分开看 */
const overviewRows = computed(() => {
  const sheet = props.sheet
  const combat = sheet?.combat || {}
  return [
    { code: 'powerBp', label: t('games.homestead.gear.statsPower'), value: Number(sheet?.power) || 0 },
    { code: 'HP', label: t('games.homestead.gear.statsHpMax'), value: Number(combat.maxHp) || 0 },
    { code: 'MP', label: t('games.homestead.gear.statsMpMax'), value: Number(combat.mpMax) || 0 },
    { code: 'ATK', label: t('games.homestead.gear.statsDamage'), value: Number(combat.damage) || 0 },
    { code: 'ATK_SPEED', label: t('games.homestead.gear.statsSpeed'), value: (Number(combat.speedBp) || 0) / 10000 + '×' },
    { code: 'CRIT', label: t('games.homestead.gear.statsCrit'), value: percent(combat.critBp) },
    { code: 'ACCURACY', label: t('games.homestead.gear.statsHit'), value: percent(combat.hitBonusBp) },
    { code: 'evadeBp', label: t('games.homestead.gear.statsEvade'), value: percent(combat.evadeBp) },
    { code: 'physicalResistBp', label: t('games.homestead.gear.statsResistP'), value: percent(combat.physicalResistBp) },
    { code: 'magicResistBp', label: t('games.homestead.gear.statsResistM'), value: percent(combat.magicResistBp) },
  ]
})

/** 装备合计按目录四组切开,只列非零项(背包/任务孤品没有战斗属性) */
const statBlocks = computed(() => groupedStats(props.sheet?.stats))

const workRows = computed(() => {
  const bonus = props.sheet?.bonus || {}
  return [
    { code: 'speedBp', label: t('games.homestead.bonus.speed'), value: percent(bonus.speedBp) },
    { code: 'xpBp', label: t('games.homestead.bonus.xp'), value: percent(bonus.xpBp) },
    { code: 'yieldBp', label: t('games.homestead.bonus.yield'), value: percent(bonus.yieldBp) },
    ...(bonus.gatherProcessBp > 0
      ? [{ code: 'gatherProcessBp', label: t('games.homestead.bonus.gatherProcess'), value: percent(bonus.gatherProcessBp) }]
      : []),
    { code: 'rareBp', label: t('games.homestead.bonus.rare'), value: percent(bonus.rareBp) },
    { code: 'essenceBp', label: t('games.homestead.bonus.essence'), value: percent(bonus.essenceBp) },
    { code: 'efficiencyBp', label: t('games.homestead.bonus.efficiency'), value: percent(bonus.efficiencyBp) },
    { code: 'saveBp', label: t('games.homestead.bonus.save'), value: percent(bonus.saveBp) },
    { code: 'sellBonusBp', label: t('games.homestead.bonus.sell'), value: percent(bonus.sellBonusBp) },
    {
      code: 'capHours',
      label: t('games.homestead.bonus.cap'),
      value: t('games.homestead.bonusCap', { label: '', h: Number(bonus.capHours) || 0 }).trim(),
    },
    {
      code: 'taskWorkSpeedBp',
      label: t('games.homestead.gear.statsTaskWorkSpeed'),
      value: percent(bonus.taskWorkSpeedBp),
    },
    { code: 'taskWorkXpBp', label: t('games.homestead.gear.statsTaskWorkXp'), value: percent(bonus.taskWorkXpBp) },
    { code: 'taskDamageBp', label: t('games.homestead.gear.statsTaskDamage'), value: percent(bonus.taskDamageBp) },
  ]
})

/** 来源清单只列「此刻真的在起作用」的条目,数值口径与上面两块一致 */
const sourceRows = computed(() => {
  const sheet = props.sheet || {}
  const skill = props.skills.find((row) => row.code === props.skill)
  const rows = workSourceRows(sheet.sources, props.providers, t)
  const buffs = props.buffRows.filter((buff) => matchesMeal(buff, skill?.code, skill?.kind))
  const separate = (buff) => ['RARE_GUARANTEE', 'REGEN_HP', 'REGEN_MP'].includes(buff.kind)
  const meal = rows.find((row) => row.id === 'BUFF')
  const providers = buffs.filter((buff) => !separate(buff))
  if (meal && providers.length) {
    meal.label = providers.map((buff) => buff.name + ' · ' + buff.timeLeft).join(t('games.homestead.listSep'))
  }
  for (const buff of buffs) {
    if (!sheet.sources || separate(buff)) rows.push({ label: buff.name, value: [buff.effect, buff.timeLeft].filter(Boolean).join(' · ') })
  }
  for (const set of props.setRows) {
    if (sheet.sources && rows.some((row) => row.id === 'SET/' + set.code)) continue
    for (const step of set.steps.filter((one) => one.active)) {
      rows.push({ label: set.name + ' ' + t('games.homestead.gear.setPieces', { n: step.pieces }), value: step.text })
    }
  }
  for (const set of sheet.crownedSets || []) {
    const match = props.setRows.find((row) => row.code === set)
    rows.push({ label: t('games.homestead.gear.statsCrownedSets'), value: match ? match.name : set })
  }
  const offhand = sheet.offhand
  if (offhand?.code && offhand.rank > 0 && !sheet.sources?.OFFHAND) {
    rows.push({
      label: t('games.homestead.gear.statsOffhand'),
      value:
        t('games.homestead.hands.' + offhand.code) +
        (offhand.rank ? ' · ' + t('games.homestead.toolTier', { n: offhand.rank, max: 3 }) : ''),
    })
  }
  if (sheet.crownTool) rows.push({ label: t('games.homestead.gear.statsCrownTool'), value: '✓' })
  for (const bag of props.carryBags) {
    if (bag.bonusText) {
      rows.push({
        label: t('games.homestead.gear.statsCarry'),
        value: bag.label + ' ' + bag.bonusText,
      })
    }
  }
  for (const building of sheet.sources ? [] : props.buildings) {
    if (Number(building.level) > 0) {
      rows.push({
        label: t('games.homestead.gear.statsBuildings'),
        building: building.code,
        value: t('games.homestead.gear.statsBuilding', { name: building.name, n: building.level }),
      })
    }
  }
  return rows
})
</script>

<style scoped>
.gs-hint {
  margin-block: 0 0.5rem;
  color: var(--color-text-secondary);
  font-size: 0.85rem;
}
.gs-pick {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  margin-block-end: 0.5rem;
}
.gs-pick select {
  flex: 1 1 auto;
  min-width: 0;
}
.gs-note {
  margin-block: 0.3rem;
  color: var(--color-text-secondary);
  font-size: 0.85rem;
}
.gs-block + .gs-block {
  margin-block-start: 0.8rem;
}
.gs-title {
  margin-block: 0 0.4rem;
  font-size: 0.95rem;
}
.gs-rows {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 9.5rem), 1fr));
  gap: 0.25rem 0.8rem;
  margin: 0;
}
.gs-rows > div {
  display: flex;
  justify-content: space-between;
  gap: 0.5rem;
  border-block-end: 1px dashed var(--color-border);
  padding-block: 0.2rem;
}
.gs-rows dt {
  color: var(--color-text-secondary);
  overflow-wrap: anywhere;
}
.gs-rows dd {
  margin: 0;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
.gs-rows:not(.gs-sources) > div {
  align-items: center;
  gap: 2px 6px;
}
.gs-rows:not(.gs-sources) dt,
.gs-chip small {
  display: flex;
  align-items: center;
  gap: 5px;
  min-width: 0;
}
.gs-rows.gs-sources {
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 20rem), 1fr));
}
.gs-sources > div {
  display: grid;
  grid-template-columns: minmax(0, 2fr) minmax(0, 3fr);
  align-items: baseline;
}
.gs-sources dd {
  white-space: normal;
  overflow-wrap: anywhere;
  text-align: end;
}
.gs-chips {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 9.5rem), 1fr));
  gap: 0.25rem 0.5rem;
}
.gs-chip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.4rem;
  padding: 0.2rem 0.5rem;
  background: var(--color-card-2);
  border-radius: 6px;
}
.gs-chip small {
  min-width: 0;
  overflow-wrap: anywhere;
  color: var(--color-text-secondary);
  font-size: 0.8rem;
}
.gs-chip b {
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
</style>
