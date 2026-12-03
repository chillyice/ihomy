<template>
  <article class="bf">
    <header class="bf-head">
      <b>{{ title }}</b>
      <span v-if="boss" class="bf-badge">{{ $t('games.homestead.battle.boss') }}</span>
      <span class="bf-badge count">{{ $t('games.homestead.battle.foeCount', { n: foes.length }) }}</span>
      <span class="bf-mp">{{ mp }} / {{ mpMax }}</span>
    </header>
    <div class="bf-castbar" role="progressbar" :aria-label="$t('games.homestead.battle.casting')" :aria-valuemin="0" :aria-valuemax="100">
      <i
        v-if="bar"
        :key="bar.key"
        :class="{ idle: !casting }"
        :style="{
          animationDuration: Math.max(120, Number(bar.ms) || 0) + 'ms',
          animationPlayState: paused ? 'paused' : 'running',
        }"
      />
    </div>
    <!-- 九宫格按槽位行优先摆放:col 0 贴玩家一侧(最左),敌人面朝左 -->
    <div class="bf-grid">
      <div
        v-for="cell in cells"
        :key="cell.slot"
        class="bf-cell"
        :class="{
          'is-empty': !cell.foe,
          'is-boss': !!cell.foe?.boss,
          'is-dead': !!cell.foe && cell.foe.hp <= 0,
          'is-hit': (cell.foe?.hit || 0) > 0,
        }"
      >
        <template v-if="cell.foe">
          <span class="bf-face" aria-hidden="true">◀</span>
          <b class="bf-name">{{ displayName(cell.foe) }}</b>
          <span class="bf-gauge"><i :style="{ width: percent(cell.foe.hp, cell.foe.hpMax) }" /></span>
          <small class="bf-hp">{{ cell.foe.hp }} / {{ cell.foe.hpMax }}</small>
          <small v-if="cell.foe.hit" :key="cell.foe.hit" class="bf-float">-{{ cell.foe.hit }}</small>
        </template>
      </div>
    </div>
  </article>
</template>
<script setup>
import { computed } from 'vue'
import { formationCells, ratio } from '@/utils/games/homesteadBattle.js'

const props = defineProps({
  // 这一波在台上的怪(帧里的 foes:槽位/编码/名称/血量/本帧受击)
  foes: { type: Array, default: () => [] },
  // 波次名(地点/怪物组),格子里的名字优先用 nameOf 给出的本地名
  title: { type: String, default: '' },
  nameOf: Function,
  mp: Number,
  mpMax: Number,
  casting: Boolean,
  // 敌方正在读的一段:{ key, ms },与玩家条同一口径
  bar: { type: Object, default: null },
  paused: Boolean,
})
const percent = (value, max) => (ratio(value, max) * 100).toFixed(1) + '%'
const boss = computed(() => props.foes.some((foe) => foe?.boss))
// 固定 9 格:没人站的位置也画出来(淡化),让玩家一眼看出阵型
const cells = computed(() => formationCells(props.foes))
function displayName(foe) {
  return props.nameOf?.(foe.code) || foe.name || foe.code
}
</script>
<style scoped>
.bf {
  display: grid;
  gap: 5px;
  min-width: 0;
}
.bf-head {
  display: flex;
  gap: 6px;
  align-items: baseline;
  min-width: 0;
}
.bf-head b {
  min-width: 0;
  overflow-wrap: anywhere;
}
.bf-badge {
  padding: 0 6px;
  font-size: 11px;
  color: var(--color-danger);
  border: 1px solid currentColor;
  border-radius: 6px;
}
.bf-badge.count {
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}
.bf-mp {
  margin-inline-start: auto;
  color: var(--color-text-secondary);
  font-size: 11px;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
.bf-castbar {
  position: relative;
  height: 4px;
  overflow: hidden;
  background: rgba(var(--color-brand-rgb), 0.08);
  border-radius: 2px;
}
.bf-castbar i {
  position: absolute;
  inset: 0 auto 0 0;
  width: 0;
  background: var(--color-danger);
  animation: bf-cast-fill linear forwards;
}
/* 等待下一次出手(触发间隔)读得淡一些,施法读条才是亮的 */
.bf-castbar i.idle {
  opacity: 0.4;
}
.bf-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 4px;
}
.bf-cell {
  position: relative;
  display: grid;
  gap: 2px;
  min-width: 0;
  min-height: 46px;
  padding: 3px 4px;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  background: var(--color-card-2);
  transition:
    background 0.18s ease,
    border-color 0.18s ease,
    opacity 0.18s ease;
}
.bf-cell.is-empty {
  border-style: dashed;
  background: transparent;
  opacity: 0.3;
}
.bf-cell:not(.is-empty).is-boss {
  border-color: var(--color-danger);
}
.bf-cell.is-dead {
  opacity: 0.45;
}
.bf-cell.is-hit {
  border-color: var(--color-danger);
  background: rgba(var(--color-danger-rgb), 0.14);
}
.bf-face {
  position: absolute;
  top: 50%;
  left: 2px;
  font-size: 8px;
  line-height: 1;
  color: var(--color-text-tertiary);
  transform: translateY(-50%);
}
.bf-name {
  padding-inline-start: 8px;
  overflow: hidden;
  font-size: 11px;
  line-height: 1.2;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.bf-cell.is-dead .bf-name {
  text-decoration: line-through;
}
.bf-gauge {
  position: relative;
  height: 5px;
  overflow: hidden;
  background: rgba(var(--color-brand-rgb), 0.1);
  border-radius: 3px;
}
.bf-gauge i {
  position: absolute;
  inset: 0 auto 0 0;
  width: 0;
  background: var(--color-danger);
  transition: width 0.22s linear;
}
.bf-hp {
  overflow: hidden;
  color: var(--color-text-secondary);
  font-size: 10px;
  line-height: 1.1;
  text-overflow: ellipsis;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
.bf-float {
  position: absolute;
  top: 2px;
  right: 4px;
  color: var(--color-danger);
  font-size: 11px;
  font-weight: 700;
  pointer-events: none;
  animation: bf-float 0.6s ease-out both;
}
@keyframes bf-cast-fill {
  from {
    width: 0;
  }
  to {
    width: 100%;
  }
}
@keyframes bf-float {
  from {
    opacity: 1;
    transform: translateY(0);
  }
  to {
    opacity: 0;
    transform: translateY(-10px);
  }
}
@media (max-height: 530px) and (orientation: landscape) {
  .bf {
    gap: 3px;
  }
  .bf-head {
    gap: 4px;
    font-size: 13px;
  }
  .bf-castbar {
    height: 3px;
  }
  .bf-grid {
    gap: 3px;
  }
  .bf-cell {
    min-height: 34px;
    padding: 2px 3px;
  }
  .bf-name {
    font-size: 10px;
  }
  .bf-hp {
    font-size: 9px;
  }
}
@media (prefers-reduced-motion: reduce) {
  .bf-castbar i {
    width: 100%;
    animation: none;
  }
  .bf-gauge i {
    transition: none;
  }
  .bf-float {
    animation: none;
    opacity: 0.9;
  }
}
</style>
