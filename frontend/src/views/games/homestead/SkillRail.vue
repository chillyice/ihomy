<template>
  <nav class="hs-navigation" :aria-label="$t('games.homestead.workshop.navigation')">
    <select
      class="hs-nav-select"
      :value="selected"
      :aria-label="$t('games.homestead.workshop.navigation')"
      @change="$emit('select', $event.target.value)"
    >
      <optgroup v-for="group in groups" :key="group.key" :label="group.name">
        <option v-for="entry in group.entries" :key="entry.code" :value="entry.code">
          {{ entry.name }} {{ entry.level ? $t('games.homestead.level', { n: entry.level }) : '' }}
        </option>
      </optgroup>
    </select>
    <div class="hs-directory">
      <section v-for="group in groups" :key="group.key">
        <h3>{{ group.name }}</h3>
        <button
          v-for="entry in group.entries"
          :key="entry.code"
          type="button"
          :aria-current="selected === entry.code ? 'page' : undefined"
          :title="entry.level ? xpTitle(entry) : undefined"
          @click="$emit('select', entry.code)"
        >
          <span>{{ entry.name }}</span
          ><em v-if="entry.code === workingSkill" :title="$t('games.homestead.current')">●</em>
          <small v-if="entry.level">{{ entry.level }}</small>
          <i v-if="entry.level" class="hs-skill-bar" aria-hidden="true"><span :style="{ width: xpPercent(entry) + '%' }" /></i>
        </button>
      </section>
    </div>
  </nav>
</template>
<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { groupedSkills, yardPages } from '@/utils/games/homesteadNavigation.js'
const props = defineProps({ skillRows: Array, selected: String, workingSkill: String })
defineEmits(['select'])
const { t } = useI18n()
/** 技能行底部那条经验进度条:0~100,服务端没给比例就当作 0 */
const xpPercent = (entry) => {
  const value = Number(entry.percent)
  if (!Number.isFinite(value)) return 0
  return Math.min(100, Math.max(0, value))
}
/** 悬停提示:当前经验 / 本级所需,再做多少升级 */
const xpTitle = (entry) => {
  const need = Math.max(0, Number(entry.need) || 0)
  const xp = Math.max(0, Number(entry.xp) || 0)
  if (need <= 0) return t('games.homestead.skillXpMax')
  return t('games.homestead.skillXp', { xp, need, left: Math.max(0, need - xp) })
}
const groups = computed(() => {
  const pages = (map) => Object.entries(map).map(([code, key]) => ({ code, name: t('games.homestead.' + key) }))
  const groups = groupedSkills(props.skillRows).map((group) => ({ ...group, name: t('games.homestead.workshop.' + group.key) }))
  return [
    {
      key: 'yard',
      name: t('games.homestead.workshop.yard'),
      entries: pages(yardPages),
    },
    ...groups,
  ]
})
</script>
<style scoped>
.hs-navigation {
  min-height: 0;
  overflow: auto;
  background: color-mix(in srgb, var(--gs-accent) 8%, var(--color-card));
  border-inline-end: 1px solid var(--color-border);
  border-radius: 10px;
  padding: 8px 10px;
}
.hs-directory h3 {
  margin: 14px 8px 5px;
  color: var(--color-text-secondary);
  font-size: 11px;
  letter-spacing: 0.08em;
}
.hs-directory section:first-child h3 {
  margin-top: 4px;
}
.hs-directory button {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  min-height: 32px;
  border: 0;
  border-radius: 5px;
  padding: 5px 10px;
  background: none;
  color: inherit;
  text-align: start;
  font: inherit;
  font-size: 13px;
  cursor: pointer;
  position: relative;
}
.hs-directory button:hover {
  background: rgb(var(--color-brand-rgb) / 7%);
}
.hs-directory button[aria-current] {
  color: var(--gs-accent);
  background: rgb(var(--color-brand-rgb) / 14%);
  font-weight: 700;
  box-shadow: inset 3px 0 var(--gs-accent);
}
.hs-directory small {
  margin-inline-start: auto;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
.hs-directory em {
  color: var(--gs-accent);
  font-size: 8px;
}
/* 当前等级的经验进度条:贴按钮底边,悬停整行看经验明细 */
.hs-skill-bar {
  position: absolute;
  inset-inline: 10px;
  bottom: 3px;
  height: 2px;
  border-radius: 2px;
  background: rgb(var(--color-brand-rgb) / 12%);
  overflow: hidden;
  pointer-events: none;
}
.hs-skill-bar span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--gs-accent);
}
.hs-nav-select {
  display: none;
}
@container (max-width: 680px) {
  .hs-navigation {
    padding: 0;
    border: none;
    background: none;
    overflow: visible;
  }
  .hs-directory {
    display: none;
  }
  .hs-nav-select {
    display: block;
    width: 100%;
    height: 38px;
    border-radius: 7px;
    border: 1px solid var(--color-border);
    padding-inline: 10px;
    color: var(--color-text);
    background: var(--color-card);
    font: inherit;
  }
}
</style>
