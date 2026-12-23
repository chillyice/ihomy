<template>
  <nav class="hs-navigation" :class="{ 'is-compact': showVillage }" :aria-label="$t('games.homestead.workshop.navigation')">
    <Teleport to="#homestead-nav-dock">
      <div class="hs-nav-picker">
        <select
          class="hs-nav-select"
          :style="selectedArt && { '--yard-page-art': `url('${selectedArt}')` }"
          :class="{ 'has-yard-art': selectedArt }"
          :value="selected"
          :aria-label="$t('games.homestead.workshop.navigation')"
          @change="$emit('select', $event.target.value)"
        >
          <option v-if="showVillage" value="VILLAGE">{{ $t('games.homestead.village.map') }} {{ badgeOf('VILLAGE') ? '●' : '' }}</option>
          <optgroup v-for="group in groups" :key="group.key" :label="group.name">
            <option v-for="entry in group.entries" :key="entry.code" :value="entry.code">
              {{ entry.name }} {{ entry.level != null ? $t('games.homestead.level', { n: entry.level }) : '' }}
              {{ badgeOf(entry.code) ? '●' : '' }}
            </option>
          </optgroup>
        </select>
        <i v-if="totalBadge" class="hs-nav-dot is-dock" aria-hidden="true" />
      </div>
    </Teleport>
    <div class="hs-directory" :lang="locale">
      <slot />
      <button
        v-if="showVillage"
        class="hs-home-link"
        type="button"
        :aria-current="selected === 'VILLAGE' ? 'page' : undefined"
        @click="$emit('select', 'VILLAGE')"
      >
        <el-icon aria-hidden="true"><House /></el-icon>
        <span>{{ $t('games.homestead.village.map') }}</span>
        <span v-if="badgeOf('VILLAGE')" class="hs-nav-sr-only">{{ $t('games.homestead.navBadge', { n: badgeOf('VILLAGE') }) }}</span>
        <i v-if="badgeOf('VILLAGE')" class="hs-nav-dot" aria-hidden="true" />
      </button>
      <section v-for="group in groups" :key="group.key" :class="'is-' + group.key">
        <h3>
          <button type="button" class="hs-nav-group" :aria-expanded="!collapsed.has(group.key)" @click="toggleGroup(group.key)">
            {{ group.name }}
            <i v-if="collapsed.has(group.key) && groupBadge(group)" class="hs-nav-dot is-group" aria-hidden="true" />
            <el-icon aria-hidden="true"><ArrowDown /></el-icon>
          </button>
        </h3>
        <template v-if="!collapsed.has(group.key)">
          <button
            v-for="entry in group.entries"
            :key="entry.code"
            type="button"
            :aria-current="selected === entry.code ? 'page' : undefined"
            :title="entry.level != null ? xpTitle(entry) : undefined"
            @click="$emit('select', entry.code)"
          >
            <img v-if="showVillage && skillArt[entry.code]" class="hs-rail-art" :src="skillArt[entry.code]" alt="" width="28" height="28" />
            <img
              v-else-if="showVillage && yardPageArt[entry.code]"
              class="hs-rail-art"
              :src="yardPageArt[entry.code]"
              alt=""
              width="28"
              height="28"
            />
            <PlaceArt v-else-if="showVillage && entry.profession" :code="entry.profession" :size="28" />
            <el-icon v-else-if="showVillage && entry.code === 'DUNGEON'" aria-hidden="true"><Aim /></el-icon>
            <el-icon v-else-if="showVillage && entry.code === 'EXPLORE'" aria-hidden="true">
              <Compass />
            </el-icon>
            <span>{{ entry.name }}</span
            ><em v-if="entry.code === workingSkill" :title="$t('games.homestead.current')">●</em>
            <span v-if="badgeOf(entry.code)" class="hs-nav-sr-only">{{ $t('games.homestead.navBadge', { n: badgeOf(entry.code) }) }}</span>
            <small v-if="entry.level != null">{{ entry.level }}</small>
            <i v-if="entry.level != null" class="hs-skill-bar" aria-hidden="true"><span :style="{ width: xpPercent(entry) + '%' }" /></i>
            <i v-if="badgeOf(entry.code)" class="hs-nav-dot" aria-hidden="true" />
          </button>
        </template>
      </section>
    </div>
  </nav>
</template>
<script setup>
import { computed, ref, watch } from 'vue'
import { atlasMessages } from './atlasMessages'
import { useI18n } from 'vue-i18n'
import { Aim, ArrowDown, Compass, House } from '@element-plus/icons-vue'
import { railGroups, yardPages, journeys } from '@/utils/games/homesteadNavigation.js'
import { skillArt } from './skillArt.js'
import { yardPageArt } from './yardPageArt'
import PlaceArt from './PlaceArt.vue'
const props = defineProps({
  skillRows: Array,
  expansions: Object,
  professions: { type: Array, default: () => [] },
  selected: String,
  workingSkill: String,
  showVillage: Boolean,
  /** 主导航红点:{ [页面/技能码]: 可领取数量 } */
  badges: { type: Object, default: () => ({}) },
})
defineEmits(['select'])
const { t, locale } = useI18n({ useScope: 'global' })
const { t: book } = useI18n({ useScope: 'local', messages: atlasMessages })
const badgeOf = (code) => Number(props.badges?.[code]) || 0
const groupBadge = (group) => group.entries.reduce((sum, entry) => sum + badgeOf(entry.code), 0)
const selectedArt = computed(() => props.showVillage && yardPageArt[props.selected])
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
  return [
    {
      key: 'yard',
      name: t('games.homestead.workshop.yard'),
      entries: props.showVillage ? [...pages(yardPages), { code: 'HONORS', name: book('HONORS') }] : pages(yardPages),
    },
    ...railGroups(props.skillRows, props.professions, t),
    {
      key: 'journeys',
      name: t('games.homestead.journeys'),
      entries: pages(journeys).filter((entry) => props.expansions?.[entry.code]?.open),
    },
  ].filter((group) => group.entries.length)
})
const totalBadge = computed(() => badgeOf('VILLAGE') + groups.value.reduce((sum, group) => sum + groupBadge(group), 0))
/** 折叠状态按组独立记:默认全展开,点哪组只动哪组 */
const collapsed = ref(new Set())
function toggleGroup(key) {
  const next = new Set(collapsed.value)
  if (next.has(key)) next.delete(key)
  else next.add(key)
  collapsed.value = next
}
watch(
  () => groups.value.find((group) => group.entries.some((entry) => entry.code === props.selected))?.key,
  (group) => {
    // 选中项所在组收着就展开它,其他组不动
    if (!group || !collapsed.value.has(group)) return
    const next = new Set(collapsed.value)
    next.delete(group)
    collapsed.value = next
  },
  { immediate: true },
)
</script>
<style src="../../../styles/homestead-game.css"></style>
<style scoped>
.hs-rail-art {
  display: block;
  flex: none;
  object-fit: contain;
}
/* 游戏菜单按手艺分色，当前项沿用本组色签。 */
.hs-navigation {
  min-height: 0;
  overflow: auto;
  background:
    repeating-linear-gradient(90deg, rgba(var(--color-brand-rgb), 0.028), transparent 1px 4px),
    linear-gradient(
      180deg,
      color-mix(in srgb, var(--color-brand) 10%, var(--color-card)),
      color-mix(in srgb, var(--color-brand) 4%, var(--color-card))
    );
  border: 1px solid var(--hs-line);
  border-radius: 12px;
  box-shadow:
    var(--hs-inset),
    0 2px 8px -6px rgba(var(--color-brand-rgb), 0.6);
  padding: 8px 9px;
}
/* 每组的色签:采集/加工/服务/战斗/院子各一色(走阶位色,深色档自动变亮) */
.hs-directory section {
  --rail-accent: var(--gs-accent);
}
.hs-directory section.is-gather {
  --rail-accent: var(--tier-2);
}
.hs-directory section.is-process {
  --rail-accent: var(--tier-7);
}
.hs-directory section.is-service {
  --rail-accent: var(--tier-5);
}
.hs-directory section.is-combat {
  --rail-accent: var(--tier-9);
}
.hs-directory h3 {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 14px 7px 5px;
  color: var(--color-text-secondary);
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.1em;
}
.hs-directory h3::before {
  content: '';
  flex: 0 0 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--rail-accent);
  box-shadow:
    0 0 0 2px color-mix(in srgb, var(--rail-accent) 22%, transparent),
    inset 0 1px 0 rgba(255, 255, 255 / 45%);
}
.hs-directory h3::after {
  content: '';
  flex: 1 1 auto;
  height: 1px;
  background: linear-gradient(90deg, color-mix(in srgb, var(--rail-accent) 30%, transparent), transparent);
}
.hs-directory section:first-child h3 {
  margin-top: 4px;
}
.hs-directory button {
  display: flex;
  align-items: center;
  gap: 7px;
  width: 100%;
  min-height: 36px;
  border: 1px solid transparent;
  border-radius: 9px;
  padding: 5px 9px 10px;
  background: none;
  color: var(--color-text-secondary);
  text-align: start;
  font: inherit;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  position: relative;
  transition:
    background-color 0.12s ease,
    color 0.12s ease,
    border-color 0.12s ease;
}
.hs-directory button:hover {
  background: var(--color-card-2);
  border-color: var(--hs-line-soft);
  color: var(--color-text);
}
.hs-directory button[aria-current] {
  color: var(--color-text);
  font-weight: 800;
  border-color: var(--rail-accent);
  background: color-mix(in srgb, var(--rail-accent) 15%, var(--color-card));
}
.hs-directory button[aria-current] span {
  color: color-mix(in srgb, var(--rail-accent) 55%, var(--color-text));
}
/* 等级:圆形小章 */
.hs-directory small {
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  min-width: 22px;
  height: 22px;
  margin-inline-start: auto;
  padding-inline: 5px;
  border: 1px solid var(--hs-line-soft);
  border-radius: 999px;
  background: rgba(var(--color-card-rgb), 0.7);
  color: var(--color-text-secondary);
  font-size: 11px;
  font-weight: 800;
  font-variant-numeric: tabular-nums;
}
.hs-directory button[aria-current] small {
  border-color: color-mix(in srgb, var(--rail-accent) 45%, var(--color-border));
  color: color-mix(in srgb, var(--rail-accent) 55%, var(--color-text));
}
.hs-directory em {
  color: var(--rail-accent);
  font-size: 9px;
  line-height: 1;
  animation: hs-pulse 1.6s ease-in-out infinite;
}
@keyframes hs-pulse {
  50% {
    opacity: 0.35;
  }
}
/* 手艺经验显示在按钮底部。 */
.hs-skill-bar {
  position: absolute;
  inset-inline: 9px;
  bottom: 4px;
  height: 4px;
  border-radius: 999px;
  background: rgba(var(--color-brand-rgb), 0.12);
  overflow: hidden;
  pointer-events: none;
}
.hs-skill-bar span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--rail-accent);
}
.hs-nav-select {
  display: none;
}
.hs-nav-picker {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  max-width: 184px;
}
.hs-nav-picker .hs-nav-select {
  flex: 1 1 auto;
  min-width: 0;
}
/* 可领取/可收取红点:贴在条目右上角,不占导航布局 */
.hs-nav-dot {
  position: absolute;
  top: 4px;
  inset-inline-end: 4px;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--color-danger);
  box-shadow: 0 0 0 2px var(--color-card);
  pointer-events: none;
}
.hs-nav-dot.is-dock {
  position: static;
  flex: none;
}
.hs-nav-dot.is-group {
  position: static;
  margin-inline-start: auto;
  margin-inline-end: 6px;
  box-shadow: none;
}
.hs-nav-sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip-path: inset(50%);
  white-space: nowrap;
}
@media (prefers-reduced-motion: reduce) {
  .hs-directory em {
    animation: none;
  }
}
@container (max-width: 680px) {
  .hs-navigation {
    padding: 0;
    border: none;
    background: none;
    box-shadow: none;
    overflow: visible;
  }
  .hs-directory {
    display: none;
  }
  .hs-nav-picker {
    display: flex;
    width: 100%;
  }
  .hs-nav-select {
    display: block;
    width: 100%;
    height: 40px;
    border-radius: 9px;
    border: 1px solid var(--hs-line);
    padding-inline: 10px;
    color: var(--color-text);
    background: var(--color-card);
    font: inherit;
    font-weight: 600;
  }
}
</style>
<style scoped src="./village-directory.css"></style>
